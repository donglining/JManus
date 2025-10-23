/*
 * Copyright 2025 the original author or authors.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.alibaba.cloud.ai.manus.config;

import com.br.aurora.config.ProxyProperties;
import io.netty.channel.ChannelOption;
import io.netty.handler.timeout.ReadTimeoutHandler;
import io.netty.handler.timeout.WriteTimeoutHandler;
import io.netty.resolver.DefaultAddressResolverGroup;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.netty.http.client.HttpClient;
import reactor.netty.resources.ConnectionProvider;
import reactor.netty.transport.ProxyProvider;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

/**
 * DNS cache and network configuration to resolve DNS resolution timeout issues in VPN
 * environments
 */
@Configuration
public class DnsCacheConfig {

	private static final Logger log = LoggerFactory.getLogger(DnsCacheConfig.class);

	@Autowired(required = false)
	private ProxyProperties proxyProperties;

	/**
	 * Configure WebClient with DNS cache and proxy support
	 */
	@Bean
	public WebClient webClientWithDnsCache() {
		log.info("Configuring WebClient with DNS cache, extended timeouts and proxy support");

		// Create connection provider with increased connection pool size and timeout
		ConnectionProvider connectionProvider = ConnectionProvider.builder("dns-cache-pool")
			.maxConnections(100)
			.maxIdleTime(Duration.ofMinutes(5))
			.maxLifeTime(Duration.ofMinutes(10))
			.pendingAcquireTimeout(Duration.ofSeconds(30))
			.evictInBackground(Duration.ofSeconds(120))
			.build();

		// Configure HttpClient with DNS cache and timeout settings
		HttpClient httpClient = HttpClient.create(connectionProvider)
			// Use default address resolver group (includes DNS cache)
			.resolver(DefaultAddressResolverGroup.INSTANCE)
			// Set connection timeout - 增加到 60 秒以适应较慢的网络
			.option(ChannelOption.CONNECT_TIMEOUT_MILLIS, 60000) // 60 seconds
			// Set read timeout - 增加到 120 秒
			.doOnConnected(conn -> conn.addHandlerLast(new ReadTimeoutHandler(120, TimeUnit.SECONDS))
				.addHandlerLast(new WriteTimeoutHandler(120, TimeUnit.SECONDS)))
			// Enable TCP keep-alive
			.option(ChannelOption.SO_KEEPALIVE, true)
			// Set TCP_NODELAY
			.option(ChannelOption.TCP_NODELAY, true)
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

		// 如果启用了代理，配置代理
		if (proxyProperties != null && proxyProperties.isEnabled() && proxyProperties.getHost() != null) {
			log.info("✅ WebClient (DNS Cache) with proxy: {}:{} (auth: {})", 
					proxyProperties.getHost(), 
					proxyProperties.getPort(),
					proxyProperties.getUsername() != null ? "YES" : "NO");

			httpClient = httpClient.proxy(proxy -> {
				ProxyProvider.Builder proxyBuilder = proxy
					.type(ProxyProvider.Proxy.HTTP)
					.host(proxyProperties.getHost())
					.port(proxyProperties.getPort());
				
				// 如果有认证信息，配置认证
				if (proxyProperties.getUsername() != null && !proxyProperties.getUsername().trim().isEmpty()) {
					String password = proxyProperties.getPassword() != null ? proxyProperties.getPassword() : "";
					proxyBuilder.username(proxyProperties.getUsername()).password(s -> password);
					log.info("🔐 WebClient (DNS Cache) proxy authentication configured for user: {}", proxyProperties.getUsername());
				}

				// 配置 nonProxyHosts
				if (proxyProperties.getNonProxyHosts() != null && !proxyProperties.getNonProxyHosts().trim().isEmpty()) {
					String nonProxyHosts = proxyProperties.getNonProxyHosts().replace("|", ",");
					proxyBuilder.nonProxyHosts(nonProxyHosts);
					log.info("🔧 WebClient (DNS Cache) non-proxy hosts: {}", nonProxyHosts);
				}
			});
		} else {
			log.info("🔄 WebClient (DNS Cache) using direct connection (no proxy)");
		}

		return WebClient.builder()
			.clientConnector(new ReactorClientHttpConnector(httpClient))
			.codecs(configurer -> configurer.defaultCodecs().maxInMemorySize(10 * 1024 * 1024)) // 10MB
			.build();
	}

	/**
	 * Configure system properties to enable DNS cache
	 */
	@Bean
	public DnsCacheInitializer dnsCacheInitializer() {
		return new DnsCacheInitializer();
	}

	/**
	 * DNS cache initializer
	 */
	public static class DnsCacheInitializer {

		static {
			log.info("Initializing DNS cache settings");

			// Enable DNS cache
			System.setProperty("java.net.useSystemProxies", "true");
			System.setProperty("networkaddress.cache.ttl", "300"); // 5 minutes cache
			System.setProperty("networkaddress.cache.negative.ttl", "60"); // 1 minute
																			// negative
																			// cache

			// Netty DNS settings
			System.setProperty("io.netty.resolver.dns.cache.ttl", "300"); // 5 minutes
			System.setProperty("io.netty.resolver.dns.cache.negative.ttl", "60"); // 1
																					// minute
			System.setProperty("io.netty.resolver.dns.queryTimeoutMillis", "10000"); // 10
																						// seconds
																						// timeout

			// Enable Netty DNS cache
			System.setProperty("io.netty.resolver.dns.cache.enabled", "true");
			System.setProperty("io.netty.resolver.dns.cache.maxTtl", "300");
			System.setProperty("io.netty.resolver.dns.cache.minTtl", "60");

			log.info("DNS cache settings initialized successfully");
		}

	}

}
