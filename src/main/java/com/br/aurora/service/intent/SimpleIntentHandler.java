package com.br.aurora.service.intent;

import com.br.aurora.service.ChatService;
import com.br.aurora.service.IntentParserService.Intent;
import com.br.common.vo.ResponseMessage;
import com.br.proxy.sse.service.SseService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * SIMPLE 意图处理器
 * 负责处理简单问题（闲聊、问候、个人信息查询）
 * 
 * 参考原 ChatService.handleSimpleQuestion() 实现
 */
@Slf4j
@Component
public class SimpleIntentHandler implements IntentHandler {
    
    @Autowired
    private ChatService chatService;
    
    @Autowired
    private SseService sseService;
    
    @Override
    public String handle(Intent intent, String userId) {
        try {
            log.info("[SimpleIntentHandler.handle] 开始生成简单问题的 AI 回答，问题: {}", intent.getContent());
            String sessionId = sseService.generateId();
            // 使用 ChatService 的简单问题处理方法（会自动通过 SSE 推送）
            chatService.handleSimpleQuestion(intent.getContent(), userId, sessionId);
            
            return "已为您生成回答";
            
        } catch (Exception e) {
            log.error("[SimpleIntentHandler.handle] 处理简单问题时出错", e);
            
            // 发送错误消息
            String errorMessage = "抱歉，回答生成过程中出现错误，请稍后重试";
            sseService.broadcast(userId, 
                ResponseMessage.text(sseService.generateId(), "assistant", errorMessage));
            
            return "回答失败: " + e.getMessage();
        }
    }
}

