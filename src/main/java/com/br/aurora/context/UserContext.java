package com.br.aurora.context;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 用户上下文信息
 * 用于在提示词中注入个性化的用户信息
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UserContext {
    
    /**
     * 用户ID
     */
    private String userId;
    
    /**
     * 用户名称
     */
    private String userName;
    
    /**
     * 用户角色
     */
    private String userRole;
    
    /**
     * 所属部门
     */
    private String userDepartment;
    
    /**
     * 用户邮箱
     */
    private String userEmail;
    
    /**
     * 额外的用户属性（可选）
     */
    private java.util.Map<String, Object> attributes;
    
    /**
     * 获取默认的用户上下文（当无法获取用户信息时使用）
     */
    public static UserContext getDefault(String userId) {
        return UserContext.builder()
                .userId(userId != null ? userId : "default-user")
                .userName("访客用户")
                .userRole("普通用户")
                .userDepartment("未分配")
                .build();
    }
}

