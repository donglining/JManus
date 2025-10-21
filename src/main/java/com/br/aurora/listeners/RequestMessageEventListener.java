package com.br.aurora.listeners;

import com.br.aurora.component.redis.RedisClientTemplate;
import com.br.aurora.context.UserContext;
import com.br.aurora.context.UserContextHolder;
import com.br.aurora.service.ChatService;
import com.br.common.mq.RocketMQConsumerReadyManager;
import com.br.common.publisher.EventPublisher;
import com.br.common.publisher.EventWrapper;
import com.br.common.util.JsonUtil;
import com.fasterxml.jackson.core.type.TypeReference;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.spring.annotation.ConsumeMode;
import org.apache.rocketmq.spring.annotation.RocketMQMessageListener;
import org.apache.rocketmq.spring.core.RocketMQListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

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

    @Resource
    private ChatService chatService;

    @Resource
    private RedisClientTemplate redisClientTemplate;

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
            // getUserId() 实际上返回的是 token（从 EventPublisher 传递过来）
            String token = eventWrapper.getUserId();
            String userMessage = eventWrapper.getData();
            
            // 异步处理聊天请求，避免阻塞消息队列
            processMessageAsync(token, userMessage);
            
        } catch (Exception e) {
            log.error("[RequestMessageEventListener.onMessage] 处理请求消息时出现异常: {}", message, e);
        }
    }
    
    /**
     * 异步处理聊天消息
     * @param token 用户token
     * @param userMessage 用户消息
     */
    @Async
    public void processMessageAsync(String token, String userMessage) {
        try {
            log.info("[RequestMessageEventListener.processMessageAsync] 开始异步处理, token: {}, 消息: {}", token, userMessage);
            
            // ⚠️ 重要：设置用户上下文到ThreadLocal（跨线程通信必须重新设置）
            // cacheUserInfo 方法内部会自动调用 setContext
            UserContext userContext = UserContextHolder.cacheUserInfo(redisClientTemplate, token);
            
            if (userContext != null) {
                String userId = userContext.getUserId();
                log.info("[RequestMessageEventListener.processMessageAsync] 用户上下文已设置: userId={}, userName={}", 
                    userId, userContext.getUserName());
                
                // 处理聊天请求
                chatService.processChat(userId, userMessage);
            } else {
                log.warn("[RequestMessageEventListener.processMessageAsync] 未找到用户信息, token: {}", token);
            }
            
        } catch (Exception e) {
            log.error("[RequestMessageEventListener.processMessageAsync] 处理失败, token: {}, 消息: {}", token, userMessage, e);
        } finally {
            // 清理用户上下文，避免内存泄漏
            UserContextHolder.clear();
            log.debug("[RequestMessageEventListener.processMessageAsync] 用户上下文已清理");
        }
    }

}
