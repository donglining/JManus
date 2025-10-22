package com.br.aurora.listeners;

import java.util.HashMap;
import java.util.Map;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.alibaba.cloud.ai.manus.event.JmanusListener;
import com.alibaba.cloud.ai.manus.event.FormToolCallEvent;
import com.alibaba.cloud.ai.manus.tool.FormInputTool;
import com.br.aurora.service.PlanService;
import com.br.common.publisher.EventPublisher;
import com.br.common.vo.ResponseCallTool;

/**
 * 表单工具调用监听器
 * 监听动态表单输入工具调用事件，并管理表单数据收集
 */
@Slf4j
@Component
public class FormToolCallListener implements JmanusListener<FormToolCallEvent> {

    @Autowired
    private EventPublisher messagePublisher;
    
    @Autowired
    private PlanService planService;

    @Override
    public void onEvent(FormToolCallEvent event) {
        FormInputTool.UserFormInput userFormInput = event.getUserFormInput();
        String planId = event.getPlanId();
        String userId = planService.getUserIdByPlanId(planId);
        
        if (userId == null) {
            log.error("[FormToolCallListener.onEvent] 无法发送表单调用: userId为空, planId={}", planId);
            return;
        }
        
        Map<String, Object> parametersMap = new HashMap<>();
        parametersMap.put("inputs", userFormInput.getInputs());
        parametersMap.put("description", userFormInput.getDescription());
        parametersMap.put("title", userFormInput.getTitle());
        
        // 获取 sessionId（如果存在）
        String sessionId = planService.getSessionIdByPlanId(planId);
        
        log.info("[FormToolCallListener.onEvent] 发送表单工具调用, planId={}, userId={}, sessionId={}", 
            planId, userId, sessionId);
        
        // 创建 ResponseCallTool 并传入 planId
        ResponseCallTool callTool = new ResponseCallTool("sys_dynamic_form_input", parametersMap, planId);
        
        // ✅ 优先使用带 sessionId 的方法（精确推送）
        if (sessionId != null && !sessionId.isEmpty()) {
            messagePublisher.publishToolCall(userId, sessionId, callTool);
        } else {
            // 向后兼容：如果没有 sessionId，使用旧方法（会广播）
            messagePublisher.publishToolCall(userId, callTool);
        }
    }

}
