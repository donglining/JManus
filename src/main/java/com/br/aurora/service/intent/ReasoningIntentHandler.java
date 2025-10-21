package com.br.aurora.service.intent;

import com.br.aurora.service.IntentParserService.Intent;
import com.br.aurora.service.ReasoningService;
import com.br.common.vo.ResponseMessage;
import com.br.proxy.sse.service.SseService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * REASONING 意图处理器
 * 负责处理需要多步推理的复杂问题
 * 
 * AI 会自主决定如何回答，包括：
 * - 查询用户信息
 * - 查询知识库规则
 * - 进行计算推导
 * - 匹配操作模板
 */
@Slf4j
@Component
public class ReasoningIntentHandler implements IntentHandler {
    
    @Autowired
    private ReasoningService reasoningService;
    
    @Autowired
    private SseService sseService;
    
    @Override
    public String handle(Intent intent, String userId) {
        try {
            log.info("[ReasoningIntentHandler.handle] 开始推理，问题: {}", intent.getContent());
            String sessionId = sseService.generateId();
            // 使用 ReasoningService 进行推理
            String answer = reasoningService.performReasoning(intent.getContent(), userId,sessionId);
            
            log.info("[ReasoningIntentHandler.handle] 推理完成，答案长度: {}", answer.length());
            
            // 通过 SSE 推送答案
            sseService.broadcast(userId, 
                ResponseMessage.text(sseService.generateId(), "assistant", answer));
            
            return "已完成推理并给出答案";
            
        } catch (Exception e) {
            log.error("[ReasoningIntentHandler.handle] 推理失败", e);
            
            // 发送错误消息
            String errorMessage = "抱歉，推理过程中出现错误，请稍后重试";
            sseService.broadcast(userId, 
                ResponseMessage.text(sseService.generateId(), "assistant", errorMessage));
            
            return "推理失败: " + e.getMessage();
        }
    }
}

