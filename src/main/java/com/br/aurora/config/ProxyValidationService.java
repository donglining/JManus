package com.br.aurora.config;


import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ApplicationListener;
import org.springframework.context.event.ContextRefreshedEvent;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.time.Duration;

/**
 * 代理配置验证服务
 * 在应用启动后验证代理配置是否正常工作
 *
 * @author aurora-core
 */
@Slf4j
@Service
@ConditionalOnProperty(name = "proxy.enabled", havingValue = "true")
public class ProxyValidationService implements ApplicationListener<ContextRefreshedEvent> {

    @Autowired
    private ProxyProperties proxyProperties;

    @Autowired
    private WebClient.Builder webClientBuilder;

    /**
     * 应用启动完成后验证代理配置
     */
    @Override
    public void onApplicationEvent(ContextRefreshedEvent event) {
        if (event.getApplicationContext().getParent() == null) { // 只在根容器启动时执行
            // 延迟3秒执行，确保所有Bean都已初始化
            new Thread(() -> {
                try {
                    Thread.sleep(3000);
                    validateProxyConfiguration();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }).start();
        }
    }

    /**
     * 验证代理配置
     */
    private void validateProxyConfiguration() {
        log.info("🔍 Starting proxy configuration validation...");

        // 1. 验证系统属性
        validateSystemProperties();

        // 2. 测试网络连接
        testProxyConnection();

        log.info("✅ Proxy configuration validation completed");
    }

    /**
     * 验证系统属性设置
     */
    private void validateSystemProperties() {
        log.info("📋 Validating JVM proxy system properties:");

        String[] properties = {
                "http.proxyHost", "http.proxyPort", "http.proxyUser",
                "https.proxyHost", "https.proxyPort", "https.proxyUser",
                "http.nonProxyHosts"
        };

        for (String prop : properties) {
            String value = System.getProperty(prop);
            if (value != null && !value.trim().isEmpty()) {
                // 不打印密码相关的属性值
                if (prop.contains("Password")) {
                    log.info("  {}: [MASKED]", prop);
                } else {
                    log.info("  {}: {}", prop, value);
                }
            } else {
                log.warn("  {}: NOT SET", prop);
            }
        }
    }

    /**
     * 测试代理连接
     */
    private void testProxyConnection() {
        log.info("🌐 Testing proxy connection...");

        try {
            WebClient webClient = webClientBuilder.build();

            // 测试连接到百度 (更稳定的测试目标)
            String testUrl = "https://www.baidu.com";

            Mono<String> response = webClient.get()
                    .uri(testUrl)
                    .retrieve()
                    .toBodilessEntity()
                    .map(entity -> "Connected")
                    .timeout(Duration.ofSeconds(15))
                    .doOnError(error -> {
                        log.error("❌ Proxy connection test failed: {}", error.getMessage());
                        if (error.getMessage() != null && error.getMessage().contains("407")) {
                            log.error("🔑 Proxy authentication failed - check username/password");
                        }
                    })
                    .doOnSuccess(result -> log.info("✅ Proxy connection test successful!"))
                    .onErrorReturn("FAILED");

            // 非阻塞执行
            response.subscribe(
                    result -> {
                        if ("Connected".equals(result)) {
                            log.info("🎉 Proxy is working correctly: {}:{}",
                                    proxyProperties.getHost(), proxyProperties.getPort());
                        } else {
                            log.warn("⚠️  Proxy connection test inconclusive");
                        }
                    },
                    error -> {
                        log.error("🚨 Proxy test error: {}", error.getMessage());
                        log.info("💡 Check: 1) Proxy server availability 2) Credentials 3) Network connectivity");
                    }
            );

        } catch (Exception e) {
            log.error("❌ Failed to create proxy test WebClient: {}", e.getMessage());
        }
    }

    /**
     * 获取代理状态信息
     */
    public String getProxyStatus() {
        if (!proxyProperties.isEnabled()) {
            return "❌ Proxy is disabled";
        }

        return String.format("✅ Proxy enabled: %s:%d (user: %s)",
                proxyProperties.getHost(),
                proxyProperties.getPort(),
                proxyProperties.getUsername() != null ? proxyProperties.getUsername() : "none");
    }
}