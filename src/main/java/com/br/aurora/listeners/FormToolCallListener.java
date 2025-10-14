package com.br.aurora.listeners;

import java.util.Map;
import java.util.HashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.alibaba.cloud.ai.manus.event.JmanusListener;
import com.alibaba.cloud.ai.manus.event.FormToolCallEvent;
import com.alibaba.cloud.ai.manus.tool.FormInputTool;
import com.br.aurora.service.UserPlanService;
import com.br.common.publisher.EventPublisher;
import com.br.common.vo.ResponseCallTool;

@Component
public class FormToolCallListener implements JmanusListener<FormToolCallEvent> {

    @Autowired
    private EventPublisher messagePublisher;
    @Autowired
    private UserPlanService userPlanService;
    private static final Logger logger = LoggerFactory.getLogger(FormToolCallListener.class);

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
