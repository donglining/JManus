package com.br.aurora.config;

import com.br.tool.cybertron.ConnectionPool;
import com.br.tool.cybertron.PoolConfig;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import jakarta.annotation.PreDestroy;

/**
 * 赛博坦知识库配置
 * 管理 WebSocket 连接池和相关配置
 */
@Slf4j
@Getter
@Configuration
public class CybertronConfig {
    
    @Value("${cybertron.websocket.url:wss://www.cybotstar.cn/openapi/v1/ws/dialog/}")
    private String websocketUrl;
    
    @Value("${cybertron.robot.key}")
    private String robotKey;
    
    @Value("${cybertron.robot.token}")
    private String robotToken;
    
    @Value("${cybertron.segment.code:default-segment}")
    private String segmentCode;
    
    @Value("${cybertron.timeout:30}")
    private int timeoutSeconds;
    
    private ConnectionPool connectionPool;
    
    /**
     * 创建 WebSocket 连接池
     * 
     * 注意：ProxyConfiguration 的 proxySystemPropertiesConfigurer 通过 @DependsOn("connectionPool")
     * 确保在此 Bean 之后初始化，因此初始化时 JVM 还没有代理设置，Cybertron 会直连
     */
    @Bean
    public ConnectionPool connectionPool() {
        log.info("🔌 正在初始化赛博坦 WebSocket 连接池（优先级高于代理配置）...");
        log.info("📡 WebSocket URL: {}", websocketUrl);
        
        // 此时 JVM 代理还未设置，OkHttp 会直连
        PoolConfig config = new PoolConfig(websocketUrl);
        // 禁用 JMX 以避免 MBean 注册冲突
        config.setJmxEnabled(false);
        connectionPool = new ConnectionPool(config);
        
        log.info("✅ 赛博坦 WebSocket 连接池初始化完成（直连，代理稍后配置）");
        return connectionPool;
    }
    
    /**
     * 应用关闭时优雅地关闭连接池
     */
    @PreDestroy
    public void cleanup() {
        if (connectionPool != null) {
            try {
                log.info("🔌 正在关闭赛博坦 WebSocket 连接池...");
                connectionPool.close();
                log.info("✅ 赛博坦 WebSocket 连接池已关闭");
            } catch (Exception e) {
                log.error("❌ 关闭赛博坦 WebSocket 连接池时出错", e);
            }
        }
    }
}
