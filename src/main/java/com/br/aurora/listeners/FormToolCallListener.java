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
import com.br.aurora.common.publisher.MessagePublisher;
import com.br.aurora.common.vo.ResponseCallTool;

@Component
public class FormToolCallListener implements JmanusListener<FormToolCallEvent> {

    @Autowired
    private MessagePublisher messagePublisher;

    private static final Logger logger = LoggerFactory.getLogger(FormToolCallListener.class);

    @Override
    public void onEvent(FormToolCallEvent event) {
        FormInputTool.UserFormInput userFormInput = event.getUserFormInput();
        Map<String, Object> parametersMap = new HashMap<>();
        parametersMap.put("inputs", userFormInput.getInputs());
        parametersMap.put("description", userFormInput.getDescription());
        parametersMap.put("title", userFormInput.getTitle());
        messagePublisher.publishCallUserForm(new ResponseCallTool("sys_dynamic_form_input", parametersMap));
    }

}
