package com.br.common.publisher;

/**
 * 事件包装类
 * 用于在MQ消息中传递用户信息和会话信息
 */
public class EventWrapper<T> {

    private String userId;
    private String sessionId;
    private T data;

    public EventWrapper() {
    }
    
    public EventWrapper(String userId, T data) {
        this.userId = userId;
        this.data = data;
    }
    
    public EventWrapper(String userId, String sessionId, T data) {
        this.userId = userId;
        this.sessionId = sessionId;
        this.data = data;
    }

    public T getData() {
        return data;
    }

    public void setData(T data) {
        this.data = data;
    }

    public String getUserId() {
        return userId;
    }

    public void setUserId(String userId) {
        this.userId = userId;
    }

    public String getSessionId() {
        return sessionId;
    }

    public void setSessionId(String sessionId) {
        this.sessionId = sessionId;
    }
}
