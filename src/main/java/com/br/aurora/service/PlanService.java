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
import com.br.aurora.context.UserContext;
import com.br.aurora.context.UserContextHolder;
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
    
    // 计划到会话ID的映射（用于支持多会话隔离）
    private final Map<String, String> planSessionMap = new java.util.concurrent.ConcurrentHashMap<>();
    
    // ===== 计划匹配功能 =====
    
    /**
     * 判断用户查询的问题类型（三分类）
     * @param userQuery 用户查询
     * @return "SIMPLE" 表示简单问题（闲聊问候）, "QUERY" 表示复杂查询（询问类）, "ACTION" 表示复杂操作（指令式）
     */
    public String checkQuestionType(String userQuery) {
        try {
            log.info("[PlanService.checkQuestionType] 开始判断问题类型（SIMPLE/QUERY/ACTION）");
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
            
            log.info("[PlanService.checkQuestionType] AI返回结果: \"{}\"", responseContent);
            
            // 解析响应（三分类）
            if (responseContent != null) {
                String trimmed = responseContent.trim().toUpperCase();
                
                if (trimmed.contains("SIMPLE")) {
                    log.info("[PlanService.checkQuestionType] 判定为: SIMPLE（简单问题-闲聊问候）");
                    return "SIMPLE";
                } else if (trimmed.contains("QUERY")) {
                    log.info("[PlanService.checkQuestionType] 判定为: QUERY（复杂查询-询问类）");
                    return "QUERY";
                } else if (trimmed.contains("ACTION")) {
                    log.info("[PlanService.checkQuestionType] 判定为: ACTION（复杂操作-指令式）");
                    return "ACTION";
                }
            }
            
            // 默认当作复杂查询
            log.warn("[PlanService.checkQuestionType] 无法识别问题类型，默认使用QUERY");
            return "QUERY";
            
        } catch (Exception e) {
            log.error("[PlanService.checkQuestionType] 判断问题类型时出错，默认使用QUERY", e);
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
            log.info("[PlanService.matchPlanTemplate] 开始模板匹配，用户查询: \"{}\"，可用模板数: {}, 模板列表: {}", 
                userQuery, availableTemplates.size(), availableTemplates.stream().map(PlanTemplate::getTitle).toList());
            
            // 2. 如果没有可用模板，直接返回null
            if (availableTemplates.isEmpty()) {
                log.warn("[PlanService.matchPlanTemplate] 系统中没有可用的计划模板");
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
            log.info("[PlanService.matchPlanTemplate] 调用AI进行模板匹配");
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
            
            log.info("[PlanService.matchPlanTemplate] AI返回响应: \"{}\"", responseContent);
            
            // 6. 解析AI的响应
            String matchedTemplateId = parseMatchingResponse(responseContent, templateIdMap);
            
            if (matchedTemplateId != null) {
                log.info("[PlanService.matchPlanTemplate] 匹配成功，模板ID: {}", matchedTemplateId);
            } else {
                log.warn("[PlanService.matchPlanTemplate] 未找到匹配的模板");
            }
            
            return matchedTemplateId;
            
        } catch (Exception e) {
            log.error("[PlanService.matchPlanTemplate] 模板匹配过程中出现异常", e);
            return null;
        }
    }
    
    /**
     * 解析AI的匹配响应，提取模板ID
     */
    private String parseMatchingResponse(String responseContent, Map<String, String> templateIdMap) {
        log.info("[PlanService.parseMatchingResponse] 开始解析AI响应: \"{}\"", responseContent);
        
        if (responseContent == null || responseContent.trim().isEmpty()) {
            log.warn("[PlanService.parseMatchingResponse] AI响应内容为空");
            return null;
        }
        
        String content = responseContent.trim();
        
        // 去除可能的markdown代码块标记
        if (content.startsWith("```")) {
            // 移除开头的 ```
            content = content.substring(3);
            // 移除可能的语言标识（如 ```json）
            int firstNewline = content.indexOf('\n');
            if (firstNewline > 0) {
                content = content.substring(firstNewline + 1);
            }
            // 移除结尾的 ```
            if (content.endsWith("```")) {
                content = content.substring(0, content.length() - 3);
            }
            content = content.trim();
            log.info("[PlanService.parseMatchingResponse] 去除markdown标记后: \"{}\"", content);
        }
        
        if (content.toUpperCase().contains("NO_MATCH") || content.toUpperCase().contains("NO MATCH")) {
            log.info("[PlanService.parseMatchingResponse] AI表示无匹配");
            return null;
        }
        
        if (content.toUpperCase().startsWith("MATCH:")) {
            String candidateId = content.substring(6).trim();
            log.info("[PlanService.parseMatchingResponse] 提取到候选模板ID: {}", candidateId);
            
            String actualTemplateId = templateIdMap.get(candidateId);
            if (actualTemplateId != null) {
                log.info("[PlanService.parseMatchingResponse] 验证通过，实际模板ID: {}", actualTemplateId);
                return actualTemplateId;
            } else {
                log.warn("[PlanService.parseMatchingResponse] 候选ID \"{}\" 在映射表中不存在", candidateId);
            }
        }
        
        log.warn("[PlanService.parseMatchingResponse] 无法解析出有效的模板ID");
        return null;
    }
    
    // ===== 计划执行功能 =====
    
    /**
     * 处理计划模板匹配失败的情况
     * @param userId 用户ID
     * @return 错误响应
     */
    public ResponseEntity<Map<String, Object>> handleNoTemplateMatch(String userId) {
        log.warn("[PlanService.handleNoTemplateMatch] 未找到匹配的计划模板，用户ID: {}", userId);
        
        String apologyMessage = "很抱歉，您的问题超出了我目前的处理范围。我目前只能处理与已配置模板相关的任务。请尝试重新描述您的需求，或联系管理员添加相应的处理模板。";
        sseService.broadcast(userId, ResponseMessage.text(sseService.generateId(), "assistant", apologyMessage));
        
        Map<String, Object> errorResponse = new HashMap<>();
        errorResponse.put("error", apologyMessage);
        return ResponseEntity.badRequest().body(errorResponse);
    }
    
    /**
     * 执行计划模板并返回响应（向后兼容，不传sessionId）
     * @deprecated 建议使用 executePlan(String, String, String, String) 支持多会话隔离
     * @param planTemplateId 计划模板ID
     * @param message 用户消息
     * @param userId 用户ID
     * @return 响应结果
     */
    @Deprecated
    public ResponseEntity<Map<String, Object>> executePlan(String planTemplateId, String message, String userId) {
        return executePlan(planTemplateId, message, userId, null);
    }
    
    /**
     * 执行计划模板并返回响应（支持多会话隔离）
     * @param planTemplateId 计划模板ID
     * @param message 用户消息
     * @param userId 用户ID
     * @param sessionId 会话ID（可选，用于多会话隔离）
     * @return 响应结果
     */
    public ResponseEntity<Map<String, Object>> executePlan(String planTemplateId, String message, String userId, String sessionId) {
        try {
            log.info("[PlanService.executePlan] 开始执行计划模板: {}, 用户ID: {}, 会话ID: {}", planTemplateId, userId, sessionId);
            
            String conversationId = memoryService.generateConversationId();
            
            String query = "Execute plan template: " + planTemplateId;
            Memory memory = new Memory(conversationId, query);
            memoryService.saveMemory(memory);
            
            Map<String, Object> replacementParams = new HashMap<>();
            replacementParams.put("userRequirement", message);
            
            PlanExecutionWrapper wrapper = executePlanTemplate(planTemplateId, null, conversationId,
                    replacementParams, true, null);
            
            // ✅ 保存用户、计划和会话的映射关系（支持多会话隔离）
            saveUserPlan(wrapper.getRootPlanId(), userId, sessionId);
            
            // 异步执行
            wrapper.getResult().whenComplete((result, throwable) -> {
                if (throwable != null) {
                    log.error("[PlanService.executePlan] 异步执行失败, planId: {}", wrapper.getRootPlanId(), throwable);
                } else {
                    log.info("[PlanService.executePlan] 异步执行完成, planId: {}", wrapper.getRootPlanId());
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
            log.error("[PlanService.executePlan] 执行失败, 模板ID: {}", planTemplateId, e);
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
            log.info("[PlanService.executePlanTemplate] 生成新的planId: {}", currentPlanId);
            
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
            
            // 🔑 关键：注入当前用户信息到Plan参数中（解决多线程高并发用户隔离问题）
            try {
                UserContext userContext = UserContextHolder.getContext();
                if (userContext != null) {
                    // 将用户信息作为参数注入，Plan模板可以使用 <<userId>>, <<userName>> 等占位符
                    parametersForReplacement.put("userId", userContext.getUserId() != null ? userContext.getUserId() : "");
                    parametersForReplacement.put("userName", userContext.getUserName() != null ? userContext.getUserName() : "");
                    parametersForReplacement.put("userEmail", userContext.getUserEmail() != null ? userContext.getUserEmail() : "");
                    parametersForReplacement.put("userDepartment", userContext.getUserDepartment() != null ? userContext.getUserDepartment() : "");
                    parametersForReplacement.put("userRole", userContext.getUserRole() != null ? userContext.getUserRole() : "");
                    parametersForReplacement.put("jobNumber", userContext.getJobNumber() != null ? userContext.getJobNumber() : "");
                    parametersForReplacement.put("superiorName", userContext.getSuperiorName() != null ? userContext.getSuperiorName() : "");
                    parametersForReplacement.put("superiorCasId", userContext.getSuperiorCasId() != null ? userContext.getSuperiorCasId() : "");
                    
                    log.info("✅ [PlanService] 用户信息已注入Plan参数: userId={}, userName={}", 
                        userContext.getUserId(), userContext.getUserName());
                } else {
                    log.warn("⚠️ [PlanService] UserContext为空，Plan将使用空的用户信息参数");
                    // 即使为空也注入空字符串，避免参数缺失错误
                    parametersForReplacement.put("userId", "");
                    parametersForReplacement.put("userName", "");
                    parametersForReplacement.put("userEmail", "");
                    parametersForReplacement.put("userDepartment", "");
                    parametersForReplacement.put("userRole", "");
                    parametersForReplacement.put("jobNumber", "");
                    parametersForReplacement.put("superiorName", "");
                    parametersForReplacement.put("superiorCasId", "");
                }
            } catch (Exception e) {
                log.error("❌ [PlanService] 获取用户上下文失败，Plan将使用空的用户信息", e);
                // 容错处理：注入空字符串
                parametersForReplacement.put("userId", "");
                parametersForReplacement.put("userName", "");
                parametersForReplacement.put("userEmail", "");
                parametersForReplacement.put("userDepartment", "");
                parametersForReplacement.put("userRole", "");
                parametersForReplacement.put("jobNumber", "");
                parametersForReplacement.put("superiorName", "");
                parametersForReplacement.put("superiorCasId", "");
            }
            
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
            log.error("[PlanService.saveUserPlan] 参数为空: planId={}, userId={}", planId, userId);
            return;
        }
        userPlanMap.put(planId, userId);
        log.info("[PlanService.saveUserPlan] 保存映射: planId={}, userId={}", planId, userId);
    }
    
    /**
     * 保存用户、计划和会话的映射关系（支持多会话隔离）
     * @param planId 计划ID
     * @param userId 用户ID
     * @param sessionId 会话ID
     */
    public void saveUserPlan(String planId, String userId, String sessionId) {
        if (planId == null || userId == null) {
            log.error("[PlanService.saveUserPlan] 参数为空: planId={}, userId={}", planId, userId);
            return;
        }
        userPlanMap.put(planId, userId);
        if (sessionId != null && !sessionId.isEmpty()) {
            planSessionMap.put(planId, sessionId);
            log.info("[PlanService.saveUserPlan] 保存映射: planId={}, userId={}, sessionId={}", planId, userId, sessionId);
        } else {
            log.info("[PlanService.saveUserPlan] 保存映射: planId={}, userId={} (无sessionId)", planId, userId);
        }
    }
    
    /**
     * 根据计划ID查询用户ID
     * @param planId 计划ID
     * @return 用户ID，如果不存在则返回null
     */
    public String getUserIdByPlanId(String planId) {
        String userId = userPlanMap.get(planId);
        if (userId == null) {
            log.warn("[PlanService.getUserIdByPlanId] 未找到用户: planId={}", planId);
        }
        return userId;
    }
    
    /**
     * 根据计划ID查询会话ID
     * @param planId 计划ID
     * @return 会话ID，如果不存在则返回null
     */
    public String getSessionIdByPlanId(String planId) {
        String sessionId = planSessionMap.get(planId);
        if (sessionId == null) {
            log.debug("[PlanService.getSessionIdByPlanId] 未找到会话ID: planId={}", planId);
        }
        return sessionId;
    }
    
    /**
     * 删除计划映射
     * @param planId 计划ID
     */
    public void removeUserPlan(String planId) {
        String userId = userPlanMap.remove(planId);
        String sessionId = planSessionMap.remove(planId);
        if (userId != null) {
            log.debug("[PlanService.removeUserPlan] 删除映射: planId={}, userId={}, sessionId={}", planId, userId, sessionId);
        }
    }
}

