package com.br.proxy.sse.vo;

import com.br.common.vo.ResponseCallTool;
import com.br.common.vo.ResponseMessage;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * SSE响应数据封装类
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ResponseData<T> {
    static final String TYPE_CALL_TOOL = "callTool";
    static final String TYPE_MESSAGE = "message";

    private String type;
    private T data;

    public static ResponseData<ResponseCallTool> callTool(ResponseCallTool data) {
        return new ResponseData<ResponseCallTool>(TYPE_CALL_TOOL, data);
    }

    public static ResponseData<ResponseMessage> message(ResponseMessage data) {
        return new ResponseData<ResponseMessage>(TYPE_MESSAGE, data);
    }
    
}
