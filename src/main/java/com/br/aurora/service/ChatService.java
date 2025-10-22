package com.br.aurora.service;

import com.alibaba.cloud.ai.manus.llm.LlmService;
import com.alibaba.cloud.ai.manus.workspace.conversation.advisor.CustomMessageChatMemoryAdvisor;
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
 * 负责协调用户对话的整体流程：问题分类、知识库查询、模板执行
 */
@Slf4j
@Service
public class ChatService {
    
    @Autowired
    @Lazy
    private LlmService llmService;
    
    @Autowired
    private SseService sseService;
    
    @Autowired
    private PlanService planService;
    
    @Autowired
    private CybertronService cybertronService;
    
    @Autowired
    private ChatMemoryService chatMemoryService;
    
    @Autowired
    private PromptBuilderService promptBuilderService;
    
    @Autowired
    private ReasoningService reasoningService;

    @Autowired
    private IntentParserService intentParserService;

    @Autowired
    private CompositeQuestionHandler compositeQuestionHandler;

    /**
     * 处理聊天请求的主要流程
     * 新逻辑：直接使用推理 Agent 处理所有问题
     * AI 会自主决定：
     * 1. 需要查询什么信息（用户信息、知识库、模板）
     * 2. 如何组合这些信息
     * 3. 如何给出最终答案
     * 
     * @param userId 用户ID
     * @param sessionId 会话ID（用于记忆隔离）
     * @param message 用户消息
     * @return 响应结果
     */
    public ResponseEntity<Map<String, Object>> processChat(String userId, String sessionId, String message) {
        log.info("[ChatService.processChat] 开始处理聊天请求，用户: {}, 会话: {}", userId, sessionId);
        
        // 保存用户消息到记忆（使用sessionId隔离记忆）
        chatMemoryService.saveUserMessage(sessionId, message);

//        // 意图解析
//        log.info("[ChatService.processChat] 调用 AI 进行意图解析");
//        List<IntentParserService.Intent> intents = intentParserService.parseIntents(message);
//
//        log.info("[ChatService.processChat] AI 识别出 {} 个意图:{}", intents.size(), intents);
//
//        // 使用意图处理器统一处理
//        return compositeQuestionHandler.handleCompositeQuestion(intents, userId, sessionId);
        try {
            // 直接使用推理 Agent 处理
            log.info("[ChatService.processChat] 调用推理 Agent 处理问题");
            String answer = reasoningService.performReasoning(message, userId, sessionId);

            // 保存助手回复到记忆（使用sessionId隔离记忆）
            chatMemoryService.saveAssistantMessage(sessionId, answer);

            // 通过 SSE 广播答案（ReasoningService 内部已经广播了，这里可以跳过）
            // sseService.broadcast(userId, ResponseMessage.text(sseService.generateId(), "assistant", answer));

            // 返回成功响应
            Map<String, Object> response = new HashMap<>();
            response.put("status", "completed");
            response.put("message", "Reasoning completed");
            response.put("answer", answer);
            response.put("mode", "reasoning_agent");
            response.put("sessionId", sessionId);

            log.info("[ChatService.processChat] 推理完成");
            return ResponseEntity.ok(response);

        } catch (Exception e) {
            log.error("[ChatService.processChat] 推理处理失败", e);
            return handleError(userId);
        }
    }
    

    /**
     * 处理复杂查询（QUERY）- 查询知识库
     * @param message 用户消息
     * @param userId 用户ID
     * @return 响应结果
     */
    private ResponseEntity<Map<String, Object>> handleComplexQuery(String message, String userId) {
        try {
            log.info("📚 开始查询赛博坦知识库...");
            String knowledgeAnswer = cybertronService.query(message, userId);
            
            // 判断是否是真正的知识库答案
            if (knowledgeAnswer != null && !knowledgeAnswer.trim().isEmpty() 
                && cybertronService.isValidKnowledgeAnswer(message, knowledgeAnswer)) {
                
                log.info("✅ 知识库检索到有效答案，通过AI重新组织回答");
//                return handleKnowledgeBaseAnswer(message, knowledgeAnswer, userId);
            }
            
            log.warn("⚠️ 知识库未找到有效答案");
            
            // 知识库无答案，返回友好提示
            String fallbackMessage = "很抱歉，我在知识库中没有找到相关信息。您可以：\n" +
                    "1. 尝试换个方式描述您的问题\n" +
                    "2. 联系人力资源部门获取更准确的信息\n" +
                    "3. 如果需要执行具体任务，请明确告诉我需要做什么操作";
            
            sseService.broadcast(userId, ResponseMessage.text(sseService.generateId(), "assistant", fallbackMessage));
            
            Map<String, Object> response = new HashMap<>();
            response.put("status", "no_result");
            response.put("message", fallbackMessage);
            response.put("questionType", "QUERY");
            
            return ResponseEntity.ok(response);
            
        } catch (Exception e) {
            log.error(" 知识库查询失败", e);
            return handleError(userId);
        }
    }
    
