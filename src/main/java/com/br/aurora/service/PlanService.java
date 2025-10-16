package com.br.aurora.service;

import com.alibaba.cloud.ai.manus.llm.LlmService;
import com.alibaba.cloud.ai.manus.llm.StreamingResponseHandler;
import com.alibaba.cloud.ai.manus.planning.model.po.PlanTemplate;
import com.alibaba.cloud.ai.manus.planning.service.IPlanParameterMappingService;
import com.alibaba.cloud.ai.manus.planning.service.PlanTemplateService;
import com.alibaba.cloud.ai.manus.prompt.model.enums.PromptEnum;
import com.alibaba.cloud.ai.manus.prompt.service.PromptService;
import com.alibaba.cloud.ai.manus.runtime.entity.vo.ExecutionStep;
import com.alibaba.cloud.ai.manus.runtime.entity.vo.PlanExecutionResult;
import com.alibaba.cloud.ai.manus.runtime.entity.vo.PlanExecutionWrapper;
import com.alibaba.cloud.ai.manus.runtime.entity.vo.PlanInterface;
import com.alibaba.cloud.ai.manus.runtime.service.PlanIdDispatcher;
import com.alibaba.cloud.ai.manus.runtime.service.PlanningCoordinator;
import com.alibaba.cloud.ai.manus.workspace.conversation.entity.vo.Memory;
import com.alibaba.cloud.ai.manus.workspace.conversation.service.MemoryService;
import com.br.common.vo.ResponseMessage;
import com.br.proxy.sse.service.SseService;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import reactor.core.publisher.Flux;

import java.util.*;
import java.util.concurrent.CompletableFuture;

/**
 * 计划服务
 * 负责计划的智能匹配、执行和用户映射管理
 * 整合了计划匹配、计划执行和用户计划映射的功能
 */
@Slf4j
@Service
public class PlanService {
    
    // ===== 依赖注入 =====
    
    @Autowired
    @Lazy
    private LlmService llmService;
    
    @Autowired
    private StreamingResponseHandler streamingResponseHandler;
    
    @Autowired
    private PlanTemplateService planTemplateService;
    
    @Autowired
    private PromptService promptService;
    
    @Autowired
    private MemoryService memoryService;
    
    @Autowired
    private PlanIdDispatcher planIdDispatcher;
    
    @Autowired
    private IPlanParameterMappingService parameterMappingService;
    
    @Autowired
    private PlanningCoordinator planningCoordinator;
    
    @Autowired
    private ObjectMapper objectMapper;
    
    @Autowired
    private SseService sseService;
    
    // 用户计划映射（使用内存存储）
    private final Map<String, String> userPlanMap = new java.util.concurrent.ConcurrentHashMap<>();
    
    // ===== 计划匹配功能 =====
    
    /**
     * 判断用户查询的问题类型（三分类）
     * @param userQuery 用户查询
     * @return "SIMPLE" 表示简单问题（闲聊问候）, "QUERY" 表示复杂查询（询问类）, "ACTION" 表示复杂操作（指令式）
     */
    public String checkQuestionType(String userQuery) {
        try {
            log.info("🤔 判断问题类型（SIMPLE/QUERY/ACTION）...");
            ChatClient chatClient = llmService.getDiaChatClient();
            
            // 使用 PromptService 创建提示词
            Map<String, Object> variables = new HashMap<>();
            variables.put("userQuery", userQuery);
            
            Message systemMessage = promptService.createSystemMessage(
                PromptEnum.PLANNING_QUESTION_CLASSIFICATION.getPromptName(), 
                variables
            );
            
            List<Message> messages = Arrays.asList(systemMessage);
            
            OpenAiChatOptions chatOptions = OpenAiChatOptions.builder()
                    .temperature(0.1)
                    .internalToolExecutionEnabled(false)
                    .build();
            
            Prompt prompt = new Prompt(messages, chatOptions);
            
            Flux<ChatResponse> responseFlux = chatClient.prompt(prompt).stream().chatResponse();
            
            StreamingResponseHandler.StreamingResult streamResult = 
                streamingResponseHandler.processStreamingResponse(
                    responseFlux, 
                    "问题类型判断", 
                    "question-classification");
            
            String responseContent = streamResult.getEffectiveText();
            
            log.info("🎯 问题类型判断结果: \"{}\"", responseContent);
            
            // 解析响应（三分类）
            if (responseContent != null) {
                String trimmed = responseContent.trim().toUpperCase();
                
                if (trimmed.contains("SIMPLE")) {
                    log.info("📊 最终判定: 简单问题（闲聊问候）");
                    return "SIMPLE";
                } else if (trimmed.contains("QUERY")) {
                    log.info("📊 最终判定: 复杂查询（询问类）");
                    return "QUERY";
                } else if (trimmed.contains("ACTION")) {
                    log.info("📊 最终判定: 复杂操作（指令式）");
                    return "ACTION";
                }
            }
            
            // 默认当作复杂查询
            log.warn("⚠️ 无法识别问题类型，默认当作复杂查询处理");
            return "QUERY";
            
        } catch (Exception e) {
            log.error("❌ 判断问题类型时出错，默认当作复杂查询处理", e);
            return "QUERY";
        }
    }
    
