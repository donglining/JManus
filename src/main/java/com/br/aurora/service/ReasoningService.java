package com.br.aurora.service;

import com.alibaba.cloud.ai.manus.llm.LlmService;
import com.alibaba.cloud.ai.manus.prompt.service.PromptService;
import com.alibaba.cloud.ai.manus.tool.ToolCallBiFunctionDef;
import com.alibaba.cloud.ai.manus.workspace.conversation.advisor.CustomMessageChatMemoryAdvisor;
import com.br.aurora.context.UserContext;
import com.br.aurora.context.UserContextHolder;
import com.br.aurora.service.tool.BatchQueryKnowledgeTool;
import com.br.aurora.service.tool.GetUserInfoTool;
import com.br.aurora.service.tool.MatchTemplateTool;
import com.br.aurora.service.tool.QueryKnowledgeBaseTool;
import com.br.common.vo.ResponseMessage;
import com.br.proxy.sse.service.SseService;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.function.FunctionToolCallback;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.Executor;

/**
 * 推理服务
 * 实现通用的推理能力，让AI自主决定如何回答用户问题
 * 采用 ReAct (Reasoning + Acting) 模式
 */
@Slf4j
@Service
public class ReasoningService {
    
    @Autowired
    @Lazy
    private LlmService llmService;
    
    @Autowired
    private PromptService promptService;
    
    @Autowired
    private UserInfoService userInfoService;
    
    @Autowired
    private CybertronService cybertronService;
    
    @Autowired
    private com.br.aurora.service.intent.ActionIntentHandler actionIntentHandler;
    
    @Autowired
    private ObjectMapper objectMapper;
    
    @Autowired
    private ChatMemoryService chatMemoryService;
    
    @Autowired
    private SseService sseService;
    
    @Autowired
    @Qualifier("aiCallExecutor")
    private Executor aiCallExecutor; // 专用AI调用线程池
    
