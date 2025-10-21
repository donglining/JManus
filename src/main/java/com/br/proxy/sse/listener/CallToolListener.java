package com.br.proxy.sse.listener;

import com.br.common.publisher.EventPublisher;
import com.br.common.publisher.EventWrapper;
import com.br.common.util.JsonUtil;
import com.br.common.vo.ResponseCallTool;
import com.br.proxy.sse.service.SseService;
import com.br.proxy.sse.vo.ResponseData;
import com.fasterxml.jackson.core.type.TypeReference;
import com.br.common.mq.RocketMQConsumerReadyManager;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.spring.annotation.ConsumeMode;
import org.apache.rocketmq.spring.annotation.RocketMQMessageListener;
import org.apache.rocketmq.spring.core.RocketMQListener;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * 工具调用监听器（Proxy交互层）
 * 监听MQ中的call-tool消息，并通过SSE推送给前端用户
 */
@Slf4j
@Component
@RocketMQMessageListener(
    topic = EventPublisher.TOPIC,
    consumerGroup = "aurora-proxy-calltool-consumer-group",
    selectorExpression = "call-tool",
    consumeMode = ConsumeMode.CONCURRENTLY,  // ✅ 并发消费
    consumeThreadMax = 20
)
public class CallToolListener implements RocketMQListener<String> {

    @Autowired
    private SseService sseService;
    
    public CallToolListener() {
        log.info("🎯 [CallToolListener] Constructor called - CallToolListener is being instantiated");
        log.info("   📍 Topic: {}", EventPublisher.TOPIC);
        log.info("   👥 ConsumerGroup: aurora-proxy-calltool-consumer-group");
        log.info("   🏷️  SelectorExpression: call-tool");
    }

    @Override
    public void onMessage(String message) {
        log.info(" [CallToolListener.onMessage] ===== MESSAGE RECEIVED ===== 🔥🔥🔥");
        log.info("   Raw message length: {}", message != null ? message.length() : "null");
        log.info("   Message preview: {}", message != null && message.length() > 100 ? message.substring(0, 100) + "..." : message);
        
        try {
            // 第一次收到消息时标记所有消费者为已就绪（双重保险）
            if (!RocketMQConsumerReadyManager.isAllConsumersReady()) {
                RocketMQConsumerReadyManager.markAsReady();
                log.info("[CallToolListener] All RocketMQ consumers ready (triggered by first message)");
            }
            
            log.info("[CallToolListener.onMessage] 收到工具调用消息，准备推送到SSE");
            
            // 解析消息
            log.info("  Step 1: Parsing JSON message...");
            EventWrapper<ResponseCallTool> eventWrapper = JsonUtil.fromJsonString(
                message, 
                new TypeReference<EventWrapper<ResponseCallTool>>() {}
            );
            
            log.info("   Step 1 complete: JSON parsed successfully");
            
            String userId = eventWrapper.getUserId();
            ResponseCallTool callTool = eventWrapper.getData();
            
            log.info("   UserId: {}", userId);
            log.info("   ToolId: {}", callTool != null ? callTool.getToolId() : "null");
            
            // 通过SSE推送给前端
            log.info("   Step 2: Broadcasting to SSE...");
            sseService.broadcast(userId, ResponseData.callTool(callTool));
            
            log.info("[CallToolListener.onMessage] 工具调用消息已通过SSE推送成功！userId={}, toolId={}",
                userId, callTool.getToolId());
            
        } catch (Exception e) {
            log.error(" [CallToolListener.onMessage] 处理工具调用消息时出错: {}", message, e);
        }
    }
}

