package com.br.aurora.config;


import io.netty.channel.ChannelOption;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.netty.http.client.HttpClient;
import reactor.netty.resources.ConnectionProvider;
import reactor.netty.transport.ProxyProvider;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.time.Duration;

/**
 * 代理配置类
 * 统一管理WebClient和RestTemplate的代理设置
 *
 * @author aurora-core
 */
@Slf4j
@Configuration
@ConditionalOnProperty(name = "proxy.enabled", havingValue = "true")
public class ProxyConfiguration {

    @Autowired
    private ProxyProperties proxyProperties;

    /**
     * 配置共享的 ConnectionProvider
     * 解决 EventExecutor terminated 问题
     */
    @Bean
    public ConnectionProvider connectionProvider() {
        return ConnectionProvider.builder("proxy-connection-pool")
                .maxConnections(500)
                .maxIdleTime(Duration.ofSeconds(20))
                .maxLifeTime(Duration.ofSeconds(60))
                .pendingAcquireTimeout(Duration.ofSeconds(60))
                .evictInBackground(Duration.ofSeconds(120))
                .build();
    }

    /**
     * 配置支持代理的WebClient.Builder
     * 使用Reactor Netty HttpClient直接配置代理和认证
     * 使用共享的 ConnectionProvider 和优化的配置来避免 EventExecutor terminated 错误
     */
    @Bean
    @Primary
    public WebClient.Builder webClientBuilder(ConnectionProvider connectionProvider) {
        log.info("Configuring WebClient with Reactor Netty proxy support");
        return createWebClientBuilderWithProxy(connectionProvider);
    }

    /**
     * 公共工厂方法：创建带代理配置的 WebClient.Builder
     * 用于需要动态创建 WebClient.Builder 的场景（如 LlmService）
     * 
     * @param connectionProvider 连接提供者
     * @return 配置了代理的 WebClient.Builder
     */
    public WebClient.Builder createWebClientBuilderWithProxy(ConnectionProvider connectionProvider) {
        if (proxyProperties.isEnabled() && proxyProperties.getHost() != null) {
            log.debug("✅ Creating WebClient.Builder with proxy: {}:{}", 
                    proxyProperties.getHost(), proxyProperties.getPort());

            // 创建HttpClient并配置代理，使用共享的 ConnectionProvider
            HttpClient httpClient = HttpClient.create(connectionProvider)
                    .responseTimeout(Duration.ofSeconds(60))
                    // 配置连接超时
                    .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, 30000)
                    // 启用 TCP keepalive
                    .option(ChannelOption.SO_KEEPALIVE, true)
                    // 配置代理
                    .proxy(proxy -> {
                        ProxyProvider.Builder proxyBuilder = proxy
                                .type(ProxyProvider.Proxy.HTTP)
                                .host(proxyProperties.getHost())
                                .port(proxyProperties.getPort());

                        // 如果有认证信息，配置认证
                        if (proxyProperties.getUsername() != null && !proxyProperties.getUsername().trim().isEmpty()) {
                            String password = proxyProperties.getPassword() != null ? proxyProperties.getPassword() : "";
                            proxyBuilder.username(proxyProperties.getUsername()).password(s -> password);
                            log.debug("🔐 WebClient proxy authentication configured for user: {}", proxyProperties.getUsername());
                        }

                        // 配置 nonProxyHosts（白名单）
                        if (proxyProperties.getNonProxyHosts() != null && !proxyProperties.getNonProxyHosts().trim().isEmpty()) {
                            // Reactor Netty 需要正则表达式格式，转换通配符
                            String[] hosts = proxyProperties.getNonProxyHosts().split("\\|");
                            String nonProxyHostsRegex = java.util.Arrays.stream(hosts)
                                .map(String::trim)
                                .filter(s -> !s.isEmpty())
                                .map(s -> s.replace(".", "\\.").replace("*", ".*"))
                                .collect(java.util.stream.Collectors.joining("|"));
                            proxyBuilder.nonProxyHosts(nonProxyHostsRegex);
                            log.debug("✅ WebClient nonProxyHosts configured (regex): {}", nonProxyHostsRegex);
                        }
                    })
                    // 配置优雅关闭，避免 EventExecutor terminated 错误
                    .doOnChannelInit((observer, channel, remoteAddress) -> {
                        channel.pipeline().addLast(new io.netty.channel.ChannelInboundHandlerAdapter() {
                            @Override
                            public void exceptionCaught(io.netty.channel.ChannelHandlerContext ctx, Throwable cause) {
                                // 忽略 EventExecutor terminated 相关错误
                                if (cause instanceof java.util.concurrent.RejectedExecutionException 
                                    && cause.getMessage() != null 
                                    && cause.getMessage().contains("event executor terminated")) {
                                    log.debug("Ignored EventExecutor terminated exception during channel cleanup");
                                    return;
                                }
                                ctx.fireExceptionCaught(cause);
                            }
                        });
                    });

            ReactorClientHttpConnector connector = new ReactorClientHttpConnector(httpClient);

            return WebClient.builder()
                    .clientConnector(connector)
                    .codecs(configurer -> configurer.defaultCodecs().maxInMemorySize(10 * 1024 * 1024)); // 10MB
        } else {
            log.debug("🔄 WebClient using direct connection (no proxy)");
            // 即使不使用代理，也配置共享的 ConnectionProvider
            HttpClient httpClient = HttpClient.create(connectionProvider)
                    .responseTimeout(Duration.ofSeconds(60))
                    .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, 30000)
                    .option(ChannelOption.SO_KEEPALIVE, true);
            
