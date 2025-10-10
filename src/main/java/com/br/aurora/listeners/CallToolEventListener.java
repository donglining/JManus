package com.br.aurora.listeners;

import org.springframework.context.ApplicationListener;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.br.common.publisher.CallToolEvent;
import com.br.common.vo.ResponseCallTool;
import com.br.proxy.sse.service.SseService;
import com.br.proxy.sse.vo.ResponseData;

@Component
public class CallToolEventListener implements ApplicationListener<CallToolEvent<ResponseCallTool>> {

    @Autowired
    private SseService sseService;

    @Override
    public void onApplicationEvent(CallToolEvent<ResponseCallTool> event) {
        ResponseCallTool callTool = event.getSource();
        sseService.broadcast(ResponseData.callTool(callTool));
    }

}
