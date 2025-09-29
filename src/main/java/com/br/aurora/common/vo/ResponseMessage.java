package com.br.aurora.common.vo;

import cn.hutool.core.lang.UUID;

public class ResponseMessage {
    static final String TYPE_TEXT = "text";
    static final String TYPE_IMAGE = "image";
    static final String TYPE_AUDIO = "audio";
    static final String TYPE_VIDEO = "video";

    static final String ROLE_USER = "user";
    static final String ROLE_ASSISTANT = "assistant";
    static final String ROLE_SYSTEM = "system";

    private String id;
    private String role;
    private String type;
    
    private Object content;

    public ResponseMessage(String id, String role, String type, Object content) {
        this.id = id;
        this.role = role;
        this.type = type;
        this.content = content;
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

    public Object getContent() {
        return content;
    }

    public void setContent(Object content) {
        this.content = content;
    }

    public static ResponseMessage textAssistant(String content) {
        return new ResponseMessage(UUID.randomUUID().toString(), ROLE_ASSISTANT, TYPE_TEXT, content);
    }
    
    public static ResponseMessage textUser(String content) {
        return new ResponseMessage(UUID.randomUUID().toString(), ROLE_USER, TYPE_TEXT, content);
    }

    public static ResponseMessage text(String role,String content) {
        return new ResponseMessage(UUID.randomUUID().toString(), role, TYPE_TEXT, content);
    }

    public static ResponseMessage text(String id,String role,String content) {
        return new ResponseMessage(id, role, TYPE_TEXT, content);
    }

    public static ResponseMessage image(String id,String role,String content) {
        return new ResponseMessage(id, role, TYPE_IMAGE, content);
    }

    public static ResponseMessage audio(String id,String role,String content) {
        return new ResponseMessage(id, role, TYPE_AUDIO, content);
    }

    public static ResponseMessage video(String id,String role,String content) {
        return new ResponseMessage(id, role, TYPE_VIDEO, content);
    }
}
