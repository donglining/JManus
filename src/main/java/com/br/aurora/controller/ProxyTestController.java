package com.br.aurora.controller;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.*;

/**
 * 代理测试控制器
 * 用于验证代理配置是否正常工作
 * 
 * @author aurora-core
 */
@Slf4j
@RestController
@RequestMapping("/api/test")
public class ProxyTestController {

    @Autowired(required = false)
    private com.br.aurora.config.ProxyConfiguration proxyConfiguration;

    @Autowired(required = false)
    private reactor.netty.resources.ConnectionProvider connectionProvider;

    /**
     * 测试代理配置
     * 访问地址：GET /api/test/proxy-check
     * 
     * @return 测试结果
     */
    @GetMapping("/proxy-check")
    public ResponseEntity<Map<String, Object>> testProxyCheck() {
        log.info("========== 开始代理测试 ==========");
        
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("timestamp", new Date());
        result.put("proxyConfigAvailable", proxyConfiguration != null);
        result.put("connectionProviderAvailable", connectionProvider != null);
        
        // 测试目标列表
        List<Map<String, Object>> testResults = new ArrayList<>();
        
        // 测试1: Moka HR (内网服务，不应该走代理)
        testResults.add(testUrl("https://www.mokahr.com", "Moka HR", "内网服务"));
        
        // 测试2: 阿里云通义千问 (外网服务，应该走代理)
        testResults.add(testUrl("https://dashscope.aliyuncs.com", "阿里云通义千问", "外网API"));
        
        // 测试3: 火山引擎 (外网服务，应该走代理)
        testResults.add(testUrl("https://ark.cn-beijing.volces.com", "火山引擎", "外网API"));
        
        result.put("tests", testResults);
        result.put("summary", generateSummary(testResults));
        
        log.info("========== 代理测试完成 ==========");
        
        return ResponseEntity.ok(result);
    }

    /**
     * 测试单个URL
     */
    private Map<String, Object> testUrl(String url, String name, String type) {
        Map<String, Object> testResult = new LinkedHashMap<>();
        testResult.put("name", name);
        testResult.put("url", url);
        testResult.put("type", type);
        
        long startTime = System.currentTimeMillis();
        
        try {
            WebClient webClient;
            String webClientSource;
            
            if (proxyConfiguration != null && connectionProvider != null) {
                log.info("✅ 使用 ProxyConfiguration 创建 WebClient 测试: {}", url);
                webClient = proxyConfiguration.createWebClientBuilderWithProxy(connectionProvider).build();
                webClientSource = "ProxyConfiguration";
            } else {
                log.warn("⚠️  直接创建 WebClient 测试: {}", url);
                webClient = WebClient.builder().build();
                webClientSource = "Default";
            }
            
            testResult.put("webClientSource", webClientSource);
            
            // 发送 HEAD 请求测试连通性（减少资源消耗）
            String response = webClient.head()
                .uri(url)
                .retrieve()
                .toBodilessEntity()
                .timeout(Duration.ofSeconds(10))
                .map(entity -> {
                    int statusCode = entity.getStatusCode().value();
                    log.info("✅ 成功访问: {} (HTTP {})", url, statusCode);
                    return "SUCCESS - HTTP " + statusCode;
                })
                .onErrorResume(error -> {
                    log.warn("⚠️  访问失败: {} - {}", url, error.getMessage());
                    return Mono.just("ERROR - " + getSimpleErrorMessage(error));
                })
                .block();
            
            long duration = System.currentTimeMillis() - startTime;
            
            testResult.put("status", response.startsWith("SUCCESS") ? "SUCCESS" : "ERROR");
            testResult.put("response", response);
            testResult.put("duration", duration + "ms");
            
            // 判断是否可能使用了代理
            boolean likelyUsedProxy = analyzeProxyUsage(response);
            testResult.put("analysis", getAnalysis(response, type));
            testResult.put("likelyUsedProxy", likelyUsedProxy);
            
        } catch (Exception e) {
            long duration = System.currentTimeMillis() - startTime;
            log.error("❌ 测试失败: {} - {}", url, e.getMessage());
            testResult.put("status", "EXCEPTION");
            testResult.put("error", e.getClass().getSimpleName() + ": " + e.getMessage());
            testResult.put("duration", duration + "ms");
            testResult.put("analysis", "异常: " + e.getClass().getSimpleName());
            testResult.put("likelyUsedProxy", false);
        }
        
        return testResult;
    }

