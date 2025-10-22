package com.br.aurora.listeners;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.alibaba.cloud.ai.manus.event.JmanusListener;
import com.alibaba.cloud.ai.manus.event.UserInteractionCallEvent;
import com.alibaba.cloud.ai.manus.tool.UserInteractionTool;
import com.alibaba.cloud.ai.manus.tool.UserInteractionTool.UserInteractionInput;
import com.br.aurora.service.PlanService;
import com.br.common.publisher.EventPublisher;
import com.br.common.vo.ResponseCallTool;

/**
 * 用户交互调用监听器
 * 监听用户交互工具调用事件，并将请求转发给前端用户
 */
@Slf4j
@Component
public class UserInteractionCallListener implements JmanusListener<UserInteractionCallEvent> {

    @Autowired
    private EventPublisher messagePublisher;
    
    @Autowired
    private PlanService planService;

    @Override
    public void onEvent(UserInteractionCallEvent event) {
        UserInteractionInput userInteractionInput = event.getUserInteractionInput();
        String planId = event.getPlanId();
        String userId = planService.getUserIdByPlanId(planId);
        
        if (userId == null) {
            log.error("[UserInteractionCallListener.onEvent] 无法发送用户交互调用: userId为空, planId={}", planId);
            return;
        }
        
        String formId = userInteractionInput.getFormId();
        List<UserInteractionTool.ParameterItem> parameters = userInteractionInput.getParameters();
        Map<String, Object> parametersMap = new HashMap<>();
        if (parameters != null) {
            for (UserInteractionTool.ParameterItem parameter : parameters) {
                parametersMap.put(parameter.getName(), parameter.getValue());
            }
        }

        // 获取 sessionId（如果存在）
        String sessionId = planService.getSessionIdByPlanId(planId);
        
        log.info("[UserInteractionCallListener.onEvent] 发送用户交互工具调用, planId={}, userId={}, sessionId={}, formId={}", 
            planId, userId, sessionId, formId);
        
        // 创建 ResponseCallTool 并传入 planId
        ResponseCallTool callTool = new ResponseCallTool(formId, parametersMap, planId);
        
        // ✅ 优先使用带 sessionId 的方法（精确推送）
        if (sessionId != null && !sessionId.isEmpty()) {
            messagePublisher.publishToolCall(userId, sessionId, callTool);
        } else {
            // 向后兼容：如果没有 sessionId，使用旧方法（会广播）
            messagePublisher.publishToolCall(userId, callTool);
        }
    }

}
