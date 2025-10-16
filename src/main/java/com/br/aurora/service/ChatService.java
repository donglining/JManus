package com.br.aurora.service;

import com.alibaba.cloud.ai.manus.llm.LlmService;
import com.alibaba.cloud.ai.manus.prompt.model.enums.PromptEnum;
import com.alibaba.cloud.ai.manus.prompt.service.PromptService;
import com.br.aurora.context.UserContext;
import com.br.aurora.context.UserContextHolder;
import com.br.common.vo.ResponseMessage;
import com.br.proxy.sse.service.SseService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.Map;

/**
 * 聊天服务
 * 负责处理简单问题的 AI 对话和个性化提示词构建
 */
@Slf4j
@Service
public class ChatService {
    
    @Autowired
    @Lazy
    private LlmService llmService;
    
    @Autowired
    private PromptService promptService;
    
    @Autowired
    private SseService sseService;
    
    @Autowired
    private PlanService planService;
    
    @Autowired
    private CybertronService cybertronService;
    
    /**
     * 处理聊天请求的主要流程
     * 新逻辑：先判断问题类型，简单问题直接回答，复杂问题先查知识库，再匹配模板
     * 
     * @param message 用户消息
     * @param userId 用户ID
     * @return 响应结果
     */
    public ResponseEntity<Map<String, Object>> processChat(String message, String userId) {
        log.info("开始处理聊天请求，用户: {}", userId);
        
        // 1. 判断问题类型（简单/复杂）
        log.info("步骤1: 判断问题类型...");
        String questionType = planService.checkQuestionType(message);
        
        // 2. 简单问题 - 直接AI回答（不查知识库，提升响应速度）
        if ("SIMPLE".equals(questionType)) {
            log.info("✅ 识别为简单问题，直接AI回答");
            return handleSimpleQuestion(message, userId);
        }
        
        // 3. 复杂问题 - 先查询知识库
        log.info("步骤2: 复杂问题，优先查询赛博坦知识库...");
        try {
            String knowledgeAnswer = cybertronService.query(message, userId);
            
            // 判断是否是真正的知识库答案
            if (knowledgeAnswer != null && !knowledgeAnswer.trim().isEmpty() 
                && cybertronService.isValidKnowledgeAnswer(message, knowledgeAnswer)) {
                
                log.info("✅ 知识库检索到有效答案，通过AI重新组织回答");
                return handleKnowledgeBaseAnswer(message, knowledgeAnswer, userId);
            }
            
            log.info("⚠️ 知识库未找到有效答案，继续匹配计划模板...");
            
        } catch (Exception kbException) {
            log.warn("❌ 知识库查询失败: {}, 继续匹配计划模板...", kbException.getMessage());
        }
        
        // 4. 知识库无答案 - 匹配计划模板
        log.info("步骤3: 智能匹配计划模板...");
        String planTemplateId = planService.matchPlanTemplate(message);
        
        // 5. 找到模板 - 执行模板
        if (planTemplateId != null && !planTemplateId.trim().isEmpty()) {
            log.info("✅ 匹配到计划模板，执行: {}", planTemplateId);
            return planService.executePlan(planTemplateId, message, userId);
        }
        
        // 6. 没有找到模板 - 返回友好提示
        log.info("⚠️ 未找到合适的计划模板，返回友好提示");
        return planService.handleNoTemplateMatch(userId);
    }
    
    /**
     * 处理简单问题 - 生成个性化 AI 回答
     * @param message 用户消息
     * @param userId 用户ID
     * @return 响应结果
     */
    public ResponseEntity<Map<String, Object>> handleSimpleQuestion(String message, String userId) {
        try {
            log.info("🤖 开始生成简单问题的 AI 回答...");
            
            // 构建个性化提示词
            String systemPrompt = buildPersonalizedPrompt();
            
            // 调用 AI 生成回答
            ChatClient chatClient = llmService.getDiaChatClient();
            String answer = chatClient.prompt()
                    .system(systemPrompt)
                    .user(message)
                    .call()
                    .content();
            
            log.info("✅ AI 回答生成完成，长度: {}", answer != null ? answer.length() : 0);
            
            // 通过SSE广播AI的回答
            sseService.broadcast(userId, ResponseMessage.text(sseService.generateId(), "assistant", answer));
            
            // 返回成功响应
            Map<String, Object> response = new HashMap<>();
            response.put("status", "completed");
            response.put("message", "Simple question answered by AI assistant");
            response.put("answer", answer);
            response.put("isSimpleQuestion", true);
            
            return ResponseEntity.ok(response);
            
        } catch (Exception e) {
            log.error("❌ 处理简单问题时出错", e);
            return handleError(userId);
        }
    }
    
