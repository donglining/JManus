package com.br.common.publisher;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.br.common.vo.ResponseCallTool;
import com.br.common.vo.ResponseMessage;
import com.br.proxy.sse.service.SseService;
import com.br.proxy.sse.vo.ResponseData;

import lombok.extern.slf4j.Slf4j;

/**
 * 事件发布器，用于向用户发送消息和工具调用
 */
@Slf4j
@Component
public class EventPublisher {

    @Autowired
    private SseService sseService;

    /**
     * 发布请求消息
     * @param userId 用户ID
     * @param message 消息内容
     */
    public void publishRequestMessage(String userId, String message) {
        if (userId == null) {
            log.warn("Cannot publish request message: userId is null");
            return;
        }
        ResponseMessage responseMessage = ResponseMessage.text(sseService.generateId(), "user", message);
        sseService.broadcast(userId, responseMessage);
    }

    /**
     * 发布响应消息
     * @param userId 用户ID
     * @param message 消息内容
     */
    public void publishResponseMessage(String userId, String message) {
        if (userId == null) {
            log.warn("Cannot publish response message: userId is null");
            return;
        }
        ResponseMessage responseMessage = ResponseMessage.text(sseService.generateId(), "assistant", message);
        sseService.broadcast(userId, responseMessage);
    }

    /**
     * 发布工具调用
     * @param userId 用户ID
     * @param tool 工具调用对象
     */
    public void publishToolCall(String userId, ResponseCallTool tool) {
        if (userId == null) {
            log.warn("Cannot publish tool call: userId is null");
            return;
        }
        ResponseData<ResponseCallTool> responseData = ResponseData.callTool(tool);
        sseService.broadcast(userId, responseData);
    }
}
