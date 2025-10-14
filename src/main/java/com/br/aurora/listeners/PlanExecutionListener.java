package com.br.aurora.listeners;

import com.alibaba.cloud.ai.manus.event.JmanusListener;
import com.alibaba.cloud.ai.manus.event.PlanExecutionEvent;
import com.alibaba.cloud.ai.manus.runtime.entity.vo.PlanExecutionResult;
import com.br.aurora.service.UserPlanService;
import com.br.common.publisher.EventPublisher;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * 计划执行监听器
 * 监听计划执行完成事件，并将结果推送给用户
 */
@Slf4j
@Component
public class PlanExecutionListener implements JmanusListener<PlanExecutionEvent> {

    @Autowired
    private EventPublisher messagePublisher;
    @Autowired
    private UserPlanService userPlanService;

    @Override
    public void onEvent(PlanExecutionEvent event) {
        PlanExecutionResult planExecutionResult = event.getPlanExecutionResult();
        String planId = event.getPlanId();
        String userId = userPlanService.queryUserByPlanId(planId);
        
        if (userId == null) {
            log.error("Cannot send plan execution result: userId is null for planId={}", planId);
            return;
        }
        
        messagePublisher.publishResponseMessage(userId, planExecutionResult.getFinalResult());
    }

}
