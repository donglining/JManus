package com.br.aurora.service;


import java.util.HashMap;
import java.util.Map;

import org.springframework.stereotype.Service;

@Service
public class UserPlanService {

    Map<String,String> userPlanMap = new HashMap<>();
    public String queryUserByPlanId(String planId) {
        return userPlanMap.get(planId);
    }

    public void saveUserPlan(String planId,String userId) {
        userPlanMap.put(planId, userId);
    }
}