    /**
     * 智能匹配计划模板：使用大模型分析用户请求，找到最合适的计划模板
     * @param userQuery 用户查询
     * @return 匹配的模板ID，如果没有匹配则返回null
     */
    public String matchPlanTemplate(String userQuery) {
        try {
            // 1. 获取所有可用的计划模板
            List<PlanTemplate> availableTemplates = planTemplateService.getAllPlanTemplates();
            log.info("🔍 开始智能模板匹配，用户查询: \"{}\"，可用模板数: {}", userQuery, availableTemplates.size());
            
            // 2. 如果没有可用模板，直接返回null
            if (availableTemplates.isEmpty()) {
                log.warn("⚠️ 系统中没有可用的计划模板");
                return null;
            }
            
            // 3. 构建模板信息字符串
            StringBuilder templatesInfo = new StringBuilder();
            Map<String, String> templateIdMap = new HashMap<>();
            
            for (int i = 0; i < availableTemplates.size(); i++) {
                PlanTemplate template = availableTemplates.get(i);
                String simpleId = "T" + (i + 1);
                templateIdMap.put(simpleId, template.getPlanTemplateId());
                
                templatesInfo.append(String.format("%s. 标题: %s\n   描述: %s\n   ID: %s\n\n",
                        simpleId,
                        template.getTitle() != null ? template.getTitle() : "未命名",
                        template.getUserRequest() != null ? template.getUserRequest() : "无描述",
                        simpleId));
            }
            
            // 4. 使用 PromptService 创建提示词
            Map<String, Object> variables = new HashMap<>();
            variables.put("userQuery", userQuery);
            variables.put("templatesInfo", templatesInfo.toString());
            
            Message systemMessage = promptService.createSystemMessage(
                PromptEnum.PLANNING_TEMPLATE_MATCHING.getPromptName(), 
                variables
            );
            
            List<Message> messages = Arrays.asList(systemMessage);
            
            // 5. 调用AI进行智能匹配
            log.info("🚀 开始调用AI进行模板匹配...");
            ChatClient chatClient = llmService.getDiaChatClient();
            
            OpenAiChatOptions chatOptions = OpenAiChatOptions.builder()
                    .temperature(0.3)
                    .internalToolExecutionEnabled(false)
                    .build();
            
            Prompt prompt = new Prompt(messages, chatOptions);
            
            Flux<ChatResponse> responseFlux = chatClient.prompt(prompt).stream().chatResponse();
            
            StreamingResponseHandler.StreamingResult streamResult = 
                streamingResponseHandler.processStreamingResponse(
                    responseFlux, 
                    "智能模板匹配分析", 
                    "template-matching");
            
            String responseContent = streamResult.getEffectiveText();
            
            log.info("🔍 AI模板匹配响应: \"{}\"", responseContent);
            
            // 6. 解析AI的响应
            String matchedTemplateId = parseMatchingResponse(responseContent, templateIdMap);
            
            if (matchedTemplateId != null) {
                log.info("✅ 模板匹配成功: 用户查询 \"{}\" 匹配到模板 \"{}\"", userQuery, matchedTemplateId);
            } else {
                log.warn("❌ 没有找到合适的模板匹配用户查询: \"{}\"", userQuery);
            }
            
            return matchedTemplateId;
            
        } catch (Exception e) {
            log.error("❌ 模板匹配过程中出现异常", e);
            return null;
        }
    }
    
