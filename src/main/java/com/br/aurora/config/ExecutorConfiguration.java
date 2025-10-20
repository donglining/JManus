package com.br.aurora.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.Executor;
import java.util.concurrent.ThreadPoolExecutor;

/**
 * 线程池配置
 * 参考 Jmanus 的 LevelBasedExecutorPool 设计
 */
@Slf4j
@Configuration
public class ExecutorConfiguration {

    /**
     * 意图并行执行线程池
     * 用于并行执行多个 SIMPLE/QUERY 意图
     */
    @Bean(name = "intentExecutor")
    public Executor intentExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        // 核心线程数：CPU 核数 * 2
        int coreSize = Runtime.getRuntime().availableProcessors() * 2;
        executor.setCorePoolSize(coreSize);
        executor.setMaxPoolSize(coreSize * 4);
        executor.setQueueCapacity(500);
        executor.setKeepAliveSeconds(60);
        executor.setThreadNamePrefix("intent-executor-");
        // CallerRunsPolicy: 任务队列满时，调用者线程执行（降级策略）
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(60);
        executor.initialize();
        
        log.info("✅ Intent executor initialized: corePoolSize={}, maxPoolSize={}, queueCapacity={}", 
            coreSize, coreSize * 4, 500);
        return executor;
    }

    /**
     * AI 调用专用线程池
     * 隔离 AI 调用，避免阻塞其他任务
     */
    @Bean(name = "aiCallExecutor")
    public Executor aiCallExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(10);
        executor.setMaxPoolSize(30);
        executor.setQueueCapacity(1000);
        executor.setKeepAliveSeconds(120);
        executor.setThreadNamePrefix("ai-call-executor-");
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(60);
        executor.initialize();
        
        log.info("✅ AI call executor initialized: corePoolSize=10, maxPoolSize=30, queueCapacity=1000");
        return executor;
    }
}

