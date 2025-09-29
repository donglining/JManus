package com.br.aurora.listeners;

import java.util.List;
import java.util.Map;
import java.util.HashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.alibaba.cloud.ai.manus.event.JmanusListener;
import com.alibaba.cloud.ai.manus.event.UserFormCallEvent;
import com.alibaba.cloud.ai.manus.tool.UserFormTool;
import com.alibaba.cloud.ai.manus.tool.UserFormTool.UserFormInput;
import com.br.aurora.common.publisher.MessagePublisher;
import com.br.aurora.common.vo.ResponseCallTool;

@Component
public class UserFormCallListener implements JmanusListener<UserFormCallEvent> {

    @Autowired
    private MessagePublisher messagePublisher;

    private static final Logger logger = LoggerFactory.getLogger(UserFormCallListener.class);

    @Override
    public void onEvent(UserFormCallEvent event) {
        UserFormInput userFormInput = event.getUserFormInput();
        String formId = userFormInput.getFormId();
        List<UserFormTool.ParameterItem> parameters = userFormInput.getParameters();
        Map<String, Object> parametersMap = new HashMap<>();
        if (parameters != null) {
            for (UserFormTool.ParameterItem parameter : parameters) {
                parametersMap.put(parameter.getName(), parameter.getValue());
            }
        }

        messagePublisher.publishCallUserForm(new ResponseCallTool(formId, parametersMap));
    }

}
