package com.br.aurora.service;

import com.alibaba.cloud.ai.manus.llm.LlmService;
import com.alibaba.cloud.ai.manus.llm.StreamingResponseHandler;
import com.alibaba.cloud.ai.manus.prompt.model.enums.PromptEnum;
import com.alibaba.cloud.ai.manus.prompt.service.PromptService;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 意图解析服务
 * 负责识别用户输入中的多个意图，支持复合问题的处理
 */
@Slf4j
@Service
public class IntentParserService {
    
    @Autowired
    @Lazy
    private LlmService llmService;
    
    @Autowired
    private StreamingResponseHandler streamingResponseHandler;
    
    @Autowired
    private PromptService promptService;
    
    @Autowired
    private IntentCacheService intentCacheService;
    
    /**
     * 意图类型枚举
     */
    public enum IntentType {
        SIMPLE,  // 简单问题（闲聊、问候）
        QUERY,   // 查询类（询问信息）
        ACTION   // 操作类（执行任务）
    }
    
    /**
     * 意图实体
     */
    @Data
    @AllArgsConstructor
    public static class Intent {
        private IntentType type;
        private String content;
        private int order;  // 执行顺序
    }
    
    /**
     * 解析用户输入，识别多个意图（带缓存优化）
     * 
     * @param userQuery 用户输入
     * @return 意图列表
     */
    public List<Intent> parseIntents(String userQuery) {
        // 先检查缓存
        List<Intent> cachedIntents = intentCacheService.getIntents(userQuery);
        if (cachedIntents != null) {
            log.info("🎯 [IntentParserService] 使用缓存的意图解析结果，跳过 AI 调用");
            return cachedIntents;
        }
        
        try {
            log.info("🤖 [IntentParserService.parseIntents] 开始 AI 意图解析: {}", userQuery);
            
            Map<String, Object> variables = new HashMap<>();
            variables.put("userQuery", userQuery);
            
            Message systemMessage = promptService.createSystemMessage(
                PromptEnum.PLANNING_INTENT_PARSING.getPromptName(), 
                variables
            );
            
            List<Message> messages = Arrays.asList(systemMessage);
            
            // 配置模型参数
            OpenAiChatOptions chatOptions = OpenAiChatOptions.builder()
                    .temperature(0.1)
                    .internalToolExecutionEnabled(false)
                    .build();
            
            Prompt prompt = new Prompt(messages, chatOptions);
            
            // 获取 ChatClient
            var chatClient = llmService.getDiaChatClient();
            
            // 使用流式响应处理
            Flux<ChatResponse> responseFlux = chatClient.prompt(prompt).stream().chatResponse();
            
            StreamingResponseHandler.StreamingResult streamResult = 
                streamingResponseHandler.processStreamingResponse(
                    responseFlux, 
                    "意图解析", 
                    "intent-parsing");
            
            String responseContent = streamResult.getEffectiveText();
            
            log.info("[IntentParserService.parseIntents] AI 解析结果:\n{}", responseContent);
            
            // 解析 AI 响应
            List<Intent> intents = parseAIResponse(responseContent, userQuery);
            
            // 缓存解析结果
            intentCacheService.putIntents(userQuery, intents);
            
            log.info("✅ [IntentParserService.parseIntents] 成功解析出 {} 个意图（已缓存）", intents.size());
            for (Intent intent : intents) {
                log.info("[IntentParserService.parseIntents]   {}. [{}] {}", 
                    intent.getOrder(), intent.getType(), intent.getContent());
            }
            
            return intents;
            
        } catch (Exception e) {
            log.error("[IntentParserService.parseIntents] 解析意图失败，返回单一意图", e);
            // 失败时返回单一 QUERY 意图（兜底）
            return List.of(new Intent(IntentType.QUERY, userQuery, 1));
        }
    }
    
    /**
     * 解析 AI 的响应，提取意图列表
     */
    private List<Intent> parseAIResponse(String response, String originalQuery) {
        List<Intent> intents = new ArrayList<>();
        
        if (response == null || response.trim().isEmpty()) {
            log.warn("[IntentParserService.parseAIResponse] AI 响应为空，返回原始查询");
            return List.of(new Intent(IntentType.QUERY, originalQuery, 1));
        }
        
        // 匹配格式：1. [SIMPLE] xxx 或 1. [QUERY] xxx 或 1. [ACTION] xxx
        // 支持中英文括号
        Pattern pattern = Pattern.compile("(\\d+)[.．]\\s*[\\[【](SIMPLE|QUERY|ACTION)[\\]】]\\s*(.+)");
        String[] lines = response.split("\n");
        
        for (String line : lines) {
            line = line.trim();
            if (line.isEmpty()) {
                continue;
            }
            
            Matcher matcher = pattern.matcher(line);
            if (matcher.find()) {
                try {
                    int order = Integer.parseInt(matcher.group(1));
                    IntentType type = IntentType.valueOf(matcher.group(2));
                    String content = matcher.group(3).trim();
                    
                    intents.add(new Intent(type, content, order));
                    log.debug("[IntentParserService.parseAIResponse] 解析意图: order={}, type={}, content={}", 
                        order, type, content);
                } catch (Exception e) {
                    log.warn("[IntentParserService.parseAIResponse] 解析行失败: {}", line, e);
                }
            } else {
                log.debug("[IntentParserService.parseAIResponse] 跳过无法匹配的行: {}", line);
            }
        }
        
        // 如果解析失败，返回原始查询作为单一意图
        if (intents.isEmpty()) {
            log.warn("[IntentParserService.parseAIResponse] 无法解析任何意图，返回原始查询");
            intents.add(new Intent(IntentType.QUERY, originalQuery, 1));
        }
        
        // 按 order 排序
        intents.sort((a, b) -> Integer.compare(a.getOrder(), b.getOrder()));
        
        return intents;
    }
}

