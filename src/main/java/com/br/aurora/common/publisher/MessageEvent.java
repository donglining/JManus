package com.br.aurora.common.publisher;

import com.br.aurora.common.vo.ResponseMessage;

public class MessageEvent<T extends ResponseMessage> {

    private T message;

    public MessageEvent(T message) {
        this.message = message;
    }
    
    public T getMessage() {
        return message;
    }
    
    public void setMessage(T message) {
        this.message = message;
    }

}
