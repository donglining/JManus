package com.br.aurora.controller;

import com.br.aurora.service.UserInfoService;
import com.br.aurora.service.ChatService;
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

    @PostMapping("/chat")
    @CrossOrigin(origins = "*")
    public ResponseEntity<Map<String, Object>> handleChat(
            @RequestParam String sessionId, 
            @RequestParam(required = false, defaultValue = "default-user") String userId,
            @RequestBody String message) {
        
        try {
            log.info("[ChatController.handleChat] 收到聊天请求, 用户: {}, 会话: {}", userId, sessionId);
            
            // 设置用户上下文
            UserContext userContext = userInfoService.getUserInfo(userId);
            UserContextHolder.setContext(userContext);
            
            // 广播用户消息
            sseService.broadcast(userId, ResponseMessage.text(sseService.generateId(), "user", message));
            
            // 处理聊天逻辑
//            return chatService.processChat(userId, message);
            return null;
            
        } catch (Exception e) {
            log.error("[ChatController.handleChat] 处理聊天请求失败, 用户: {}", userId, e);
            return ResponseEntity.internalServerError()
                    .body(Map.of("error", "处理请求失败: " + e.getMessage()));
        } finally {
            // 清理用户上下文（防止内存泄漏）
            UserContextHolder.clear();
        }
    }
}