    /**
     * 处理复杂操作（ACTION）- 匹配模板执行
     * @param message 用户消息
     * @param userId 用户ID
     * @param sessionId 会话ID
     * @return 响应结果
     */
    private ResponseEntity<Map<String, Object>> handleComplexAction(String message, String userId, String sessionId) {
        try {
            log.info(" 开始智能匹配计划模板...");
            String planTemplateId = planService.matchPlanTemplate(message);
            
            // 找到模板 - 执行模板
            if (planTemplateId != null && !planTemplateId.trim().isEmpty()) {
                log.info(" 匹配到计划模板，执行: {}", planTemplateId);
                return planService.executePlan(planTemplateId, message, userId, sessionId);
            }
            
            // 没有找到模板 - 返回友好提示
            log.warn(" 未找到合适的计划模板");
            
            String fallbackMessage = "很抱歉，我目前还不支持执行这类任务。您可以：\n" +
                    "1. 查看我支持的功能列表\n" +
                    "2. 联系管理员添加相应的任务模板\n" +
                    "3. 如果只是想了解信息，可以换个问法（例如：XX是什么、XX怎么办理）";
            
            sseService.broadcast(userId, ResponseMessage.text(sseService.generateId(), "assistant", fallbackMessage));
            
            Map<String, Object> response = new HashMap<>();
            response.put("status", "no_template");
            response.put("message", fallbackMessage);
            response.put("questionType", "ACTION");
            
            return ResponseEntity.ok(response);
            
        } catch (Exception e) {
            log.error(" 匹配模板失败", e);
            return handleError(userId);
        }
    }
    
    /**
     * 处理简单问题 - 生成个性化 AI 回答
     * @param message 用户消息
     * @param userId 用户ID
     * @param sessionId 会话ID（用于记忆隔离）
     * @return 响应结果
     */
    public ResponseEntity<Map<String, Object>> handleSimpleQuestion(String message, String userId, String sessionId) {
        try {
            log.info("[ChatService.handleSimpleQuestion] 开始生成简单问题的 AI 回答, userId={}, sessionId={}", 
                userId, sessionId);
            
            // 构建个性化提示词
            String systemPrompt = promptBuilderService.buildPersonalizedPrompt();
            String conversationId = chatMemoryService.getConversationId(sessionId);  
            
            // 调用 AI 生成回答（使用sessionId隔离记忆）
            ChatClient chatClient = llmService.getDiaChatClient();
            String answer = chatClient.prompt()
                    .system(systemPrompt)
                    .user(message)
                    .advisors(CustomMessageChatMemoryAdvisor
                        .builder(chatMemoryService.getChatMemory(), message, CustomMessageChatMemoryAdvisor.AdvisorType.BEFORE)
                        .conversationId(conversationId)
                        .build())
                    .call()
                    .content();
            
            log.info("[ChatService.handleSimpleQuestion] AI 回答生成完成，长度: {}", answer != null ? answer.length() : 0);
            
            // 保存助手回复到记忆（使用sessionId）
            chatMemoryService.saveAssistantMessage(sessionId, answer); 
            
            // 通过SSE广播AI的回答
            sseService.broadcast(userId, ResponseMessage.text(sseService.generateId(), "assistant", answer));
            
            // 返回成功响应
            Map<String, Object> response = new HashMap<>();
            response.put("status", "completed");
            response.put("message", "Simple question answered by AI assistant");
            response.put("answer", answer);
            response.put("isSimpleQuestion", true);
            response.put("sessionId", sessionId);
            
            return ResponseEntity.ok(response);
            
        } catch (Exception e) {
            log.error("[ChatService.handleSimpleQuestion] 处理简单问题时出错", e);
            return handleError(userId);
        }
    }
    
    /**
     * 处理知识库答案 - 基于知识库内容生成个性化 AI 回答
     * @param userQuestion 用户原始问题
     * @param knowledgeAnswer 知识库返回的答案
     * @param userId 用户ID
     * @param sessionId 会话ID（用于记忆隔离）
     * @return 响应结果
     */
    public ResponseEntity<Map<String, Object>> handleKnowledgeBaseAnswer(
            String userQuestion, String knowledgeAnswer, String userId, String sessionId) {
        try {
            log.info("[ChatService.handleKnowledgeBaseAnswer] 开始基于知识库内容生成个性化 AI 回答, userId={}, sessionId={}", 
                userId, sessionId);
            
            // 构建知识库回答的系统提示词
            String systemPrompt = promptBuilderService.buildKnowledgeBasePrompt(knowledgeAnswer);
            String conversationId = chatMemoryService.getConversationId(sessionId);  // ✅ 使用sessionId
            
            // 调用 AI 生成回答（使用sessionId隔离记忆）
            ChatClient chatClient = llmService.getDiaChatClient();
            String answer = chatClient.prompt()
                    .system(systemPrompt)
                    .user(userQuestion)
                    .advisors(CustomMessageChatMemoryAdvisor
                        .builder(chatMemoryService.getChatMemory(), userQuestion, CustomMessageChatMemoryAdvisor.AdvisorType.BEFORE)
                        .conversationId(conversationId)  // ✅ 直接设置conversationId，基于sessionId
                        .build())
                    .call()
                    .content();
            
            log.info("[ChatService.handleKnowledgeBaseAnswer] AI 回答生成完成，长度: {}", answer != null ? answer.length() : 0);
            
            // 保存助手回复到记忆（使用sessionId）
            chatMemoryService.saveAssistantMessage(sessionId, answer);  // ✅ 使用sessionId
            
            // 通过SSE广播AI的回答
            sseService.broadcast(userId, ResponseMessage.text(sseService.generateId(), "assistant", answer));
            
            // 返回成功响应
            Map<String, Object> response = new HashMap<>();
            response.put("status", "completed");
            response.put("message", "Answer generated based on knowledge base");
            response.put("answer", answer);
            response.put("source", "cybertron_knowledge_base");
            response.put("isKnowledgeBase", true);
            response.put("sessionId", sessionId);
            
            return ResponseEntity.ok(response);
            
        } catch (Exception e) {
            log.error("[ChatService.handleKnowledgeBaseAnswer] 处理知识库答案时出错", e);
            return handleError(userId);
        }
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

