package com.br.proxy.sse.endpoint;

import java.util.HashMap;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.alibaba.cloud.ai.manus.tool.UserInteractionTool;
import com.br.common.vo.ResponseCallTool;
import com.br.common.vo.ResponseMessage;
import com.br.common.publisher.EventPublisher;
import com.br.proxy.sse.service.SseService;
import com.br.proxy.sse.vo.ResponseData;

import lombok.extern.slf4j.Slf4j;

/**
 * SSE (Server-Sent Events) 控制器
 * 处理客户端SSE连接和消息推送
 */
@Slf4j
@RestController
@RequestMapping("/api/v1")
public class SseController {

    @Autowired
    private SseService sseService;
    @Autowired
    private EventPublisher messagePublisher;

    @GetMapping("/sse")
    @CrossOrigin(origins = "*")
    public SseEmitter handleSse(
            @RequestParam String sessionId,
            @RequestParam(required = false, defaultValue = "default-user") String userId) {
        log.info("SSE connection requested: sessionId={}, userId={}", sessionId, userId);
        return sseService.getSseEmitter(sessionId, userId);
    }

    @PostMapping("/sendMessage")
    @CrossOrigin(origins = "*")
    public ResponseEntity<Void> sendMessage(
            @RequestParam(required = false, defaultValue = "default-user") String userId,
            @RequestBody String message) {
        log.info("Message received from user {}: {}", userId, message);
        sseService.broadcast(userId, ResponseMessage.text(sseService.generateId(), "user", message));
        sseService.broadcast(userId, ResponseMessage.text(sseService.generateId(), "assistant", message));
        return ResponseEntity.ok().build();
    }

    @PostMapping("/chat-simple")
    @CrossOrigin(origins = "*")
    public ResponseEntity<Map<String, Object>> handleChatSimple(
            @RequestParam String sessionId,
            @RequestParam(required = false, defaultValue = "default-user") String userId,
            @RequestBody String message) {
        log.info("Simple chat request: sessionId={}, userId={}", sessionId, userId);
        messagePublisher.publishRequestMessage(userId, message);
        return ResponseEntity.ok(new HashMap<>());
    }

    @PostMapping("/callTool")
    @CrossOrigin(origins = "*")
    public ResponseEntity<Void> callTool(
            @RequestParam(required = false, defaultValue = "default-user") String userId,
            @RequestBody String toolId) {
        log.info("Tool call requested: userId={}, toolId={}", userId, toolId);
        Map<String, Object> parameters = new HashMap<>();
        parameters.put("name", "testName");
        sseService.broadcast(userId, ResponseMessage.text(sseService.generateId(), "assistant", "调用工具中..."));
        sseService.broadcast(userId, ResponseData.callTool(new ResponseCallTool(toolId, parameters)));
        return ResponseEntity.ok().build();
    }

    @PostMapping("/callToolResult")
    @CrossOrigin(origins = "*")
    public ResponseEntity<Void> callToolResult(
            @RequestParam(required = false, defaultValue = "default-user") String userId,
            @RequestBody String result) {
        log.info("Tool result received from user {}: {}", userId, result);
        if (UserInteractionTool.resultFuture != null) {
            UserInteractionTool.resultFuture.complete(result);
        }
        sseService.broadcast(userId, ResponseMessage.text(sseService.generateId(), "assistant", "调用工具完成"));
        return ResponseEntity.ok().build();
    }

}
