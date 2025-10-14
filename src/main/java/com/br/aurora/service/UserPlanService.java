package com.br.aurora.service;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Service;

import lombok.extern.slf4j.Slf4j;

/**
 * 用户计划服务
 * 管理用户ID与计划ID的映射关系
 */
@Slf4j
@Service
public class UserPlanService {

    private final Map<String, String> userPlanMap = new ConcurrentHashMap<>();

    /**
     * 根据计划ID查询用户ID
     */
    public String queryUserByPlanId(String planId) {
        String userId = userPlanMap.get(planId);
        if (userId == null) {
            log.warn("No user found for planId: {}", planId);
        }
        return userId;
    }

    /**
     * 保存计划与用户的映射关系
     */
    public void saveUserPlan(String planId, String userId) {
        if (planId == null || userId == null) {
            log.error("Cannot save user plan with null values: planId={}, userId={}", planId, userId);
            return;
        }
        userPlanMap.put(planId, userId);
        log.debug("Saved user plan mapping: planId={}, userId={}", planId, userId);
    }

    /**
     * 删除计划映射
     */
    public void removeUserPlan(String planId) {
        String userId = userPlanMap.remove(planId);
        if (userId != null) {
            log.debug("Removed user plan mapping: planId={}, userId={}", planId, userId);
        }
    }

    /**
     * 获取所有映射数量
     */
    public int getMappingCount() {
        return userPlanMap.size();
    }
}
