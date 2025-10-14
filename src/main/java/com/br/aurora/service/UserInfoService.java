package com.br.aurora.service;

import com.br.aurora.context.UserContext;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import jakarta.annotation.PostConstruct;
import java.util.HashMap;
import java.util.Map;

/**
 * 用户信息服务
 * 负责获取和管理用户详细信息
 * 
 * 当前使用 Mock 数据模拟用户信息，方便测试动态提示词功能
 */
@Slf4j
@Service
public class UserInfoService {
    
    /**
     * Mock 用户数据存储
     * 生产环境应该从数据库或用户服务获取
     */
    private final Map<String, UserContext> mockUserData = new HashMap<>();
    
    /**
     * 项目启动时初始化 Mock 用户数据
     */
    @PostConstruct
    public void initMockUsers() {
        log.info("🚀 正在初始化 Mock 用户数据...");
        
        // Mock 默认用户（前端默认使用）
        mockUserData.put("default-user", UserContext.builder()
                .userId("default-user")
                .userName("张三")
                .userRole("技术总监")
                .userDepartment("技术部")
                .userEmail("zhangsan@company.com")
                .build());
        
        log.info("✅ Mock 用户数据初始化完成");
        log.info("📋 默认用户: default-user (张三 - 技术总监 - 技术部)");
        log.info("💡 现在可以直接在前端聊天测试个性化提示词功能");
    }
    
    /**
     * 根据用户ID获取用户详细信息
     * 当前从 Mock 数据获取，生产环境应该从数据库或用户服务获取
     * 
     * @param userId 用户ID
     * @return 用户上下文信息
     */
    public UserContext getUserInfo(String userId) {
        try {
            // 从 Mock 数据中获取用户信息
            UserContext userContext = mockUserData.get(userId);
            
            if (userContext != null) {
                log.debug("✅ 找到用户信息: {}", userContext.getUserName());
                return userContext;
            }
            
            // 如果找不到，返回默认用户
            log.warn("⚠️ 未找到用户ID: {}, 使用默认用户", userId);
            return mockUserData.getOrDefault("default-user", UserContext.getDefault(userId));
                    
        } catch (Exception e) {
            log.error("❌ 获取用户信息失败: {}", userId, e);
            return UserContext.getDefault(userId);
        }
    }
    
    /**
     * 获取所有 Mock 用户列表（仅用于测试）
     * @return Mock 用户数据
     */
    public Map<String, UserContext> getAllMockUsers() {
        return new HashMap<>(mockUserData);
    }
}

