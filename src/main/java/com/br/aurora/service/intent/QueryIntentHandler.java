package com.br.aurora.service.intent;

import com.br.aurora.service.ChatService;
import com.br.aurora.service.CybertronService;
import com.br.aurora.service.IntentParserService.Intent;
import com.br.common.vo.ResponseMessage;
import com.br.proxy.sse.service.SseService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * QUERY 意图处理器
 * 负责处理查询类意图（查询知识库）
 * 
 * 参考原 ChatService.handleComplexQuery() 实现
 */
@Slf4j
@Component
public class QueryIntentHandler implements IntentHandler {
    
    @Autowired
    private CybertronService cybertronService;
    
    @Autowired
    private ChatService chatService;
    
    @Autowired
    private SseService sseService;
    
    @Override
    public String handle(Intent intent, String userId) {
        try {
            log.info("[QueryIntentHandler.handle] 开始查询赛博坦知识库，问题: {}", intent.getContent());
            
            String knowledgeAnswer = cybertronService.query(intent.getContent(), userId);
            
            // 判断是否是真正的知识库答案
            if (knowledgeAnswer != null && !knowledgeAnswer.trim().isEmpty() 
                && cybertronService.isValidKnowledgeAnswer(intent.getContent(), knowledgeAnswer)) {
                
                log.info("[QueryIntentHandler.handle] 知识库检索到有效答案，通过AI重新组织回答");
                
                // 通过 ChatService 处理知识库答案（会自动通过 SSE 推送）
//                chatService.handleKnowledgeBaseAnswer(intent.getContent(), knowledgeAnswer, userId);
                
                return "已从知识库获取到相关信息并为您组织回答";
            }
            
            log.warn("[QueryIntentHandler.handle] 知识库未找到有效答案");
            
            // 知识库无答案，返回友好提示
            String fallbackMessage = "很抱歉，我在知识库中没有找到相关信息。您可以：\n" +
                    "1. 尝试换个方式描述您的问题\n" +
                    "2. 联系人力资源部门获取更准确的信息\n" +
                    "3. 如果需要执行具体任务，请明确告诉我需要做什么操作";
            
            sseService.broadcast(userId, 
                ResponseMessage.text(sseService.generateId(), "assistant", fallbackMessage));
            
            return "知识库未找到相关信息";
            
        } catch (Exception e) {
            log.error("[QueryIntentHandler.handle] 知识库查询失败", e);
            
            // 发送错误消息
            String errorMessage = "抱歉，查询过程中出现错误，请稍后重试";
            sseService.broadcast(userId, 
                ResponseMessage.text(sseService.generateId(), "assistant", errorMessage));
            
            return "查询失败: " + e.getMessage();
        }
    }
}

