package com.br.common.publisher;

import com.br.common.vo.ResponseCallTool;
import com.br.common.vo.ResponseMessage;
import com.br.proxy.sse.service.SseService;
import com.br.proxy.sse.vo.ResponseData;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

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
