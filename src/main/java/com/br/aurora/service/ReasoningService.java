package com.br.aurora.service;

import com.alibaba.cloud.ai.manus.llm.LlmService;
import com.alibaba.cloud.ai.manus.prompt.service.PromptService;
import com.alibaba.cloud.ai.manus.tool.ToolCallBiFunctionDef;
import com.alibaba.cloud.ai.manus.workspace.conversation.advisor.CustomMessageChatMemoryAdvisor;
import com.br.aurora.context.UserContext;
import com.br.aurora.context.UserContextHolder;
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
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import java.util.*;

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
        try {
            log.info("[ReasoningService] 开始推理，问题: {}", userQuery);
            
            // 获取用户上下文
            UserContext userContext = UserContextHolder.getContext();
            if (userContext == null) {
                userContext = userInfoService.getUserInfo(userId);
            }
            
            // 创建推理工具
            List<ToolCallback> tools = createReasoningTools(userId);
            
            // 构建推理提示词
            Map<String, Object> variables = new HashMap<>();
            variables.put("userQuery", userQuery);
            variables.put("userId", userId);
            variables.put("userName", userContext != null ? userContext.getUserName() : "未知用户");
            
            // 渲染系统提示词
            String systemPrompt = promptService.renderPrompt("reasoning-agent", variables);
            
            // 获取会话ID（用于记忆）
            String conversationId = chatMemoryService.getConversationId(userId);
            
            // 配置模型参数
            OpenAiChatOptions chatOptions = OpenAiChatOptions.builder()
                    .temperature(0.7)  // 提高temperature让AI更愿意调用工具
                    .build();
            
            // 获取 ChatClient
            ChatClient chatClient = llmService.getDiaChatClient();
            
            // 使用 Spring AI 的自动工具调用机制 + 会话记忆
            log.info("[ReasoningService] 调用 AI 进行推理（支持自动工具调用和会话记忆）");
 
            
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
            
            log.info("[ReasoningService] AI 推理完成，开始检查回答内容");
            
            if (finalAnswer == null || finalAnswer.trim().isEmpty()) {
                finalAnswer = "抱歉，我无法处理您的问题。请换个方式描述或联系相关部门。";
            }
            
            log.info("[ReasoningService] 推理完成，答案长度: {}", finalAnswer.length());
            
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
     */
    private List<ToolCallback> createReasoningTools(String userId) {
        List<ToolCallback> tools = new ArrayList<>();
        
        try {
            // 1. 用户信息查询工具（复现逻辑，不通过SSE）
            GetUserInfoTool getUserInfoTool = new GetUserInfoTool(userInfoService, objectMapper, userId);
            ToolCallback getUserInfoCallback = createFunctionCallback(getUserInfoTool);
            tools.add(getUserInfoCallback);
            
            // 2. 知识库查询工具（复现逻辑，不通过SSE）
            QueryKnowledgeBaseTool queryKnowledgeTool = new QueryKnowledgeBaseTool(cybertronService, userId);
            ToolCallback queryKnowledgeCallback = createFunctionCallback(queryKnowledgeTool);
            tools.add(queryKnowledgeCallback);
            
            // 3. 操作执行工具（直接调用ActionIntentHandler，本来就是异步的）
            MatchTemplateTool matchTemplateTool = new MatchTemplateTool(actionIntentHandler, userId);
            ToolCallback matchTemplateCallback = createFunctionCallback(matchTemplateTool);
            tools.add(matchTemplateCallback);
            
            log.info("[ReasoningService] 创建了 {} 个推理工具（GetUserInfo和QueryKnowledge复现逻辑不通过SSE，MatchTemplate直接调用Handler）", tools.size());
            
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

