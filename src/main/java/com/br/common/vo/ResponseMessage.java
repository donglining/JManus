package com.br.common.vo;

import java.util.List;
import java.util.Arrays;

import cn.hutool.core.lang.UUID;

public class ResponseMessage {

    static final String ROLE_USER = "user";
    static final String ROLE_ASSISTANT = "assistant";
    static final String ROLE_SYSTEM = "system";

    private String id;
    private String role;
    private String type;
    
    private List<Object> contents;

    public ResponseMessage() {
    }

    public ResponseMessage(String id, String role, List<Object> contents) {
        this.id = id;
        this.role = role;
        this.contents = contents;
    }
    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getRole() {
        return role;
    }

    public void setRole(String role) {
        this.role = role;
    }

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public Object getContents() {
        return contents;
    }

    public void setContents(List<Object> contents) {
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