    /**
     * 获取简化的错误信息
     */
    private String getSimpleErrorMessage(Throwable error) {
        Throwable rootCause = error;
        while (rootCause.getCause() != null) {
            rootCause = rootCause.getCause();
        }
        
        String message = rootCause.getMessage();
        String className = rootCause.getClass().getSimpleName();
        
        if (message != null && message.contains("Name or service not known")) {
            return "DNS解析失败 (UnknownHostException)";
        } else if (message != null && message.contains("Connection refused")) {
            return "连接被拒绝 (ConnectionRefused)";
        } else if (message != null && message.contains("Connection timed out")) {
            return "连接超时 (Timeout)";
        } else if (className.contains("Timeout")) {
            return "请求超时 (" + className + ")";
        } else {
            return className + (message != null ? ": " + message : "");
        }
    }

    /**
     * 分析是否使用了代理
     */
    private boolean analyzeProxyUsage(String response) {
        // DNS 解析失败通常意味着没有使用代理（服务器没有外网访问权限）
        if (response.contains("DNS解析失败") || response.contains("UnknownHostException")) {
            return false;
        }
        // HTTP 状态码（包括 404, 401 等）说明请求已到达服务器，证明使用了代理
        if (response.contains("HTTP") || response.contains("Not Found") || 
            response.contains("Unauthorized") || response.contains("Forbidden") ||
            response.contains("Bad Gateway") || response.contains("Service Unavailable")) {
            return true;
        }
        // 连接超时、连接拒绝等通常意味着使用了代理但连接有问题
        return response.startsWith("SUCCESS") || 
               response.contains("Timeout") || 
               response.contains("ConnectionRefused");
    }

    /**
     * 获取分析说明
     */
    private String getAnalysis(String response, String type) {
        if (response.contains("DNS解析失败")) {
            return "❌ DNS解析失败，说明未使用代理且服务器无外网权限";
        } else if (response.startsWith("SUCCESS")) {
            if (type.equals("外网API")) {
                return "✅ 访问成功（HTTP 200），已通过代理访问外网API";
            } else {
                return "✅ 访问成功（HTTP 200），内网服务直连";
            }
        } else if (response.contains("Not Found") || response.contains("404")) {
            return "✅ HTTP 404 - 已通过代理到达服务器（端点不存在是正常的，因为用的是 HEAD 请求根路径）";
        } else if (response.contains("Unauthorized") || response.contains("401")) {
            return "✅ HTTP 401 - 已通过代理到达服务器（需要认证是正常的，因为未提供 API Key）";
        } else if (response.contains("Forbidden") || response.contains("403")) {
            return "✅ HTTP 403 - 已通过代理到达服务器（访问被拒绝）";
        } else if (response.contains("Timeout")) {
            return "⚠️  连接超时，可能代理配置有问题或目标服务器不可达";
        } else if (response.contains("ConnectionRefused")) {
            return "⚠️  连接被拒绝，可能是代理服务器拒绝连接";
        } else {
            return "⚠️  其他响应: " + response;
        }
    }

    /**
     * 生成测试摘要
     */
    private Map<String, Object> generateSummary(List<Map<String, Object>> testResults) {
        Map<String, Object> summary = new LinkedHashMap<>();
        
        long total = testResults.size();
        long success = testResults.stream().filter(r -> "SUCCESS".equals(r.get("status"))).count();
        long error = testResults.stream().filter(r -> "ERROR".equals(r.get("status"))).count();
        long exception = testResults.stream().filter(r -> "EXCEPTION".equals(r.get("status"))).count();
        
        summary.put("total", total);
        summary.put("success", success);
        summary.put("error", error);
        summary.put("exception", exception);
        summary.put("successRate", String.format("%.1f%%", (success * 100.0 / total)));
        
        return summary;
    }

    /**
     * 获取当前代理配置信息
     * 访问地址：GET /api/test/proxy-info
     */
    @GetMapping("/proxy-info")
    public ResponseEntity<Map<String, Object>> getProxyInfo() {
        Map<String, Object> info = new LinkedHashMap<>();
        info.put("timestamp", new Date());
        
        if (proxyConfiguration != null) {
            info.put("proxyConfigurationAvailable", true);
            info.put("connectionProviderAvailable", connectionProvider != null);
            info.put("message", "代理配置已启用，可以使用 /api/test/proxy-check 测试");
        } else {
            info.put("proxyConfigurationAvailable", false);
            info.put("message", "代理配置未启用（proxy.enabled=false 或未配置）");
        }
        
        // JVM 系统属性信息
        Map<String, String> jvmProxy = new LinkedHashMap<>();
        jvmProxy.put("http.proxyHost", System.getProperty("http.proxyHost"));
        jvmProxy.put("http.proxyPort", System.getProperty("http.proxyPort"));
        jvmProxy.put("https.proxyHost", System.getProperty("https.proxyHost"));
        jvmProxy.put("https.proxyPort", System.getProperty("https.proxyPort"));
        jvmProxy.put("http.nonProxyHosts", System.getProperty("http.nonProxyHosts"));
        info.put("jvmProxySettings", jvmProxy);
        
        return ResponseEntity.ok(info);
    }
}
