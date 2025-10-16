package com.br.aurora.listeners;

import org.apache.rocketmq.spring.annotation.RocketMQMessageListener;
import org.apache.rocketmq.spring.core.RocketMQListener;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.br.aurora.service.ChatService;
import com.br.common.publisher.EventPublisher;
import com.br.common.publisher.EventWrapper;
import com.br.common.util.JsonUtil;
import com.fasterxml.jackson.core.type.TypeReference;

/**
 * 工具调用事件监听器
 * 将工具调用事件发布到SSE
 */
@Component
@RocketMQMessageListener(topic = EventPublisher.TOPIC,
        consumerGroup = "aurora-proxy-reqm-consumer-group", selectorExpression = "request-message")
public class RequestMessageEventListener implements RocketMQListener<String> {

    @Autowired
    private ChatService chatService;
    @Override
    public void onMessage(String message) {
        System.out.println("Received request-message message: " + message);
        EventWrapper<String> eventWrapper = JsonUtil.fromJsonString(message, new TypeReference<>() {
        });
        String userId = eventWrapper.getUserId();
        chatService.handleChat(userId, eventWrapper.getData());
    }

}
