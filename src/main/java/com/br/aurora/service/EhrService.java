package com.br.aurora.service;

import com.br.erp.ehr.model.EmployeeBean;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.net.Proxy;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * EHR 服务 - 使用 OkHttp 直连（绕过 JVM 代理）
 * 
 * @author aurora-core
 */
@Slf4j
@Service
public class EhrService {

    @Value("${ehr.starter.url}")
    private String ehrUrl;

    @Value("${ehr.starter.token}")
    private String ehrToken;

    private final OkHttpClient okHttpClient;
    private final ObjectMapper objectMapper;

    public EhrService(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        
        // 创建 OkHttpClient，显式指定 NO_PROXY 确保直连
        this.okHttpClient = new OkHttpClient.Builder()
                .proxy(Proxy.NO_PROXY)  // 强制直连，不使用任何代理
                .connectTimeout(30, TimeUnit.SECONDS)
                .readTimeout(5, TimeUnit.MINUTES)
                .writeTimeout(30, TimeUnit.SECONDS)
                .build();
        
        log.info("✅ EhrService initialized with OkHttp (direct connection, bypassing proxy)");
    }

    /**
     * 根据用户名获取员工信息
     * 
     * @param username 用户名
     * @return 员工信息，如果未找到或出错返回 null
     */
    public EmployeeBean getEmployeeByUsername(String username) {
        try {
            if (!StringUtils.hasText(username)) {
                log.warn("getEmployeeByUsername: username is blank");
                return null;
            }

            String url = ehrUrl + "/api/open/getEmpOARedis?token=" + ehrToken + "&casId=" + username;
            
            log.debug("Calling EHR API (direct connection): {}", url);

            // 构建请求
            Request request = new Request.Builder()
                    .url(url)
                    .get()
                    .build();

            // 执行请求
            try (Response response = okHttpClient.newCall(request).execute()) {
                if (!response.isSuccessful()) {
                    log.error("EHR API call failed, HTTP status: {}", response.code());
                    return null;
                }

                String responseBody = response.body() != null ? response.body().string() : null;
                if (responseBody == null) {
                    log.error("EHR API returned empty response");
                    return null;
                }

                log.debug("EHR API response: {}", responseBody);

                // 解析响应
                Result<List<EmployeeBean>> result = objectMapper.readValue(
                        responseBody,
                        new TypeReference<Result<List<EmployeeBean>>>() {}
                );

                if (result != null && result.ok() && !CollectionUtils.isEmpty(result.getResult())) {
                    EmployeeBean employee = result.getResult().get(0);
                    log.info("✅ Successfully retrieved employee: {}", username);
                    return employee;
                }

                log.error("getEmployeeByUsername failed, code={}, msg={}", 
                        result != null ? result.getCode() : null, 
                        result != null ? result.getMessage() : null);
            }

        } catch (Exception e) {
            log.error("EhrService->getEmployeeByUsername error for username: {}", username, e);
        }

        return null;
    }

    /**
     * 内部类：EHR API 返回结果
     */
    public static class Result<T> {
        private Integer code;
        private String message;
        private T result;

        public boolean ok() {
            // EHR 接口成功返回 code = 0，而不是 200
            return code != null && code == 0;
        }

        public Integer getCode() {
            return code;
        }

        public void setCode(Integer code) {
            this.code = code;
        }

        public String getMessage() {
            return message;
        }

        public void setMessage(String message) {
            this.message = message;
        }

        public T getResult() {
            return result;
        }

        public void setResult(T result) {
            this.result = result;
        }
    }
}

