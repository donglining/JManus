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
import com.br.aurora.service.UserPlanService;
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
    private UserPlanService userPlanService;

    @Override
    public void onEvent(UserInteractionCallEvent event) {
        UserInteractionInput userInteractionInput = event.getUserInteractionInput();
        String planId = event.getPlanId();
        String userId = userPlanService.queryUserByPlanId(planId);
        String formId = userInteractionInput.getFormId();
        List<UserInteractionTool.ParameterItem> parameters = userInteractionInput.getParameters();
        Map<String, Object> parametersMap = new HashMap<>();
        if (parameters != null) {
            for (UserInteractionTool.ParameterItem parameter : parameters) {
                parametersMap.put(parameter.getName(), parameter.getValue());
            }
        }

        messagePublisher.publishToolCall(userId, new ResponseCallTool(formId, parametersMap));
    }

}
