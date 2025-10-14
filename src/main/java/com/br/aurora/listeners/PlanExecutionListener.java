package com.br.aurora.listeners;

import com.alibaba.cloud.ai.manus.event.JmanusListener;
import com.alibaba.cloud.ai.manus.event.PlanExecutionEvent;
import com.alibaba.cloud.ai.manus.runtime.entity.vo.PlanExecutionResult;
import com.br.aurora.service.UserPlanService;
import com.br.common.publisher.EventPublisher;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Component
public class PlanExecutionListener implements JmanusListener<PlanExecutionEvent> {

    @Autowired
    private EventPublisher messagePublisher;
    @Autowired
    private UserPlanService userPlanService;
    private static final Logger logger = LoggerFactory.getLogger(PlanExecutionListener.class);

    @Override
    public void onEvent(PlanExecutionEvent event) {
        PlanExecutionResult planExecutionResult = event.getPlanExecutionResult();
        String planId = event.getPlanId();
        String userId = userPlanService.queryUserByPlanId(planId);
        messagePublisher.publishResponseMessage(userId,planExecutionResult.getFinalResult());
    }

}
