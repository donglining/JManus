package com.br.common.publisher;

public class EventWrapper<T> {

    private String userId;
    private T data;

    public EventWrapper() {
    }
    public EventWrapper(String userId, T data) {
        this.userId = userId;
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
}
