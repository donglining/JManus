package com.br.aurora.controller;

import com.br.aurora.service.UserInfoService;
import com.br.aurora.service.ChatService;
import com.br.aurora.service.PlanService;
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
            
            // 3. AI智能匹配计划模版
            String planTemplateId = planService.intelligentPlanMatching(message);
            
            // 4. 根据匹配结果路由到不同的处理逻辑
            if ("SIMPLE_QUESTION".equals(planTemplateId)) {
                // 简单问题 - 直接AI回答
                log.info("💬 识别为简单问题，直接使用AI回答");
                return chatService.handleSimpleQuestion(message, userId);
            }
            
            if (planTemplateId == null || planTemplateId.trim().isEmpty()) {
                // 未匹配到模板 - 返回友好提示
                return planService.handleNoTemplateMatch(userId);
            }
            
            // 5. 执行匹配的计划模板
            return planService.executePlan(planTemplateId, message, userId);

        } catch (Exception e) {
            log.error("❌ 处理聊天请求失败", e);
            return ResponseEntity.internalServerError()
                    .body(Map.of("error", "处理请求失败: " + e.getMessage()));
        } finally {
            // 6. 清理用户上下文（防止内存泄漏）
            UserContextHolder.clear();
            log.debug("🧹 用户上下文已清理");
        }
    }
}

