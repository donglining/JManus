package com.br.aurora.listeners;

import java.util.HashMap;
import java.util.Map;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.alibaba.cloud.ai.manus.event.JmanusListener;
import com.alibaba.cloud.ai.manus.event.FormToolCallEvent;
import com.alibaba.cloud.ai.manus.tool.FormInputTool;
import com.br.aurora.service.UserPlanService;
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
    private UserPlanService userPlanService;

    @Override
    public void onEvent(FormToolCallEvent event) {
        FormInputTool.UserFormInput userFormInput = event.getUserFormInput();
        String planId = event.getPlanId();
        String userId = userPlanService.queryUserByPlanId(planId);
        Map<String, Object> parametersMap = new HashMap<>();
        parametersMap.put("inputs", userFormInput.getInputs());
        parametersMap.put("description", userFormInput.getDescription());
        parametersMap.put("title", userFormInput.getTitle());
        messagePublisher.publishToolCall(userId,new ResponseCallTool("sys_dynamic_form_input", parametersMap));
    }

}
