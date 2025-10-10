package com.br.aurora.listeners;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.alibaba.cloud.ai.manus.event.JmanusListener;
import com.alibaba.cloud.ai.manus.event.UserInteractionCallEvent;
import com.alibaba.cloud.ai.manus.tool.UserInteractionTool;
import com.alibaba.cloud.ai.manus.tool.UserInteractionTool.UserInteractionInput;
import com.br.aurora.common.publisher.MessagePublisher;
import com.br.aurora.common.vo.ResponseCallTool;

@Component
public class UserInteractionCallListener implements JmanusListener<UserInteractionCallEvent> {

    @Autowired
    private MessagePublisher messagePublisher;

    private static final Logger logger = LoggerFactory.getLogger(UserInteractionCallListener.class);

    @Override
    public void onEvent(UserInteractionCallEvent event) {
        UserInteractionInput userInteractionInput = event.getUserInteractionInput();
        String formId = userInteractionInput.getFormId();
        List<UserInteractionTool.ParameterItem> parameters = userInteractionInput.getParameters();
        Map<String, Object> parametersMap = new HashMap<>();
        if (parameters != null) {
            for (UserInteractionTool.ParameterItem parameter : parameters) {
                parametersMap.put(parameter.getName(), parameter.getValue());
            }
        }

        messagePublisher.publishCallUserForm(new ResponseCallTool(formId, parametersMap));
    }

}
