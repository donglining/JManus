package com.br.common.mq;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * RocketMQ 消费者就绪状态管理器
 * 统一管理所有 RocketMQ 消费者的就绪状态
 */
@Slf4j
@Component
public class RocketMQConsumerReadyManager {

    // 标记所有消费者是否已就绪
    private static final AtomicBoolean ALL_CONSUMERS_READY = new AtomicBoolean(false);
    
    /**
     * 检查所有消费者是否已就绪
     */
    public static boolean isAllConsumersReady() {
        return ALL_CONSUMERS_READY.get();
    }
    
    /**
     * 标记所有消费者为就绪状态
     */
    public static void markAsReady() {
        ALL_CONSUMERS_READY.set(true);
    }
    
    @EventListener(ApplicationReadyEvent.class)
    public void onApplicationReady() {
        // Spring Boot 应用启动完成后，延迟标记所有消费者为就绪
        // 给 RocketMQ 消费者足够的时间连接 Broker 并订阅 Topic
        new Thread(() -> {
            try {
                int delaySeconds = 5;
                log.info("⏳ [RocketMQConsumerReadyManager] ApplicationReadyEvent received, waiting {} seconds for all RocketMQ consumers to initialize...", delaySeconds);
                Thread.sleep(delaySeconds * 1000);
                ALL_CONSUMERS_READY.set(true);
                log.info("✅ [RocketMQConsumerReadyManager] All RocketMQ consumers are now ready.");
            } catch (InterruptedException e) {
                log.error("❌ [RocketMQConsumerReadyManager] Interrupted while waiting for consumers initialization", e);
                Thread.currentThread().interrupt();
            }
        }).start();
    }
}

