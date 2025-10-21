package com.br.aurora.listeners;

import com.alibaba.cloud.ai.manus.runtime.service.UserInputService;
import com.br.common.publisher.EventWrapper;
import com.br.common.util.JsonUtil;
import com.br.common.vo.FormSubmitRequest;
import com.fasterxml.jackson.core.type.TypeReference;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.spring.annotation.RocketMQMessageListener;
import org.apache.rocketmq.spring.core.RocketMQListener;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * 表单提交监听器
 * 监听来自Proxy层的表单提交消息，并调用Manus层的UserInputService处理
 */
@Slf4j
@Component
@RocketMQMessageListener(
    topic = "AURORA-PROXY-EVENT-TOPIC",
    consumerGroup = "aurora-form-submit-consumer",
    selectorExpression = "form-submit"
)
public class FormSubmitListener implements RocketMQListener<String> {

    @Autowired
    private UserInputService userInputService;

    @Override
    public void onMessage(String message) {
        try {
            log.info("[FormSubmitListener] 收到表单提交消息: {}", message);
            
            // 解析消息为 EventWrapper<FormSubmitRequest>
            EventWrapper<FormSubmitRequest> eventWrapper = JsonUtil.fromJsonString(
                message, 
                new TypeReference<EventWrapper<FormSubmitRequest>>() {}
            );
            
            if (eventWrapper == null || eventWrapper.getData() == null) {
                log.error("[FormSubmitListener] 消息解析失败或数据为空");
                return;
            }
            
            String userId = eventWrapper.getUserId();
            FormSubmitRequest formSubmitRequest = eventWrapper.getData();
            
            if (formSubmitRequest == null) {
                log.error("[FormSubmitListener] FormSubmitRequest解析失败");
                return;
            }
            
            String planId = formSubmitRequest.getPlanId();
            
            log.info("[FormSubmitListener] 开始处理表单提交: planId={}, userId={}, formData={}",
                planId, userId, formSubmitRequest.getFormData());
            
            // 调用Manus层的UserInputService处理表单提交
            boolean success = userInputService.submitUserInputs(planId, formSubmitRequest.getFormData());
            
            if (success) {
                log.info("[FormSubmitListener] 表单提交成功: planId={}", planId);
            } else {
                log.warn("[FormSubmitListener] 表单提交失败（Plan可能不在等待状态）: planId={}", planId);
            }
            
        } catch (IllegalArgumentException e) {
            log.error("[FormSubmitListener] 表单提交参数错误: {}", e.getMessage());
        } catch (Exception e) {
            log.error("[FormSubmitListener] 处理表单提交消息异常", e);
        }
    }
}

