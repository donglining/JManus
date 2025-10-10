package com.br.aurora.common.publisher;

import com.br.aurora.common.vo.ResponseCallTool;
import com.br.aurora.common.vo.ResponseData;
import com.br.aurora.common.vo.ResponseMessage;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

import com.br.aurora.sse.service.SseService;

@Component
public class MessagePublisher {

    @Autowired
    private ApplicationEventPublisher applicationEventPublisher;

    @Autowired
    private SseService sseService;

    public void publishResponseMessage(String message) {
        ResponseMessage responseMessage = ResponseMessage.textAssistant(message);
        sseService.broadcast(responseMessage);
        applicationEventPublisher.publishEvent(new MessageEvent<>(responseMessage));
    }

    public void publishCallUserForm(ResponseCallTool callTool) {
        sseService.broadcast(ResponseData.callTool(callTool));
        applicationEventPublisher.publishEvent(new CallToolEvent<>(callTool));
    }

}
