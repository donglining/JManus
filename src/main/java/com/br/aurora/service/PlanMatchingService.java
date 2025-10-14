package com.br.aurora.service;

import com.alibaba.cloud.ai.manus.llm.LlmService;
import com.alibaba.cloud.ai.manus.llm.StreamingResponseHandler;
import com.alibaba.cloud.ai.manus.planning.model.po.PlanTemplate;
import com.alibaba.cloud.ai.manus.planning.service.PlanTemplateService;
import com.alibaba.cloud.ai.manus.prompt.model.enums.PromptEnum;
import com.alibaba.cloud.ai.manus.prompt.service.PromptService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 计划智能匹配服务
 * 负责使用AI分析用户查询并匹配最合适的计划模板
 */
@Slf4j
@Service
public class PlanMatchingService {

    @Autowired
    @Lazy
    private LlmService llmService;

    @Autowired
    private StreamingResponseHandler streamingResponseHandler;

    @Autowired
    private PlanTemplateService planTemplateService;
    
    @Autowired
    private PromptService promptService;

    /**
     * 智能计划匹配：使用大模型分析用户请求，判断是否匹配现有的计划模板
     * 采用与BaseAgent一致的标准调用方式
     * @param userQuery 用户查询
     * @return 匹配的模板ID，如果没有匹配则返回null；如果是简单问题返回"SIMPLE_QUESTION"
     */
    public String intelligentPlanMatching(String userQuery) {
        try {
            // 获取所有可用的计划模板
            List<PlanTemplate> availableTemplates = planTemplateService.getAllPlanTemplates();
            
            if (availableTemplates == null || availableTemplates.isEmpty()) {
                log.warn("❌ 没有可用的计划模板，跳过智能匹配");
                return null;
            }
            
            log.info("🔍 开始智能计划匹配，用户查询: \"{}\"，可用模板数: {}", userQuery, availableTemplates.size());
            
            // 🔍 第一步：先判断是否为简单问题（问候、闲聊等）
            boolean isSimpleQuestion = checkIfSimpleQuestion(userQuery);
            if (isSimpleQuestion) {
                log.info("💬 识别为简单问题/问候，返回特殊标记");
                return "SIMPLE_QUESTION";
            }
            
            // 构建模板信息供大模型分析
            StringBuilder templatesInfo = new StringBuilder();
            for (PlanTemplate template : availableTemplates) {
                templatesInfo.append("- 模板ID: ").append(template.getPlanTemplateId())
                    .append("\n  标题: ").append(template.getTitle())
                    .append("\n  描述: ").append(template.getUserRequest())
                    .append("\n  创建时间: ").append(template.getCreateTime())
                    .append("\n\n");
            }
            
            // 获取ChatClient
            ChatClient chatClient = llmService.getDiaChatClient();
            
            // 使用 PromptService 创建提示词消息
            Map<String, Object> variables = new HashMap<>();
            variables.put("userQuery", userQuery);
            variables.put("templatesInfo", templatesInfo.toString());
            
            Message systemMessage = promptService.createSystemMessage(
                PromptEnum.PLANNING_TEMPLATE_MATCHING.getPromptName(), 
                variables
            );
            
            List<Message> messages = Arrays.asList(systemMessage);
            
            // 设置与BaseAgent一致的ChatOptions
            OpenAiChatOptions chatOptions = OpenAiChatOptions.builder()
                    .temperature(0.3)
                    .internalToolExecutionEnabled(false)
                    .build();
            
            Prompt prompt = new Prompt(messages, chatOptions);
            
            // 🔍 调试：开始AI调用
            log.info("🚀 开始调用AI进行智能匹配...");
            
            // 🔧 使用与DynamicAgent完全一致的流式响应处理方式
            Flux<ChatResponse> responseFlux = chatClient.prompt(prompt)
                    .stream()    // ← 确保走WebClient代理
                    .chatResponse();
            
            StreamingResponseHandler.StreamingResult streamResult = 
                streamingResponseHandler.processStreamingResponse(
                    responseFlux, 
                    "智能模板匹配分析", 
                    "intelligent-matching");

            // 🔍 使用与DynamicAgent一致的方式获取响应内容
            String aiResponse = streamResult.getEffectiveText();
            log.info("🔍 AI智能匹配响应内容 (StreamingHandler): \"{}\"", aiResponse);
            log.info("🔍 响应内容长度: {}", aiResponse != null ? aiResponse.length() : "null");
            
            if (aiResponse == null || aiResponse.trim().isEmpty()) {
                log.error("❌ AI响应内容为空");
                return null;
            }

            // 解析AI响应，提取模板ID
            String matchedTemplateId = parseMatchingResponse(aiResponse, availableTemplates);

            if (matchedTemplateId != null) {
                log.info("✅ AI智能匹配成功: 用户查询 \"{}\" 匹配到模板 \"{}\"", userQuery, matchedTemplateId);
            } else {
                log.info("❌ AI智能匹配: 用户查询 \"{}\" 未找到合适的现有模板", userQuery);
            }

            return matchedTemplateId;

        } catch (Exception e) {
            log.error("智能计划匹配过程中出现错误，回退到默认模板", e);
            return null;
        }
    }
    