    /**
     * 处理知识库答案 - 基于知识库内容生成个性化 AI 回答
     * @param userQuestion 用户原始问题
     * @param knowledgeAnswer 知识库返回的答案
     * @param userId 用户ID
     * @return 响应结果
     */
    public ResponseEntity<Map<String, Object>> handleKnowledgeBaseAnswer(
            String userQuestion, String knowledgeAnswer, String userId) {
        try {
            log.info("📚 开始基于知识库内容生成个性化 AI 回答...");
            
            // 构建知识库回答的系统提示词
            String systemPrompt = buildKnowledgeBasePrompt(knowledgeAnswer);
            
            // 调用 AI 生成回答
            ChatClient chatClient = llmService.getDiaChatClient();
            String answer = chatClient.prompt()
                    .system(systemPrompt)
                    .user(userQuestion)
                    .call()
                    .content();
            
            log.info("✅ 基于知识库的 AI 回答生成完成，长度: {}", answer != null ? answer.length() : 0);
            
            // 通过SSE广播AI的回答
            sseService.broadcast(userId, ResponseMessage.text(sseService.generateId(), "assistant", answer));
            
            // 返回成功响应
            Map<String, Object> response = new HashMap<>();
            response.put("status", "completed");
            response.put("message", "Answer generated based on knowledge base");
            response.put("answer", answer);
            response.put("source", "cybertron_knowledge_base");
            response.put("isKnowledgeBase", true);
            
            return ResponseEntity.ok(response);
            
        } catch (Exception e) {
            log.error("❌ 处理知识库答案时出错", e);
            return handleError(userId);
        }
    }
    
    /**
     * 构建包含用户上下文的个性化提示词
     * @return 个性化提示词内容
     */
    private String buildPersonalizedPrompt() {
        // 从 ThreadLocal 获取当前用户上下文
        UserContext userContext = UserContextHolder.getContext();
        
        if (userContext == null) {
            userContext = UserContext.getDefault("unknown");
            log.warn("⚠️ 未找到用户上下文，使用默认值");
        }
        
        // 构建变量 Map，用于替换提示词中的占位符
        Map<String, Object> variables = new HashMap<>();
        // 基础信息
        variables.put("userId", userContext.getUserId());
        variables.put("userName", userContext.getUserName());
        variables.put("userEmail", userContext.getUserEmail() != null ? userContext.getUserEmail() : "");
        variables.put("jobNumber", userContext.getJobNumber() != null ? userContext.getJobNumber() : "");
        // 职位信息
        variables.put("userRole", userContext.getUserRole() != null ? userContext.getUserRole() : "");
        variables.put("employeeType", userContext.getTypeDesc());
        // 部门信息
        variables.put("userDepartment", userContext.getUserDepartment() != null ? userContext.getUserDepartment() : "");
        variables.put("departmentPath", userContext.getWholeName() != null ? userContext.getWholeName() : "");
        variables.put("firstDepartment", userContext.getFirstDepOaName() != null ? userContext.getFirstDepOaName() : "");
        // 上级信息
        variables.put("superiorName", userContext.getSuperiorName() != null ? userContext.getSuperiorName() : "");
        // 公司信息
        variables.put("company", userContext.getCurCompany() != null ? userContext.getCurCompany() : "");
        variables.put("location", userContext.getBase() != null ? userContext.getBase() : "");
        // 员工状态信息
        variables.put("entryTime", userContext.getEntryTime() != null ? userContext.getEntryTime() : "");
        variables.put("leaveStatusDesc", userContext.getLeaveStatusDesc());
        variables.put("leaveTime", userContext.getLeaveTime() != null ? userContext.getLeaveTime() : "");
        // 系统时间信息
        variables.put("currentDate", getCurrentDate());
        variables.put("currentDateTime", getCurrentDateTime());
        
        log.info("📝 构建个性化提示词，用户: {} ({}), 部门: {}, 上级: {}, 当前日期: {}", 
                userContext.getUserName(), 
                userContext.getJobNumber(),
                userContext.getWholeName(), 
                userContext.getSuperiorName(),
                getCurrentDate());
        
        // 使用 PromptService 渲染提示词（自动替换占位符）
        return promptService.renderPrompt(
            PromptEnum.PLANNING_JMANUS_SIMPLE_CHAT.getPromptName(), 
            variables
        );
    }
    
