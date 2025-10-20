package com.br.aurora.service;

import com.alibaba.cloud.ai.manus.llm.LlmService;
import com.alibaba.cloud.ai.manus.prompt.service.PromptService;
import com.alibaba.cloud.ai.manus.tool.ToolCallBiFunctionDef;
import com.alibaba.cloud.ai.manus.workspace.conversation.advisor.CustomMessageChatMemoryAdvisor;
import com.br.aurora.context.UserContext;
import com.br.aurora.context.UserContextHolder;
import com.br.aurora.service.tool.BatchQueryKnowledgeTool;
import com.br.aurora.service.tool.GetUserInfoTool;
import com.br.aurora.service.tool.MatchTemplateTool;
import com.br.aurora.service.tool.QueryKnowledgeBaseTool;
import com.br.common.vo.ResponseMessage;
import com.br.proxy.sse.service.SseService;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.function.FunctionToolCallback;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.concurrent.Executor;

import static org.springframework.ai.chat.memory.ChatMemory.CONVERSATION_ID;

/**
 * 推理服务
 * 实现通用的推理能力，让AI自主决定如何回答用户问题
 * 采用 ReAct (Reasoning + Acting) 模式
 */
@Slf4j
@Service
public class ReasoningService {
    
    @Autowired
    @Lazy
    private LlmService llmService;
    
    @Autowired
    private PromptService promptService;
    
    @Autowired
    private UserInfoService userInfoService;
    
    @Autowired
    private CybertronService cybertronService;
    
    @Autowired
    private com.br.aurora.service.intent.ActionIntentHandler actionIntentHandler;
    
    @Autowired
    private ObjectMapper objectMapper;
    
    @Autowired
    private ChatMemoryService chatMemoryService;
    
    @Autowired
    private SseService sseService;
    
    @Autowired
    @Qualifier("aiCallExecutor")
    private Executor aiCallExecutor; // 专用AI调用线程池
    
    /**
     * 执行推理
     * AI会自主决定：
     * 1. 需要调用哪些工具
     * 2. 如何组合工具结果
     * 3. 如何给出最终答案
     * 
     * @param userQuery 用户问题
     * @param userId 用户ID
     * @return 推理结果
     */
    public String performReasoning(String userQuery, String userId) {
        long startTime = System.currentTimeMillis();
        try {
            log.info("🚀 [ReasoningService] 开始推理，问题: {}", userQuery);
            
            // 获取用户上下文
            long ctxStart = System.currentTimeMillis();
            UserContext userContext = UserContextHolder.getContext();
            if (userContext == null) {
                userContext = userInfoService.getUserInfo(userId);
            }
            log.info("⏱️ [性能] 用户上下文获取: {}ms", System.currentTimeMillis() - ctxStart);
            
            // 创建推理工具
            long toolStart = System.currentTimeMillis();
            List<ToolCallback> tools = createReasoningTools(userId);
            log.info("⏱️ [性能] 工具创建: {}ms", System.currentTimeMillis() - toolStart);
            
            // 构建推理提示词
            long promptStart = System.currentTimeMillis();
            Map<String, Object> variables = new HashMap<>();
            variables.put("userQuery", userQuery);
            variables.put("userId", userId);
            variables.put("userName", userContext != null ? userContext.getUserName() : "未知用户");
            
            // 渲染系统提示词
            String systemPrompt = promptService.renderPrompt("reasoning-agent", variables);
            log.info("⏱️ [性能] Prompt渲染: {}ms", System.currentTimeMillis() - promptStart);
            
            // 获取会话ID（用于记忆）
            String conversationId = chatMemoryService.getConversationId(userId);
            
            // 🚀 性能优化：配置模型参数，强制启用工具调用
            OpenAiChatOptions chatOptions = OpenAiChatOptions.builder()
                    .temperature(0.1)  // 极低temperature，快速决策，减少"思考"时间
                    .maxTokens(800)    // 进一步限制token，加快生成速度
                    .topP(0.9)         // 限制采样范围，提高响应速度
                    .build();
            
            // 获取 ChatClient
            ChatClient chatClient = llmService.getDiaChatClient();
            
            // 使用 Spring AI 的自动工具调用机制 + 会话记忆
            long aiStart = System.currentTimeMillis();
            log.info("🤖 [ReasoningService] 开始调用 AI（工具自动调用 + 会话记忆）");
 
            
            String finalAnswer = chatClient.prompt()
                    .system(systemPrompt)
                    .user(userQuery)
                    .options(chatOptions)
                    .toolCallbacks(tools)
                    .advisors(advisor -> advisor.param(CONVERSATION_ID, conversationId))
                    .advisors(CustomMessageChatMemoryAdvisor
                        .builder(chatMemoryService.getChatMemory(), userQuery, CustomMessageChatMemoryAdvisor.AdvisorType.BEFORE)
                        .conversationId(conversationId)
                        .build())
                    .call()
                    .content();
            
            long aiElapsed = System.currentTimeMillis() - aiStart;
            log.info("✅ [性能] AI推理+工具调用完成: {}ms", aiElapsed);
            
            log.info("[ReasoningService] AI 推理完成，开始检查回答内容");
            
            if (finalAnswer == null || finalAnswer.trim().isEmpty()) {
                finalAnswer = "抱歉，我无法处理您的问题。请换个方式描述或联系相关部门。";
            }
            
            long totalElapsed = System.currentTimeMillis() - startTime;
            log.info("🏁 [性能] 推理总耗时: {}ms，答案长度: {}", totalElapsed, finalAnswer.length());
            
            // 通过 SSE 广播答案
            sseService.broadcast(userId, 
                ResponseMessage.text(sseService.generateId(), "assistant", finalAnswer));
            
            return finalAnswer;
            
        } catch (Exception e) {
            log.error("[ReasoningService] 推理过程失败", e);
            return "抱歉，处理您的问题时出现错误：" + e.getMessage();
        }
    }
    