    /**
     * 解析AI匹配响应，提取模板ID
     */
    private String parseMatchingResponse(String aiResponse, List<PlanTemplate> availableTemplates) {
        if (aiResponse == null || aiResponse.trim().isEmpty()) {
            log.warn("🤖 AI返回空响应，可能是模型配置或代理问题");
            return null;
        }
        
        log.info("🔍 解析AI响应: \"{}\"", aiResponse.trim());
        
        // 查找MATCH模式
        if (aiResponse.toUpperCase().contains("MATCH:")) {
            String[] parts = aiResponse.split("(?i)MATCH:");
            if (parts.length > 1) {
                String candidateId = parts[1].trim().split("\\s+")[0]; // 取第一个词作为模板ID
                
                log.info("🎯 AI返回候选模板ID: {}", candidateId);
                
                // 验证模板ID是否真实存在
                for (PlanTemplate template : availableTemplates) {
                    if (template.getPlanTemplateId().equals(candidateId)) {
                        log.info("✅ 验证成功，模板ID存在: {}", candidateId);
                        return candidateId;
                    }
                }
                log.warn("❌ AI返回的模板ID不存在于可用模板中: {}", candidateId);
            }
        }
        
        // 检查是否明确返回NO_MATCH
        if (aiResponse.toUpperCase().contains("NO_MATCH")) {
            log.info("🚫 AI明确表示没有匹配的模板");
        } else {
            log.warn("⚠️ AI响应格式不符合预期，既不是MATCH格式也不是NO_MATCH: \"{}\"", aiResponse);
        }
        
        return null;
    }
    
    /**
     * 判断用户输入是否为简单问题（问候、闲聊、基础问答等）
     * @param userQuery 用户查询
     * @return true表示是简单问题，false表示可能需要复杂处理
     */
    private boolean checkIfSimpleQuestion(String userQuery) {
        try {
            log.info("🤔 判断问题类型...");
            
            // 获取ChatClient
            ChatClient chatClient = llmService.getDiaChatClient();
            
            // 使用 PromptService 创建提示词消息
            Map<String, Object> variables = new HashMap<>();
            variables.put("userQuery", userQuery);
            
            Message systemMessage = promptService.createSystemMessage(
                PromptEnum.PLANNING_QUESTION_CLASSIFICATION.getPromptName(), 
                variables
            );
            
            List<Message> messages = Arrays.asList(systemMessage);
            
            // 设置ChatOptions
            OpenAiChatOptions chatOptions = OpenAiChatOptions.builder()
                    .temperature(0.1)  // 更低的温度，让判断更稳定
                    .internalToolExecutionEnabled(false)
                    .build();
            
            Prompt prompt = new Prompt(messages, chatOptions);
            
            // 使用流式响应处理
            Flux<ChatResponse> responseFlux = chatClient.prompt(prompt)
                    .stream()
                    .chatResponse();
            
            StreamingResponseHandler.StreamingResult streamResult = 
                streamingResponseHandler.processStreamingResponse(
                    responseFlux, 
                    "问题类型判断", 
                    "question-classification");

            String aiResponse = streamResult.getEffectiveText();
            log.info("🎯 问题类型判断结果: \"{}\"", aiResponse);
            
            if (aiResponse == null || aiResponse.trim().isEmpty()) {
                log.warn("⚠️ AI判断返回空结果，默认视为复杂问题");
                return false;
            }
            
            // 判断是否包含SIMPLE
            boolean isSimple = aiResponse.toUpperCase().contains("SIMPLE");
            log.info("📊 最终判定: {}", isSimple ? "简单问题" : "复杂问题");
            
            return isSimple;
            
        } catch (Exception e) {
            log.error("判断问题类型时出错，默认视为复杂问题", e);
            return false;  // 出错时默认视为复杂问题，走匹配流程
        }
    }
}