    /**
     * 解析AI的匹配响应，提取模板ID
     */
    private String parseMatchingResponse(String responseContent, Map<String, String> templateIdMap) {
        log.info("🔍 解析AI响应: \"{}\"", responseContent);
        
        if (responseContent == null || responseContent.trim().isEmpty()) {
            log.warn("⚠️ AI响应内容为空");
            return null;
        }
        
        String content = responseContent.trim();
        
        if (content.toUpperCase().contains("NO_MATCH") || content.toUpperCase().contains("NO MATCH")) {
            log.info("🔍 AI明确表示没有匹配");
            return null;
        }
        
        if (content.toUpperCase().startsWith("MATCH:")) {
            String candidateId = content.substring(6).trim();
            log.info("🎯 AI返回候选模板ID: {}", candidateId);
            
            String actualTemplateId = templateIdMap.get(candidateId);
            if (actualTemplateId != null) {
                log.info("✅ 验证成功，模板ID存在: {}", actualTemplateId);
                return actualTemplateId;
            } else {
                log.warn("⚠️ AI返回的模板ID \"{}\" 在映射表中不存在", candidateId);
            }
        }
        
        log.warn("⚠️ 无法从AI响应中解析出有效的模板ID");
        return null;
    }
    
    // ===== 计划执行功能 =====
    
    /**
     * 处理计划模板匹配失败的情况
     * @param userId 用户ID
     * @return 错误响应
     */
    public ResponseEntity<Map<String, Object>> handleNoTemplateMatch(String userId) {
        log.warn("❌ 未找到匹配的计划模板，用户查询超出处理范围");
        
        String apologyMessage = "很抱歉，您的问题超出了我目前的处理范围。我目前只能处理与已配置模板相关的任务。请尝试重新描述您的需求，或联系管理员添加相应的处理模板。";
        sseService.broadcast(userId, ResponseMessage.text(sseService.generateId(), "assistant", apologyMessage));
        
        Map<String, Object> errorResponse = new HashMap<>();
        errorResponse.put("error", apologyMessage);
        return ResponseEntity.badRequest().body(errorResponse);
    }
    
    /**
     * 执行计划模板并返回响应
     * @param planTemplateId 计划模板ID
     * @param message 用户消息
     * @param userId 用户ID
     * @return 响应结果
     */
    public ResponseEntity<Map<String, Object>> executePlan(String planTemplateId, String message, String userId) {
        try {
            log.info("✅ 开始执行计划模板: {}", planTemplateId);
            
            String conversationId = memoryService.generateConversationId();
            
            String query = "Execute plan template: " + planTemplateId;
            Memory memory = new Memory(conversationId, query);
            memoryService.saveMemory(memory);
            
            Map<String, Object> replacementParams = new HashMap<>();
            replacementParams.put("userRequirement", message);
            
            PlanExecutionWrapper wrapper = executePlanTemplate(planTemplateId, null, conversationId,
                    replacementParams, true, null);
            
            // 保存用户和计划的映射关系
            saveUserPlan(wrapper.getRootPlanId(), userId);
            
            // 异步执行
            wrapper.getResult().whenComplete((result, throwable) -> {
                if (throwable != null) {
                    log.error("Async plan execution failed for planId: {}", wrapper.getRootPlanId(), throwable);
                } else {
                    log.info("Async plan execution completed for planId: {}", wrapper.getRootPlanId());
                }
            });
            
            Map<String, Object> response = new HashMap<>();
            response.put("planId", wrapper.getRootPlanId());
            response.put("status", "processing");
            response.put("message", "Task submitted, processing");
            response.put("conversationId", conversationId);
            response.put("toolName", planTemplateId);
            response.put("planTemplateId", planTemplateId);
            
            return ResponseEntity.ok(response);
            
        } catch (Exception e) {
            log.error("❌ 执行计划模板失败: {}", planTemplateId, e);
            Map<String, Object> errorResponse = new HashMap<>();
            errorResponse.put("error", "Failed to start plan execution: " + e.getMessage());
            return ResponseEntity.internalServerError().body(errorResponse);
        }
    }
    
