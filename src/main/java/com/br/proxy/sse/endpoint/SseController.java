package com.br.proxy.sse.endpoint;

import java.util.HashMap;
import java.util.Map;

import com.br.aurora.context.UserContextHolder;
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
    public SseEmitter handleSse(String sessionId) {
        String userId= UserContextHolder.getUserId();
        log.info("📡 [SSE Controller] 收到连接请求 sessionId={}, userId={}", sessionId, userId);
        return sseService.getSseEmitter(sessionId, userId);
    }

    @PostMapping("/sendMessage")
    @CrossOrigin(origins = "*")
    public void sendMessage(@RequestBody String message) {
        System.out.println("message: " + message);
        sseService.broadcast("UserContextHolder.getUserId()",ResponseMessage.text(sseService.generateId(), "user", message));
        sseService.broadcast("UserContextHolder.getUserId()",ResponseMessage.text(sseService.generateId(), "assistant", message));
    }

    @PostMapping("/chat1")
    @CrossOrigin(origins = "*")
    public ResponseEntity<Map<String, Object>> handleChat(@RequestParam String sessionId, @RequestBody String message) {
        log.info("💬 [SSE Controller] 收到消息 sessionId={}, message={}", 
                 sessionId, message.length() > 50 ? message.substring(0, 50) + "..." : message);
        messagePublisher.publishRequestMessage("UserContextHolder.getUserId()", message);
        return ResponseEntity.ok(new HashMap<>());
    }

    @PostMapping("/callTool")
    @CrossOrigin(origins = "*")
    public void callTool(@RequestBody String toolId) {
        System.out.println("toolId: " + toolId);
        Map<String, Object> parameters = new HashMap<>();
        parameters.put("name", "testName");
        sseService.broadcast("UserContextHolder.getUserId()",ResponseMessage.text(sseService.generateId(), "assistant", "调用工具中..."));
        sseService.broadcast("UserContextHolder.getUserId()",ResponseData.callTool(new ResponseCallTool(toolId, parameters)));
    }


    @PostMapping("/callToolResult")
    @CrossOrigin(origins = "*")
    public void callToolResult(@RequestBody String result) {
        if (UserInteractionTool.resultFuture != null) {
            UserInteractionTool.resultFuture.complete(result);
        }
        sseService.broadcast("UserContextHolder.getUserId()",ResponseMessage.text(sseService.generateId(), "assistant", "调用工具完成"));
    }

}