    /**
     * 创建推理工具集
     * 🚀 性能优化：添加批量查询工具，支持并行处理多个问题
     */
    private List<ToolCallback> createReasoningTools(String userId) {
        List<ToolCallback> tools = new ArrayList<>();
        
        try {
            // 1. 用户信息查询工具（快速，不需要优化）
            GetUserInfoTool getUserInfoTool = new GetUserInfoTool(userInfoService, objectMapper, userId);
            ToolCallback getUserInfoCallback = createFunctionCallback(getUserInfoTool);
            tools.add(getUserInfoCallback);
            
            // 2. 单个知识库查询工具（保留，用于单问题场景）
            QueryKnowledgeBaseTool queryKnowledgeTool = new QueryKnowledgeBaseTool(cybertronService, userId);
            ToolCallback queryKnowledgeCallback = createFunctionCallback(queryKnowledgeTool);
            tools.add(queryKnowledgeCallback);
            
            // 🚀 3. 批量知识库查询工具（新增，用于多问题并行查询）
            BatchQueryKnowledgeTool batchQueryTool = new BatchQueryKnowledgeTool(cybertronService, userId, aiCallExecutor);
            ToolCallback batchQueryCallback = createFunctionCallback(batchQueryTool);
            tools.add(batchQueryCallback);
            
            // 4. 操作执行工具（已经是异步的）
            MatchTemplateTool matchTemplateTool = new MatchTemplateTool(actionIntentHandler, userId);
            ToolCallback matchTemplateCallback = createFunctionCallback(matchTemplateTool);
            tools.add(matchTemplateCallback);
            
            log.info("✅ [ReasoningService] 创建了 {} 个推理工具（含批量查询工具，支持并行处理）", tools.size());
            
        } catch (Exception e) {
            log.error("[ReasoningService] 创建推理工具失败", e);
        }
        
        return tools;
    }
    
    /**
     * 为工具创建 FunctionCallback
     */
    private <I> ToolCallback createFunctionCallback(ToolCallBiFunctionDef<I> tool) {
        return FunctionToolCallback.builder(tool.getName(), tool)
                .description(tool.getDescription())
                .inputSchema(tool.getParameters())
                .inputType(tool.getInputType())
                .build();
    }
}

