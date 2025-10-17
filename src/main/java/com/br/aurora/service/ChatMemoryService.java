package com.br.aurora.service;

import com.alibaba.cloud.ai.manus.config.ManusProperties;
import com.alibaba.cloud.ai.manus.llm.LlmService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

/**
 * 聊天记忆管理服务
 * 负责管理用户对话的历史记忆，包括保存、获取和清理
 */
@Slf4j
@Service
public class ChatMemoryService {
    
    @Autowired
    @Lazy
    private LlmService llmService;
    
    @Autowired
    private ManusProperties manusProperties;
    
    private ChatMemory chatMemory;
    
    /**
     * 获取或初始化 ChatMemory
     * 使用 manus 配置的最大消息数（默认 1000 条）
     * @return ChatMemory 实例
     */
    public ChatMemory getChatMemory() {
        if (chatMemory == null) {
            chatMemory = llmService.getConversationMemory(manusProperties.getMaxMemory());
            log.info("[ChatMemoryService] 初始化会话记忆，最大消息数: {}", manusProperties.getMaxMemory());
        }
        return chatMemory;
    }
    
    /**
     * 根据 userId 生成 conversationId
     * 同一个用户使用同一个 conversationId，保持会话连续性
     * @param userId 用户ID
     * @return conversationId
     */
    public String getConversationId(String userId) {
        return "chat-" + userId;
    }
    
    /**
     * 保存用户消息到记忆
     * @param userId 用户ID
     * @param message 用户消息内容
     */
    public void saveUserMessage(String userId, String message) {
        try {
            String conversationId = getConversationId(userId);
            UserMessage userMessage = new UserMessage(message);
            getChatMemory().add(conversationId, userMessage);
            log.debug("[ChatMemoryService] 保存用户消息到记忆, userId={}, conversationId={}", userId, conversationId);
        } catch (Exception e) {
            log.error("[ChatMemoryService] 保存用户消息失败", e);
        }
    }
    
    /**
     * 保存助手回复到记忆
     * @param userId 用户ID
     * @param response 助手回复内容
     */
    public void saveAssistantMessage(String userId, String response) {
        try {
            String conversationId = getConversationId(userId);
            AssistantMessage assistantMessage = new AssistantMessage(response);
            getChatMemory().add(conversationId, assistantMessage);
            log.debug("[ChatMemoryService] 保存助手回复到记忆, userId={}, conversationId={}", userId, conversationId);
        } catch (Exception e) {
            log.error("[ChatMemoryService] 保存助手回复失败", e);
        }
    }
    
    /**
     * 清空指定用户的对话记忆
     * @param userId 用户ID
     */
    public void clearUserMemory(String userId) {
        try {
            String conversationId = getConversationId(userId);
            getChatMemory().clear(conversationId);
            log.info("[ChatMemoryService] 已清空用户对话记忆, userId={}, conversationId={}", userId, conversationId);
        } catch (Exception e) {
            log.error("[ChatMemoryService] 清空用户记忆失败", e);
        }
    }
}

