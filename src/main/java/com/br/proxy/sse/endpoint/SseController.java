package com.br.proxy.sse.endpoint;

import java.util.HashMap;
import java.util.Map;

import com.alibaba.cloud.ai.manus.coordinator.service.Result;
import com.br.aurora.component.redis.RedisClientTemplate;
import com.br.aurora.context.UserContext;
import com.br.aurora.context.UserContextHolder;
import jakarta.annotation.Resource;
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

    @Resource
    private SseService sseService;
    @Resource
    private EventPublisher messagePublisher;

    @Resource
    private RedisClientTemplate redisClientTemplate;

    @GetMapping("/sse")
    @CrossOrigin(origins = "*")
    public SseEmitter handleSse(@RequestParam  String sessionId,@RequestParam String token) {
        UserContext userContext = UserContextHolder.cacheUserInfo(redisClientTemplate ,token);
        String userId="lining.dong";
        if (userContext != null) {
            userId=userContext.getUserId();
        }
        log.info("📡 [SSE Controller] 收到连接请求 sessionId={}, userId={}", sessionId, userId);
        return sseService.getSseEmitter(sessionId, userId);
    }

    @PostMapping("/sendMessage")
    @CrossOrigin(origins = "*")
    public void sendMessage(@RequestBody String message) {
        System.out.println("message: " + message);
        sseService.broadcast(UserContextHolder.getUserId(),ResponseMessage.text(sseService.generateId(), "user", message));
        sseService.broadcast(UserContextHolder.getUserId(),ResponseMessage.text(sseService.generateId(), "assistant", message));
    }

    @PostMapping("/chat1")
    @CrossOrigin(origins = "*")
    public ResponseEntity<Map<String, Object>> handleChat(@RequestParam String sessionId, @RequestBody String message) {
        log.info("💬 [SSE Controller] 收到消息 sessionId={}, message={}", 
                 sessionId, message.length() > 50 ? message.substring(0, 50) + "..." : message);
        messagePublisher.publishRequestMessage(UserContextHolder.getAuroraToken(),sessionId, message);
        return ResponseEntity.ok(new HashMap<>());
    }

    @PostMapping("/callTool")
    @CrossOrigin(origins = "*")
    public void callTool(@RequestBody String toolId) {
        System.out.println("toolId: " + toolId);
        Map<String, Object> parameters = new HashMap<>();
        parameters.put("name", "testName");
        sseService.broadcast(UserContextHolder.getUserId(),ResponseMessage.text(sseService.generateId(), "assistant", "调用工具中..."));
        sseService.broadcast(UserContextHolder.getUserId(),ResponseData.callTool(new ResponseCallTool(toolId, parameters)));
    }


    @PostMapping("/callToolResult")
    @CrossOrigin(origins = "*")
    public void callToolResult(@RequestBody String result) {
        if (UserInteractionTool.resultFuture != null) {
            UserInteractionTool.resultFuture.complete(result);
        }
        sseService.broadcast("UserContextHolder.getUserId()",ResponseMessage.text(sseService.generateId(), "assistant", "调用工具完成"));
    }

    /**
     * 表单提交接口
     * 接收前端提交的表单数据，通过MQ发送给Aurora层处理
     * @param planId 计划ID
     * @param formData 表单数据
     * @return 响应结果
     */
    @PostMapping("/submitForm/{planId}")
    @CrossOrigin(origins = "*")
    public Result<Map<String, Object>> submitForm(
            @PathVariable String planId,
            @RequestBody Map<String, String> formData) {
        try {
            log.info("[SSE Controller] 收到表单提交请求 planId={}, formData={}", planId, formData);

            // 通过MQ发送表单提交消息到Aurora层
            String userId = UserContextHolder.getUserId();
            messagePublisher.publishFormSubmit(userId, planId, formData);

            log.info("[SSE Controller] 表单提交消息已发送到MQ");

            Map<String, Object> response = new HashMap<>();
            response.put("status", "success");
            response.put("message", "表单提交成功");
            response.put("planId", planId);
            return Result.success(response);

        } catch (Exception e) {
            log.error("[SSE Controller] 表单提交失败 planId={}", planId, e);
            return Result.failure("500","表单提交失败: "+planId+"错误信息："+e.getMessage());
        }
    }

}
