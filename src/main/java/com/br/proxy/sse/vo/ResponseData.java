package com.br.proxy.sse.vo;

import com.br.common.vo.ResponseCallTool;
import com.br.common.vo.ResponseMessage;

public class ResponseData<T> {
    static final String TYPE_CALL_TOOL = "callTool";
    static final String TYPE_MESSAGE = "message";

    private String type;

    private T data;

    public ResponseData(String type, T data) {
        this.type = type;
        this.data = data;
    }

    public T getData() {
        return data;
    }

    public void setData(T data) {
        this.data = data;
    }

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public static ResponseData<ResponseCallTool> callTool(ResponseCallTool data) {
        return new ResponseData<ResponseCallTool>(TYPE_CALL_TOOL, data);
    }

    public static ResponseData<ResponseMessage> message(ResponseMessage data) {
        return new ResponseData<ResponseMessage>(TYPE_MESSAGE, data);
    }
    
}
