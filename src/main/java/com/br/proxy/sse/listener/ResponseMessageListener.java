package com.br.proxy.sse.listener;

import com.br.common.publisher.EventPublisher;
import com.br.common.publisher.EventWrapper;
import com.br.common.util.JsonUtil;
import com.br.common.vo.ResponseMessage;
import com.br.proxy.sse.service.SseService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.br.common.mq.RocketMQConsumerReadyManager;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.spring.annotation.ConsumeMode;
import org.apache.rocketmq.spring.annotation.RocketMQMessageListener;
import org.apache.rocketmq.spring.core.RocketMQListener;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * 响应消息监听器（Proxy交互层）
 * 监听MQ中的response-message消息，并通过SSE推送给前端用户
 */
@Slf4j
@Component
@RocketMQMessageListener(
    topic = EventPublisher.TOPIC,
    consumerGroup = "aurora-proxy-response-consumer-group",
    selectorExpression = "response-message",
    consumeMode = ConsumeMode.CONCURRENTLY,  // ✅ 并发消费
    consumeThreadMax = 20
)
public class ResponseMessageListener implements RocketMQListener<String> {

    @Autowired
    private SseService sseService;

    @Override
    public void onMessage(String message) {
        try {
            // 第一次收到消息时标记所有消费者为已就绪（双重保险）
            if (!RocketMQConsumerReadyManager.isAllConsumersReady()) {
                RocketMQConsumerReadyManager.markAsReady();
                log.info("✅ [ResponseMessageListener] All RocketMQ consumers ready (triggered by first message)");
            }
            
            log.info("📨 [ResponseMessageListener.onMessage] 收到响应消息，准备推送到SSE");
            
            // 解析消息
            EventWrapper<ResponseMessage> eventWrapper = JsonUtil.fromJsonString(
                message, 
                new TypeReference<EventWrapper<ResponseMessage>>() {}
            );
            
            String userId = eventWrapper.getUserId();
            ResponseMessage responseMessage = eventWrapper.getData();
            
            // 通过SSE推送给前端
            sseService.broadcast(userId, responseMessage);
            
            log.info("[ResponseMessageListener.onMessage] 响应消息已通过SSE推送, userId={}", userId);
            
        } catch (Exception e) {
            log.error("[ResponseMessageListener.onMessage] 处理响应消息时出错: {}", message, e);
        }
    }
}

