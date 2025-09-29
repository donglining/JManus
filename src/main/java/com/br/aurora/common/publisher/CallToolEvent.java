package com.br.aurora.common.publisher;


import org.springframework.context.ApplicationEvent;

public class CallToolEvent<ResponseCallTool> extends ApplicationEvent {

    public CallToolEvent(ResponseCallTool source) {
        super(source);
    }
    
    public ResponseCallTool getSource() {
        return (ResponseCallTool) super.getSource();
    }
}
