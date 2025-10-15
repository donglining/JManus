package com.br.aurora.controller;

import com.br.aurora.service.UserInfoService;
import com.br.aurora.service.ChatService;
import com.br.aurora.service.PlanService;
import com.br.aurora.service.CybertronService;
import com.br.aurora.context.UserContext;
import com.br.aurora.context.UserContextHolder;
import com.br.common.vo.ResponseMessage;
import com.br.proxy.sse.service.SseService;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.HashMap;

/**
 * 聊天控制器
 * 处理用户聊天请求和计划执行
 */
@Slf4j
@RestController
@RequestMapping("/api/v1")
public class ChatController {
    
    @Autowired
    private SseService sseService;
    
    @Autowired
    private UserInfoService userInfoService;
    
    @Autowired
    private ChatService chatService;
    
    @Autowired
    private PlanService planService;
    
    @Autowired
    private CybertronService cybertronService;

    @PostMapping("/chat")
    @CrossOrigin(origins = "*")
    public ResponseEntity<Map<String, Object>> handleChat(
            @RequestParam String sessionId, 
            @RequestParam(required = false, defaultValue = "default-user") String userId,
            @RequestBody String message) {
        
        try {
            // 1. 设置用户上下文
            UserContext userContext = userInfoService.getUserInfo(userId);
            UserContextHolder.setContext(userContext);
            log.info("🔐 用户上下文已设置: {}", userContext.getUserName());
            
            // 2. 广播用户消息
            sseService.broadcast(userId, ResponseMessage.text(sseService.generateId(), "user", message));
            
            // 3. 优先查询赛博坦知识库
            try {
                log.info("📚 步骤1: 优先查询赛博坦知识库...");
                String knowledgeAnswer = cybertronService.query(message, userId);
                
                // 判断是否是真正的知识库答案（包含"知识来源"标记）
                if (knowledgeAnswer != null && !knowledgeAnswer.trim().isEmpty() 
                    && cybertronService.isValidKnowledgeAnswer(knowledgeAnswer)) {
                    
                    log.info("✅ 知识库检索到相关内容（包含知识来源标记），直接返回结果");
                    
                    // 广播知识库答案
                    sseService.broadcast(userId, ResponseMessage.text(
                        sseService.generateId(), 
                        "assistant", 
                        knowledgeAnswer
                    ));
                    
                    // 构建响应
                    Map<String, Object> response = new HashMap<>();
                    response.put("status", "success");
                    response.put("answer", knowledgeAnswer);
                    response.put("source", "cybertron_knowledge_base");
                    response.put("message", "答案来自赛博坦知识库");
                    
                    return ResponseEntity.ok(response);
                }
                
                log.info("⚠️ 知识库未检索到相关内容（无知识来源标记），继续AI智能匹配流程");
                
            } catch (Exception kbException) {
                // 知识库查询失败，记录日志但不中断流程
                log.warn("⚠️ 知识库查询失败，继续AI智能匹配流程: {}", kbException.getMessage());
            }
            
            // 4. 知识库无答案时，AI智能判断问题类型
            log.info("🤖 步骤2: 进行AI智能匹配...");
            String planTemplateId = planService.intelligentPlanMatching(message);
            
            // 5. 根据匹配结果路由到不同的处理逻辑
            if ("SIMPLE_QUESTION".equals(planTemplateId)) {
                // 简单问题 - 直接AI回答
                log.info("💬 识别为简单问题，直接使用AI回答");
                return chatService.handleSimpleQuestion(message, userId);
            }
            
            if (planTemplateId == null || planTemplateId.trim().isEmpty()) {
                // 未匹配到模板 - 返回友好提示
                log.info("❓ 未匹配到合适的计划模板");
                return planService.handleNoTemplateMatch(userId);
            }
            
            // 6. 复杂问题 - 执行智能计划模板
            log.info("🎯 识别为复杂问题，执行计划模板: {}", planTemplateId);
            return planService.executePlan(planTemplateId, message, userId);

        } catch (Exception e) {
            log.error("❌ 处理聊天请求失败", e);
            return ResponseEntity.internalServerError()
                    .body(Map.of("error", "处理请求失败: " + e.getMessage()));
        } finally {
            // 7. 清理用户上下文（防止内存泄漏）
            UserContextHolder.clear();
            log.debug("🧹 用户上下文已清理");
        }
    }
}

