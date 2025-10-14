package com.br.aurora.service;

import com.alibaba.cloud.ai.manus.llm.LlmService;
import com.alibaba.cloud.ai.manus.llm.StreamingResponseHandler;
import com.alibaba.cloud.ai.manus.planning.model.po.PlanTemplate;
import com.alibaba.cloud.ai.manus.planning.service.PlanTemplateService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;

import java.util.Arrays;
import java.util.List;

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

    /**
     * 智能计划匹配：使用大模型分析用户请求，判断是否匹配现有的计划模板
     * 采用与BaseAgent一致的标准调用方式
     * @param userQuery 用户查询
     * @return 匹配的模板ID，如果没有匹配则返回null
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
            
            // 构建模板信息供大模型分析
            StringBuilder templatesInfo = new StringBuilder();
            for (PlanTemplate template : availableTemplates) {
                templatesInfo.append("- 模板ID: ").append(template.getPlanTemplateId())
                    .append("\n  标题: ").append(template.getTitle())
                    .append("\n  描述: ").append(template.getUserRequest())
                    .append("\n  创建时间: ").append(template.getCreateTime())
                    .append("\n\n");
            }
            
            // 构建智能匹配提示词
            String matchingPrompt = buildIntelligentMatchingPrompt(userQuery, templatesInfo.toString());
            
            // 获取ChatClient
            ChatClient chatClient = llmService.getDiaChatClient();
            
            // 创建系统消息和用户消息
            Message systemMessage = new SystemMessage("""
                你是一个智能计划模板匹配专家。请严格按照以下格式返回结果：
                - 如果找到匹配：MATCH: <模板ID>
                - 如果没有匹配：NO_MATCH
                不要包含任何其他文字或解释。
                """);
            Message userMessage = new UserMessage(matchingPrompt);
            List<Message> messages = Arrays.asList(systemMessage, userMessage);
            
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
     * 构建智能匹配的提示词
     */
    private String buildIntelligentMatchingPrompt(String userQuery, String templatesInfo) {
        return String.format("""
            请分析用户查询并匹配最合适的计划模板。
            
            用户查询: "%s"
            
            可用的计划模板列表:
            %s
            
            分析要求:
            1. 仔细分析用户查询的意图和需求
            2. 对比现有模板的标题、描述，判断功能和目标的匹配度
            3. 考虑模板的适用场景和用户需求的契合程度

            进行语义匹配并根据语义相似度计算相似百分比
            如果找到匹配度较高的模板（匹配度 >= 80%%），请返回：
            MATCH: <模板ID>
            
            如果没有找到合适的模板，请返回：
            NO_MATCH
            
            请只返回上述格式的结果，不需要额外解释。
            """, userQuery, templatesInfo);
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
}