    /**
     * 执行推理
     * AI会自主决定：
     * 1. 需要调用哪些工具
     * 2. 如何组合工具结果
     * 3. 如何给出最终答案
     * 
     * @param userQuery 用户问题
     * @param userId 用户ID
     * @param sessionId 会话ID（用于记忆隔离）
     * @return 推理结果
     */
    public String performReasoning(String userQuery, String userId, String sessionId) {
        try {
            log.info("[ReasoningService] 开始推理，用户: {}, 会话: {}, 问题: {}", userId, sessionId, userQuery);
            
            // 获取用户上下文
            UserContext userContext = UserContextHolder.getContext();
            if (userContext == null) {
                throw new RuntimeException("用户未登录");
            }
            
            // 创建推理工具（传递 sessionId 以支持多会话隔离）
            List<ToolCallback> tools = createReasoningTools(userId, sessionId);
            log.info("[ReasoningService] 当前询问用户登录信息：{}", userContext);
            // 构建推理提示词 - 注入完整的用户上下文信息
            Map<String, Object> variables = buildUserContextVariables(userContext);
            variables.put("userQuery", userQuery);
            log.info("[ReasoningService] 构建推理提示词，用户上下文: {}", variables);
            // 渲染系统提示词
            String systemPrompt = promptService.renderPrompt("reasoning-agent", variables);
            log.info("[ReasoningService] 渲染后的系统提示词内容: \n{}", systemPrompt);
            log.info("[ReasoningService] 系统提示词长度: {}", systemPrompt != null ? systemPrompt.length() : 0);
            String conversationId = chatMemoryService.getConversationId(sessionId);
            
            //性能优化：配置模型参数，强制启用工具调用
            OpenAiChatOptions chatOptions = OpenAiChatOptions.builder()
                    .temperature(0.3)  // 降低temperature，提高工具调用准确性
                    .maxTokens(500)   // 限制生成长度，提高响应速度
                    .toolChoice("auto") // 自动选择最优工具
                    .build();
            
            // 获取 ChatClient
            ChatClient chatClient = llmService.getDiaChatClient();
            
            //使用流式调用 + 实时推送
            log.info("[ReasoningService] 开始流式推理（支持自动工具调用和会话记忆）");
            
            // 生成消息ID（前端通过相同ID追加内容）
            String messageId = sseService.generateId();
            StringBuilder fullAnswer = new StringBuilder();
            
            // 流式调用 AI（使用sessionId隔离记忆）
            Flux<String> contentStream = chatClient.prompt()
                    .system(systemPrompt)
                    .user(userQuery)
                    .options(chatOptions)
                    .toolCallbacks(tools)
                    .advisors(CustomMessageChatMemoryAdvisor
                        .builder(chatMemoryService.getChatMemory(), userQuery, CustomMessageChatMemoryAdvisor.AdvisorType.BEFORE)
                        .conversationId(conversationId) 
                        .build())
                    .stream()  
                    .content();
            
            //  订阅流式响应，实时推送每个 token（修复版）
            contentStream
                    .doOnNext(chunk -> {
                        if (chunk != null && !chunk.isEmpty()) {
                            // 累积完整答案
                            fullAnswer.append(chunk);
                            
                            // 实时推送到前端（delta 格式，前端会自动追加）
                            // ✅ 使用 sessionId 推送，避免多个对话框收到同一消息
                            log.info("📤 [ReasoningService] 推送流式 delta 到 sessionId={}: {}", 
                                sessionId, chunk.substring(0, Math.min(20, chunk.length())));
                            sseService.sendToSession(sessionId, 
                                ResponseMessage.text(messageId, "assistant", chunk));
                        }
                    })
                    .doOnError(error -> {
                        log.error(" [ReasoningService] 流式推理出错", error);
                    })
                    .doOnComplete(() -> {
                        log.info(" [ReasoningService] 流式推理完成，总长度: {}", fullAnswer.length());
                    })
                    .collectList()  //  收集所有元素（这样才会触发 doOnNext）
                    .block(); // 阻塞等待完成
            
            String finalAnswer = fullAnswer.toString();
            
            log.info("[ReasoningService] AI 推理完成，开始检查回答内容");
            
            if (finalAnswer == null || finalAnswer.trim().isEmpty()) {
                finalAnswer = "抱歉，我无法处理您的问题。请换个方式描述或联系相关部门。";
                // 如果没有答案，推送兜底消息
                // ✅ 使用 sessionId 推送，避免多个对话框收到同一消息
                sseService.sendToSession(sessionId, 
                    ResponseMessage.text(messageId, "assistant", finalAnswer));
            }
            
            log.info("[ReasoningService] 推理完成，答案长度: {}", finalAnswer.length());
            
            return finalAnswer;
            
        } catch (Exception e) {
            log.error("[ReasoningService] 推理过程失败", e);
            return "抱歉，处理您的问题时出现错误：" + e.getMessage();
        }
    }
    

    
    /**
     * 创建推理工具集（支持多会话隔离）
     * 🚀 性能优化：添加批量查询工具，支持并行处理多个问题
     */
    private List<ToolCallback> createReasoningTools(String userId, String sessionId) {
        List<ToolCallback> tools = new ArrayList<>();
        
        try {
            // 1. 用户信息查询工具（快速，不需要优化）
            GetUserInfoTool getUserInfoTool = new GetUserInfoTool(userInfoService, objectMapper, userId);
            ToolCallback getUserInfoCallback = createFunctionCallback(getUserInfoTool);
            tools.add(getUserInfoCallback);
            
            // ✅ 2. 单个知识库查询工具（保留，用于单问题场景，支持多会话隔离）
            QueryKnowledgeBaseTool queryKnowledgeTool = new QueryKnowledgeBaseTool(cybertronService, userId, sessionId, sseService);
            ToolCallback queryKnowledgeCallback = createFunctionCallback(queryKnowledgeTool);
            tools.add(queryKnowledgeCallback);
            
            // ✅ 🚀 3. 批量知识库查询工具（新增，用于多问题并行查询，支持多会话隔离）
            BatchQueryKnowledgeTool batchQueryTool = new BatchQueryKnowledgeTool(cybertronService, userId, sessionId, aiCallExecutor, sseService);
            ToolCallback batchQueryCallback = createFunctionCallback(batchQueryTool);
            tools.add(batchQueryCallback);
            
            // ✅ 4. 操作执行工具（已经是异步的，支持多会话隔离）
            MatchTemplateTool matchTemplateTool = new MatchTemplateTool(actionIntentHandler, userId, sessionId);
            ToolCallback matchTemplateCallback = createFunctionCallback(matchTemplateTool);
            tools.add(matchTemplateCallback);
            
            log.info("✅ [ReasoningService] 创建了 {} 个推理工具（含批量查询工具，支持并行处理）", tools.size());
            
        } catch (Exception e) {
            log.error("[ReasoningService] 创建推理工具失败", e);
        }
        
        return tools;
    }
    
    /**
     * 为工具创建 FunctionCallback
     */
    private <I> ToolCallback createFunctionCallback(ToolCallBiFunctionDef<I> tool) {
        return FunctionToolCallback.builder(tool.getName(), tool)
                .description(tool.getDescription())
                .inputSchema(tool.getParameters())
                .inputType(tool.getInputType())
                .build();
    }
    
    /**
     * 构建用户上下文变量 Map
     * 参考 PromptBuilderService.buildUserContextVariables 的实现
     * @param userContext 用户上下文
     * @return 变量 Map
     */
    private Map<String, Object> buildUserContextVariables(UserContext userContext) {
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
        
        return variables;
    }
    
    /**
     * 获取当前日期（格式：yyyy年MM月dd日）
     */
    private String getCurrentDate() {
        return LocalDate.now().format(DateTimeFormatter.ofPattern("yyyy年MM月dd日"));
    }
    
    /**
     * 获取当前时间（格式：yyyy年MM月dd日 HH:mm:ss）
     */
    private String getCurrentDateTime() {
        return LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy年MM月dd日 HH:mm:ss"));
    }
}