    /**
     * 构建知识库回答的系统提示词
     * @param knowledgeAnswer 知识库返回的原始答案
     * @return 知识库回答的系统提示词
     */
    private String buildKnowledgeBasePrompt(String knowledgeAnswer) {
        // 从 ThreadLocal 获取当前用户上下文
        UserContext userContext = UserContextHolder.getContext();
        
        if (userContext == null) {
            userContext = UserContext.getDefault("unknown");
            log.warn("⚠️ 未找到用户上下文，使用默认值");
        }
        
        // 构建变量 Map，用于替换提示词中的占位符
        Map<String, Object> variables = new HashMap<>();
        // 基础信息
        variables.put("userId", userContext.getUserId());
        variables.put("userName", userContext.getUserName());
        variables.put("userEmail", userContext.getUserEmail() != null ? userContext.getUserEmail() : "");
        variables.put("jobNumber", userContext.getJobNumber() != null ? userContext.getJobNumber() : "");
        // 职位信息
        variables.put("userRole", userContext.getUserRole() != null ? userContext.getUserRole() : "");
        variables.put("employeeType", userContext.getTypeDesc());
        // 部门信息
        variables.put("userDepartment", userContext.getUserDepartment() != null ? userContext.getUserDepartment() : "");
        variables.put("departmentPath", userContext.getWholeName() != null ? userContext.getWholeName() : "");
        variables.put("firstDepartment", userContext.getFirstDepOaName() != null ? userContext.getFirstDepOaName() : "");
        // 上级信息
        variables.put("superiorName", userContext.getSuperiorName() != null ? userContext.getSuperiorName() : "");
        // 公司信息
        variables.put("company", userContext.getCurCompany() != null ? userContext.getCurCompany() : "");
        variables.put("location", userContext.getBase() != null ? userContext.getBase() : "");
        // 员工状态信息
        variables.put("entryTime", userContext.getEntryTime() != null ? userContext.getEntryTime() : "");
        variables.put("leaveStatusDesc", userContext.getLeaveStatusDesc());
        variables.put("leaveTime", userContext.getLeaveTime() != null ? userContext.getLeaveTime() : "");
        // 系统时间信息
        variables.put("currentDate", getCurrentDate());
        variables.put("currentDateTime", getCurrentDateTime());
        // 知识库内容
        variables.put("knowledgeContent", knowledgeAnswer);
        
        log.debug("📝 构建知识库提示词，用户: {} ({}), 部门: {}, 当前日期: {}, 知识库内容长度: {}", 
                userContext.getUserName(), 
                userContext.getJobNumber(),
                userContext.getWholeName(),
                getCurrentDate(),
                knowledgeAnswer != null ? knowledgeAnswer.length() : 0);
        
        // 使用 PromptService 渲染提示词（自动替换占位符）
        return promptService.renderPrompt(
            PromptEnum.PLANNING_KNOWLEDGE_BASE_ANSWER.getPromptName(), 
            variables
        );
    }

    
    /**
     * 处理错误情况
     * @param userId 用户ID
     * @return 错误响应
     */
    private ResponseEntity<Map<String, Object>> handleError(String userId) {
        String fallbackAnswer = "您好！我是 AI 助手，很高兴为您服务。请问有什么可以帮助您的？";
        sseService.broadcast(userId, ResponseMessage.text(sseService.generateId(), "assistant", fallbackAnswer));
        
        Map<String, Object> response = new HashMap<>();
        response.put("status", "completed");
        response.put("message", "Fallback answer provided");
        response.put("answer", fallbackAnswer);
        response.put("isSimpleQuestion", true);
        
        return ResponseEntity.ok(response);
    }
    
    /**
     * 获取当前日期（格式：yyyy-MM-dd）
     * @return 当前日期字符串
     */
    private String getCurrentDate() {
        return java.time.LocalDate.now().toString();
    }
    
    /**
     * 获取当前日期时间（格式：yyyy-MM-dd HH:mm:ss）
     * @return 当前日期时间字符串
     */
    private String getCurrentDateTime() {
        java.time.LocalDateTime now = java.time.LocalDateTime.now();
        java.time.format.DateTimeFormatter formatter = 
            java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
        return now.format(formatter);
    }
}