    /**
     * 执行计划模板的核心逻辑
     */
    private PlanExecutionWrapper executePlanTemplate(String planTemplateId, List<String> uploadedFiles,
                                                     String conversationId, Map<String, Object> replacementParams,
                                                     boolean isVueRequest, String uploadKey) {
        if (planTemplateId == null || planTemplateId.trim().isEmpty()) {
            log.error("Plan template ID is null or empty");
            throw new IllegalArgumentException("Plan template ID cannot be null or empty");
        }
        
        String planJson = null;
        try {
            String currentPlanId = planIdDispatcher.generatePlanId();
            String rootPlanId = currentPlanId;
            log.info("🆕 Generated new planId: {}", currentPlanId);
            
            if (!StringUtils.hasText(conversationId)) {
                conversationId = memoryService.generateConversationId();
            }
            
            planJson = planTemplateService.getLatestPlanVersion(planTemplateId);
            if (planJson == null) {
                throw new RuntimeException("Plan template not found: " + planTemplateId);
            }
            
            Map<String, Object> parametersForReplacement = new HashMap<>();
            if (replacementParams != null) {
                parametersForReplacement.putAll(replacementParams);
            }
            parametersForReplacement.put("planId", rootPlanId);
            
            if (!parametersForReplacement.isEmpty()) {
                try {
                    log.info("Replacing parameter placeholders in plan template with input parameters: {}",
                            parametersForReplacement.keySet());
                    planJson = parameterMappingService.replaceParametersInJson(planJson, parametersForReplacement);
                    log.debug("Parameter replacement completed successfully");
                } catch (Exception e) {
                    String errorMsg = "Failed to replace parameters in plan template: " + e.getMessage();
                    log.error(errorMsg, e);
                    CompletableFuture<PlanExecutionResult> failedFuture = new CompletableFuture<>();
                    failedFuture.completeExceptionally(new RuntimeException(errorMsg, e));
                    return new PlanExecutionWrapper(failedFuture, null);
                }
            }
            
            PlanInterface plan = objectMapper.readValue(planJson, PlanInterface.class);
            
            if (uploadedFiles != null && !uploadedFiles.isEmpty()) {
                log.info("Uploaded files will be handled by the execution context for plan template: {}",
                        uploadedFiles.size());
                
                if (plan.getAllSteps() != null) {
                    for (ExecutionStep step : plan.getAllSteps()) {
                        if (step.getStepRequirement() != null) {
                            String fileInfo = String.join(", ", uploadedFiles);
                            String originalRequirement = step.getStepRequirement();
                            step.setStepRequirement(originalRequirement + "\n \n  [Uploaded files: " + fileInfo + "]");
                            log.info("Attached uploaded files to step requirement: {}", step.getStepRequirement());
                        }
                    }
                }
            }
            
            if (uploadKey != null) {
                log.info("Executing plan with upload key: {}", uploadKey);
            }
            
            CompletableFuture<PlanExecutionResult> future = planningCoordinator.executeByPlan(plan, rootPlanId, null,
                    currentPlanId, null, isVueRequest, uploadKey);
            
            return new PlanExecutionWrapper(future, rootPlanId);
            
        } catch (Exception e) {
            log.error("Failed to execute plan template: {}", planTemplateId, e);
            log.error("Failed to execute plan json : {}", planJson);
            CompletableFuture<PlanExecutionResult> failedFuture = new CompletableFuture<>();
            failedFuture.completeExceptionally(new RuntimeException("Plan execution failed: " + e.getMessage(), e));
            return new PlanExecutionWrapper(failedFuture, null);
        }
    }
    
    // ===== 用户计划映射功能 =====
    
    /**
     * 保存用户和计划的映射关系
     * @param planId 计划ID
     * @param userId 用户ID
     */
    public void saveUserPlan(String planId, String userId) {
        if (planId == null || userId == null) {
            log.error("❌ Cannot save user plan with null values: planId={}, userId={}", planId, userId);
            return;
        }
        userPlanMap.put(planId, userId);
        log.info("✅ 保存用户计划映射: planId={}, userId={}", planId, userId);
    }
    
    /**
     * 根据计划ID查询用户ID
     * @param planId 计划ID
     * @return 用户ID，如果不存在则返回null
     */
    public String getUserIdByPlanId(String planId) {
        String userId = userPlanMap.get(planId);
        if (userId == null) {
            log.warn("⚠️ No user found for planId: {}", planId);
        }
        return userId;
    }
    
    /**
     * 删除计划映射
     * @param planId 计划ID
     */
    public void removeUserPlan(String planId) {
        String userId = userPlanMap.remove(planId);
        if (userId != null) {
            log.debug("🗑️ Removed user plan mapping: planId={}, userId={}", planId, userId);
        }
    }
}

