package com.br.aurora.service;

import com.alibaba.cloud.ai.manus.llm.LlmService;
import com.alibaba.cloud.ai.manus.prompt.model.enums.PromptEnum;
import com.alibaba.cloud.ai.manus.prompt.service.PromptService;
import com.br.aurora.context.UserContext;
import com.br.aurora.context.UserContextHolder;
import com.br.common.vo.ResponseMessage;
import com.br.proxy.sse.service.SseService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.Map;

/**
 * 聊天服务
 * 负责处理简单问题的 AI 对话和个性化提示词构建
 */
@Slf4j
@Service
public class ChatService {
    
    @Autowired
    @Lazy
    private LlmService llmService;
    
    @Autowired
    private PromptService promptService;
    
    @Autowired
    private SseService sseService;
    
    /**
     * 处理简单问题 - 生成个性化 AI 回答
     * @param message 用户消息
     * @param userId 用户ID
     * @return 响应结果
     */
    public ResponseEntity<Map<String, Object>> handleSimpleQuestion(String message, String userId) {
        try {
            log.info("🤖 开始生成简单问题的 AI 回答...");
            
            // 构建个性化提示词
            String systemPrompt = buildPersonalizedPrompt();
            
            // 调用 AI 生成回答
            ChatClient chatClient = llmService.getDiaChatClient();
            String answer = chatClient.prompt()
                    .system(systemPrompt)
                    .user(message)
                    .call()
                    .content();
            
            log.info("✅ AI 回答生成完成，长度: {}", answer != null ? answer.length() : 0);
            
            // 通过SSE广播AI的回答
            sseService.broadcast(userId, ResponseMessage.text(sseService.generateId(), "assistant", answer));
            
            // 返回成功响应
            Map<String, Object> response = new HashMap<>();
            response.put("status", "completed");
            response.put("message", "Simple question answered by AI assistant");
            response.put("answer", answer);
            response.put("isSimpleQuestion", true);
            
            return ResponseEntity.ok(response);
            
        } catch (Exception e) {
            log.error("❌ 处理简单问题时出错", e);
            return handleError(userId);
        }
    }
    
    /**
     * 构建包含用户上下文的个性化提示词
     * @return 个性化提示词内容
     */
    private String buildPersonalizedPrompt() {
        // 从 ThreadLocal 获取当前用户上下文
        UserContext userContext = UserContextHolder.getContext();
        
        if (userContext == null) {
            userContext = UserContext.getDefault("unknown");
            log.warn("⚠️ 未找到用户上下文，使用默认值");
        }
        
        // 构建变量 Map，用于替换提示词中的占位符
        Map<String, Object> variables = new HashMap<>();
        variables.put("userId", userContext.getUserId());
        variables.put("userName", userContext.getUserName());
        variables.put("userRole", userContext.getUserRole());
        variables.put("userDepartment", userContext.getUserDepartment());
        
        log.debug("📝 构建个性化提示词，用户: {}, 角色: {}, 部门: {}", 
                userContext.getUserName(), 
                userContext.getUserRole(), 
                userContext.getUserDepartment());
        
        // 使用 PromptService 渲染提示词（自动替换占位符）
        return promptService.renderPrompt(
            PromptEnum.PLANNING_JMANUS_SIMPLE_CHAT.getPromptName(), 
            variables
        );
    }

    
    /**
     * 处理错误情况
     * @param userId 用户ID
     * @return 错误响应
     */
    private ResponseEntity<Map<String, Object>> handleError(String userId) {
        String fallbackAnswer = "您好！我是 AI 助手，很高兴为您服务。请问有什么可以帮助您的？";
        sseService.broadcast(userId, ResponseMessage.text(sseService.generateId(), "assistant", fallbackAnswer));
        
        Map<String, Object> response = new HashMap<>();
        response.put("status", "completed");
        response.put("message", "Fallback answer provided");
        response.put("answer", fallbackAnswer);
        response.put("isSimpleQuestion", true);
        
        return ResponseEntity.ok(response);
    }
}

