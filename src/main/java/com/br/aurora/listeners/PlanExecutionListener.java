package com.br.aurora.listeners;

import com.alibaba.cloud.ai.manus.event.JmanusListener;
import com.alibaba.cloud.ai.manus.event.PlanExecutionEvent;
import com.alibaba.cloud.ai.manus.runtime.entity.vo.PlanExecutionResult;
import com.br.aurora.common.publisher.MessagePublisher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Component
public class PlanExecutionListener implements JmanusListener<PlanExecutionEvent> {

    @Autowired
    private MessagePublisher messagePublisher;

    private static final Logger logger = LoggerFactory.getLogger(PlanExecutionListener.class);

    @Override
    public void onEvent(PlanExecutionEvent event) {
        PlanExecutionResult planExecutionResult = event.getPlanExecutionResult();
        messagePublisher.publishResponseMessage(planExecutionResult.getFinalResult());
    }

}
