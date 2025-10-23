package com.br.aurora.service;

import com.br.aurora.context.UserContext;
import com.br.aurora.context.UserContextHolder;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import jakarta.annotation.PostConstruct;

import java.io.IOException;
import java.io.PrintWriter;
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
    @Value("${spring.profiles.active}")
    private String env;
    
    /**
     * Mock 用户数据存储
     * 生产环境应该从数据库或用户服务获取
     */
    private final Map<String, UserContext> mockUserData = new HashMap<>();
    
    /**
     * 项目启动时初始化 Mock 用户数据
     */
//    @PostConstruct
//    public void initMockUsers() {
//        log.info("🚀 正在初始化 Mock 用户数据...");
//
//        // 郭广旭的员工信息（基于 EHR 系统数据）
//        UserContext guoGuangxu = UserContext.builder()
//                // 基础信息
//                .userId("guangxu.guo")
//                .userName("郭广旭")
//                .userEmail("guangxu.guo@brgroup.com")
//                .jobNumber("BR3713")
//                .code("3713")
//                // 职位信息
//                .userRole("运维工程师")
//                .type(2) // 正式员工
//                // 部门信息
//                .userDepartment("运维部")
//                .wholeName("研发技术平台/运维部")
//                .firstDepOaName("研发技术平台")
//                .secondDepOaName("运维部")
//                .basicDepOaId("3553354676904935872")
//                .deptLevel(2)
//                // 上级信息
//                .superiorCasId("wen.lei")
//                .superiorName("雷文")
//                // 公司信息
//                .curCompany("睿博")
//                .base("天津")
//                .nationality("中国")
//                // 员工状态
//                .gender("男")
//                .entryTime("2024-04-17")
//                .positiveDate("2024-02-29")
//                .leaveStatus(0) // 在职
//                .leaveTime(null) // 未离职
//                .requiresAttendance(1) // 坐班
//                .build();
//
//        // 同时注册 guangxu.guo 和 default-user
//        mockUserData.put("guangxu.guo", guoGuangxu);
//        mockUserData.put("default-user", guoGuangxu);
//
//        log.info("✅ Mock 用户数据初始化完成");
//        log.info("📋 默认用户: guangxu.guo (郭广旭 - 运维工程师 - 运维部)");
//        log.info("📧 邮箱: guangxu.guo@brgroup.com");
//        log.info("🏢 部门全路径: 研发技术平台/运维部");
//        log.info("👤 直属上级: 雷文 (wen.lei)");
//        log.info("💡 现在可以直接在前端聊天测试个性化提示词功能");
//    }
//
    /**
     * 根据用户ID获取用户详细信息
     * 当前从 Mock 数据获取，生产环境应该从数据库或用户服务获取
     * 
     * @param userId 用户ID
     * @return 用户上下文信息
     */
    public UserContext getUserInfo(String userId) {
        try {
            // // 从 Mock 数据中获取用户信息
            // UserContext userContext = mockUserData.get(userId);
            // 从 UserContextHolder 数据中获取用户信息
            UserContext userContext = UserContextHolder.getContext();
            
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

    public boolean isLogin(HttpServletResponse response) throws IOException {
        UserContext currentUser = UserContextHolder.getContext();
        if (currentUser != null && StringUtils.isNotEmpty(currentUser.getUserId())) {
            return true;
        }
        // dev，不用登录
//        if ("dev".equals(env)) {
//            UserContextHolder.setContext(mockUserData.get("default-user"));
//            return true;
//        }
        // 用户未登录，则拦截，前端跳转到指定的页面
        log.info("currentUser is null,show login tip");
        // 这里应该判断他是否登陆
        response.setCharacterEncoding("UTF-8");
        response.setContentType("text/json;charset=utf-8");
        PrintWriter pw = response.getWriter();
        pw.println("{\"errorCode\":403,\"message\":\"登录失效，请重新登录\"}");
        pw.flush();
        return false;
    }
}

