package com.br.aurora.listeners;

import com.br.aurora.context.UserContext;
import com.br.aurora.context.UserContextHolder;
import com.br.aurora.service.UserInfoService;
import org.apache.rocketmq.spring.annotation.ConsumeMode;
import org.apache.rocketmq.spring.annotation.RocketMQMessageListener;
import org.apache.rocketmq.spring.core.RocketMQListener;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import com.br.aurora.service.ChatService;
import com.br.common.publisher.EventPublisher;
import com.br.common.publisher.EventWrapper;
import com.br.common.util.JsonUtil;
import com.fasterxml.jackson.core.type.TypeReference;

import lombok.extern.slf4j.Slf4j;
import com.br.common.mq.RocketMQConsumerReadyManager;

/**
 * 请求消息事件监听器
 * 异步处理用户聊天请求，避免阻塞消息队列
 */
@Slf4j
@Component
@RocketMQMessageListener(
        topic = EventPublisher.TOPIC,
        consumerGroup = "aurora-proxy-reqm-consumer-group", 
        selectorExpression = "request-message",
        consumeMode = ConsumeMode.CONCURRENTLY,  // ✅ 并发消费模式
        consumeThreadMax = 20  // ✅ 最大20个线程并发消费
)
public class RequestMessageEventListener implements RocketMQListener<String> {

    @Autowired
    private ChatService chatService;

    @Autowired
    private UserInfoService userInfoService;

    @Override
    public void onMessage(String message) {
        try {
            // 第一次收到消息时标记所有消费者为已就绪（双重保险）
            if (!RocketMQConsumerReadyManager.isAllConsumersReady()) {
                RocketMQConsumerReadyManager.markAsReady();
                log.info("✅ [RequestMessageEventListener] All RocketMQ consumers ready (triggered by first message)");
            }
            
            log.info("📨 [RequestMessageEventListener.onMessage] 收到请求消息: {}", message);
            EventWrapper<String> eventWrapper = JsonUtil.fromJsonString(message, new TypeReference<>() {
            });
            String userId = eventWrapper.getUserId();
            String userMessage = eventWrapper.getData();
            
            // 异步处理聊天请求，避免阻塞消息队列
            processMessageAsync(userId, userMessage);
            
        } catch (Exception e) {
            log.error("[RequestMessageEventListener.onMessage] 处理请求消息时出现异常: {}", message, e);
        }
    }
    
    /**
     * 异步处理聊天消息
     * @param userId 用户ID
     * @param userMessage 用户消息
     */
    @Async
    public void processMessageAsync(String userId, String userMessage) {
        try {
            log.info("[RequestMessageEventListener.processMessageAsync] 开始异步处理, 用户: {}, 消息: {}", userId, userMessage);
            // 设置用户上下文
            UserContext userContext = userInfoService.getUserInfo(userId);
            UserContextHolder.setContext(userContext);
            chatService.processChat(userId, userMessage);
            log.info("[RequestMessageEventListener.processMessageAsync] 处理完成, 用户: {}", userId);
        } catch (Exception e) {
            log.error("[RequestMessageEventListener.processMessageAsync] 处理失败, 用户: {}, 消息: {}", userId, userMessage, e);
        }
    }

}
