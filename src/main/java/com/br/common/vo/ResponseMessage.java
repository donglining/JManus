package com.br.common.vo;

import java.util.Arrays;
import java.util.List;

import cn.hutool.core.lang.UUID;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 响应消息封装类
 */
@Data
@NoArgsConstructor
public class ResponseMessage {

    static final String ROLE_USER = "user";
    static final String ROLE_ASSISTANT = "assistant";
    static final String ROLE_SYSTEM = "system";

    private String id;
    private String role;
    private String type;
    private List<Object> contents;

    public ResponseMessage(String id, String role, List<Object> contents) {
        this.id = id;
        this.role = role;
        this.contents = contents;
    }

    public static ResponseMessage textAssistant(String content) {
        return new ResponseMessage(UUID.randomUUID().toString(), ROLE_ASSISTANT, Arrays.asList(ResponseMessageContent.text(content)));
    }
    
    public static ResponseMessage textUser(String content) {
        return new ResponseMessage(UUID.randomUUID().toString(), ROLE_USER, Arrays.asList(ResponseMessageContent.text(content)));
    }

    public static ResponseMessage text(String role,String content) {
        return new ResponseMessage(UUID.randomUUID().toString(), role, Arrays.asList(ResponseMessageContent.text(content)));
    }

    public static ResponseMessage text(String id,String role,String content) {
        return new ResponseMessage(id, role, Arrays.asList(ResponseMessageContent.text(content)));
    }

    public static ResponseMessage image(String id,String role,String url) {
        return new ResponseMessage(id, role, Arrays.asList(ResponseMessageContent.image(url)));
    }

    public static ResponseMessage audio(String id,String role,String url) {
        return new ResponseMessage(id, role, Arrays.asList(ResponseMessageContent.audio(url)));
    }

    public static ResponseMessage video(String id,String role,String url) {
        return new ResponseMessage(id, role, Arrays.asList(ResponseMessageContent.video(url)));
    }
}