            ReactorClientHttpConnector connector = new ReactorClientHttpConnector(httpClient);
            
            return WebClient.builder()
                    .clientConnector(connector)
                    .codecs(configurer -> configurer.defaultCodecs().maxInMemorySize(10 * 1024 * 1024)); // 10MB
        }
    }

    /**
     * 配置支持代理的RestTemplate
     * 使用SimpleClientHttpRequestFactory和JVM系统属性来实现代理
     */
    @Bean
    @Primary
    public RestTemplate restTemplate() {
        log.info("Configuring RestTemplate with proxy: {}:{}",
                proxyProperties.getHost(), proxyProperties.getPort());

        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();

        // 如果启用了代理，创建代理对象
        if (proxyProperties.isEnabled() && proxyProperties.getHost() != null) {
            Proxy proxy = new Proxy(Proxy.Type.HTTP,
                    new InetSocketAddress(proxyProperties.getHost(), proxyProperties.getPort()));
            requestFactory.setProxy(proxy);
            log.debug("RestTemplate proxy configured: {}:{}", proxyProperties.getHost(), proxyProperties.getPort());
        }

        // 设置连接和读取超时
        requestFactory.setConnectTimeout(30000);
        requestFactory.setReadTimeout(300000); // 5 minutes timeout

        return new RestTemplate(requestFactory);
    }

    /**
     * 配置JVM系统属性（用于RestTemplate代理）
     * 
     * 重要：必须在 CybertronConfig.connectionPool 之后初始化
     * 因为 Cybertron 使用 OkHttp WebSocket，会读取 JVM 代理设置但不支持 nonProxyHosts
     */
    @Bean
    @org.springframework.context.annotation.DependsOn("connectionPool")
    public ProxySystemPropertiesConfigurer proxySystemPropertiesConfigurer() {
        return new ProxySystemPropertiesConfigurer(proxyProperties);
    }

    /**
     * JVM系统属性配置器 - 用于RestTemplate代理配置
     */
    public static class ProxySystemPropertiesConfigurer {

        public ProxySystemPropertiesConfigurer(ProxyProperties proxyProperties) {
            if (proxyProperties.isEnabled() && proxyProperties.getHost() != null) {
                log.info("Setting JVM proxy system properties for RestTemplate: {}:{}",
                        proxyProperties.getHost(), proxyProperties.getPort());

                // 基本HTTP/HTTPS代理设置
                System.setProperty("http.proxyHost", proxyProperties.getHost());
                System.setProperty("http.proxyPort", String.valueOf(proxyProperties.getPort()));
                System.setProperty("https.proxyHost", proxyProperties.getHost());
                System.setProperty("https.proxyPort", String.valueOf(proxyProperties.getPort()));

                // 不使用代理的主机列表
                if (proxyProperties.getNonProxyHosts() != null && !proxyProperties.getNonProxyHosts().trim().isEmpty()) {
                    System.setProperty("http.nonProxyHosts", proxyProperties.getNonProxyHosts());
                    System.setProperty("https.nonProxyHosts", proxyProperties.getNonProxyHosts());
                    log.info("Non-proxy hosts configured: {}", proxyProperties.getNonProxyHosts());
                }

                // 代理认证设置
                if (proxyProperties.getUsername() != null && !proxyProperties.getUsername().trim().isEmpty()) {
                    System.setProperty("http.proxyUser", proxyProperties.getUsername());
                    System.setProperty("https.proxyUser", proxyProperties.getUsername());

                    if (proxyProperties.getPassword() != null && !proxyProperties.getPassword().trim().isEmpty()) {
                        System.setProperty("http.proxyPassword", proxyProperties.getPassword());
                        System.setProperty("https.proxyPassword", proxyProperties.getPassword());
                    }

                    // 设置全局认证器用于RestTemplate
                    java.net.Authenticator.setDefault(new java.net.Authenticator() {
                        @Override
                        protected java.net.PasswordAuthentication getPasswordAuthentication() {
                            if (getRequestorType() == RequestorType.PROXY) {
                                log.debug("🔑 Providing RestTemplate proxy authentication for: {}:{}",
                                        getRequestingHost(), getRequestingPort());
                                return new java.net.PasswordAuthentication(
                                        proxyProperties.getUsername(),
                                        proxyProperties.getPassword() != null ?
                                                proxyProperties.getPassword().toCharArray() : new char[0]
                                );
                            }
                            return null;
                        }
                    });

                    log.info("✅ RestTemplate proxy authentication configured for user: {}", proxyProperties.getUsername());
                } else {
                    log.warn("⚠️  RestTemplate proxy without authentication");
                }

                log.info("✅ JVM proxy system properties configured for RestTemplate");
            }
        }
    }
}
