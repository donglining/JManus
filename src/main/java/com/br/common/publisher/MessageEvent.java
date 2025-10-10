package com.br.common.publisher;

import com.br.common.vo.ResponseMessage;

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
