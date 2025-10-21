package com.br.aurora.config;


import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 代理配置属性类
 *
 * @author aurora-core
 */
@Data
@Component
@ConfigurationProperties(prefix = "proxy")
public class ProxyProperties {

    /**
     * 是否启用代理
     */
    private boolean enabled = false;

    /**
     * 代理服务器地址
     */
    private String host;

    /**
     * 代理服务器端口
     */
    private int port = 8080;

    /**
     * 代理协议类型 (http/https/socks)
     */
    private String schema = "http";

    /**
     * 代理认证用户名
     */
    private String username;

    /**
     * 代理认证密码
     */
    private String password;

    /**
     * 不使用代理的主机列表，用|分隔
     */
    private String nonProxyHosts = "localhost|127.0.0.1";

    /**
     * 检查指定主机是否应该使用代理
     *
     * @param host 目标主机
     * @return 是否使用代理
     */
    public boolean shouldUseProxy(String host) {
        if (!enabled || host == null) {
            return false;
        }

        if (nonProxyHosts == null || nonProxyHosts.trim().isEmpty()) {
            return true;
        }

        String[] nonProxyHostArray = nonProxyHosts.split("\\|");
        for (String nonProxyHost : nonProxyHostArray) {
            nonProxyHost = nonProxyHost.trim();
            if (nonProxyHost.isEmpty()) {
                continue;
            }

            // 支持通配符匹配
            if (nonProxyHost.contains("*")) {
                String regex = nonProxyHost.replace(".", "\\.")
                        .replace("*", ".*");
                if (host.matches(regex)) {
                    return false;
                }
            } else if (host.equals(nonProxyHost)) {
                return false;
            }
        }

        return true;
    }
}
