package com.br.aurora.controller;

import com.alibaba.cloud.ai.manus.planning.service.IPlanParameterMappingService;
import com.alibaba.cloud.ai.manus.planning.service.PlanTemplateService;
import com.alibaba.cloud.ai.manus.runtime.entity.vo.ExecutionStep;
import com.alibaba.cloud.ai.manus.runtime.entity.vo.PlanExecutionResult;
import com.alibaba.cloud.ai.manus.runtime.entity.vo.PlanExecutionWrapper;
import com.alibaba.cloud.ai.manus.runtime.entity.vo.PlanInterface;
import com.alibaba.cloud.ai.manus.runtime.service.PlanIdDispatcher;
import com.alibaba.cloud.ai.manus.runtime.service.PlanningCoordinator;
import com.alibaba.cloud.ai.manus.workspace.conversation.entity.vo.Memory;
import com.alibaba.cloud.ai.manus.workspace.conversation.service.MemoryService;
import com.alibaba.cloud.ai.manus.llm.LlmService;
import com.alibaba.cloud.ai.manus.prompt.service.PromptService;
import com.alibaba.cloud.ai.manus.prompt.model.enums.PromptEnum;
import com.br.aurora.service.PlanMatchingService;
import com.br.aurora.service.UserPlanService;
import com.br.aurora.service.UserInfoService;
import com.br.aurora.context.UserContext;
import com.br.aurora.context.UserContextHolder;
import com.br.common.vo.ResponseMessage;
import com.br.proxy.sse.service.SseService;
import com.fasterxml.jackson.databind.ObjectMapper;

import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * 聊天控制器
 * 处理用户聊天请求和计划执行
 */
@Slf4j
@RestController
@RequestMapping("/api/v1")
public class ChatController {
    @Autowired
    private MemoryService memoryService;
    @Autowired
    private PlanTemplateService planTemplateService;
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
    @Autowired
    private UserPlanService userPlanService;
    @Autowired
    private PlanMatchingService planMatchingService;
    @Autowired
    @Lazy
    private LlmService llmService;
    @Autowired
    private PromptService promptService;
    @Autowired
    private UserInfoService userInfoService;

    @PostMapping("/chat")
    @CrossOrigin(origins = "*")
    public ResponseEntity<Map<String, Object>> handleChat(
            @RequestParam String sessionId, 
            @RequestParam(required = false, defaultValue = "default-user") String userId,
            @RequestBody String message) {
        
        try {
            // 1. 设置用户上下文（每个请求开始时）
            UserContext userContext = userInfoService.getUserInfo(userId);
            UserContextHolder.setContext(userContext);
            log.info("🔐 用户上下文已设置: {}", userContext.getUserName());
            
            // 广播用户消息
            sseService.broadcast(userId, ResponseMessage.text(sseService.generateId(), "user", message));
            
            // AI智能匹配计划模版
            String planTemplateId = planMatchingService.intelligentPlanMatching(message);
            
            // 处理简单问题 - 直接回答
            if ("SIMPLE_QUESTION".equals(planTemplateId)) {
                log.info("💬 识别为简单问题，直接使用AI回答");
                return handleSimpleQuestion(message, userId);
            }
            
            // 如果没有匹配到模板，返回友好提示
            if (planTemplateId == null || planTemplateId.trim().isEmpty()) {
                log.warn("❌ 未找到匹配的计划模板，用户查询超出处理范围");
                
                // 广播系统回复消息
                String apologyMessage = "很抱歉，您的问题超出了我目前的处理范围。我目前只能处理与已配置模板相关的任务。请尝试重新描述您的需求，或联系管理员添加相应的处理模板。";
                sseService.broadcast(userId, ResponseMessage.text(sseService.generateId(), "assistant", apologyMessage));
                
                // 返回错误响应
                Map<String, Object> errorResponse = new HashMap<>();
                errorResponse.put("error", apologyMessage);
                return ResponseEntity.badRequest().body(errorResponse);
            }
            
            log.info("✅ AI智能匹配成功，使用模板: {}", planTemplateId);
            
            String conversationId = memoryService.generateConversationId();

            String query = "Execute plan template: " + planTemplateId;
            // Create Memory VO and save it
            Memory memory = new Memory(conversationId, query);
            memoryService.saveMemory(memory);

            // Get replacement parameters for <<>> replacement
            Map<String, Object> replacementParams = new HashMap<>();
            replacementParams.put("userRequirement", message);
            // Execute the plan template using the new unified method
            PlanExecutionWrapper wrapper = executePlanTemplate(planTemplateId, null, conversationId,
                    replacementParams, true, null);

            // 保存用户和计划的映射关系
            userPlanService.saveUserPlan(wrapper.getRootPlanId(), userId);

            // Start the async execution (fire and forget)
            wrapper.getResult().whenComplete((result, throwable) -> {
                if (throwable != null) {
                    log.error("Async plan execution failed for planId: {}", wrapper.getRootPlanId(), throwable);
                } else {
                    log.info("Async plan execution completed for planId: {}", wrapper.getRootPlanId());
                }
            });

            // Return task ID and initial status
            Map<String, Object> response = new HashMap<>();
            response.put("planId", wrapper.getRootPlanId());
            response.put("status", "processing");
            response.put("message", "Task submitted, processing");
            response.put("conversationId", conversationId);
            response.put("toolName", planTemplateId);
            response.put("planTemplateId", planTemplateId);

            return ResponseEntity.ok(response);

        } catch (Exception e) {
            log.error("Failed to start plan execution", e);
            Map<String, Object> errorResponse = new HashMap<>();
            errorResponse.put("error", "Failed to start plan execution: " + e.getMessage());
            return ResponseEntity.internalServerError().body(errorResponse);
        } finally {
            // 2. 清理用户上下文（每个请求结束时，防止内存泄漏）
            UserContextHolder.clear();
            log.debug("🧹 用户上下文已清理");
        }
    }

    private PlanExecutionWrapper executePlanTemplate(String planTemplateId, List<String> uploadedFiles,
                                                     String conversationId, Map<String, Object> replacementParams, boolean isVueRequest, String uploadKey) {
        if (planTemplateId == null || planTemplateId.trim().isEmpty()) {
            log.error("Plan template ID is null or empty");
            throw new IllegalArgumentException("Plan template ID cannot be null or empty");
        }
        String planJson = null;
        try {

            String currentPlanId;
            String rootPlanId;
            currentPlanId = planIdDispatcher.generatePlanId();
            rootPlanId = currentPlanId;
            log.info("🆕 Generated new planId: {}", currentPlanId);

            // Generate conversation ID if not provided
            if (!StringUtils.hasText(conversationId)) {
                conversationId = memoryService.generateConversationId();
            }

            // Get the latest plan version JSON string
            planJson = planTemplateService.getLatestPlanVersion(planTemplateId);
            if (planJson == null) {
                throw new RuntimeException("Plan template not found: " + planTemplateId);
            }

            // Prepare parameters for replacement
            Map<String, Object> parametersForReplacement = new HashMap<>();
            if (replacementParams != null) {
                parametersForReplacement.putAll(replacementParams);
            }
            // Add the generated planId to parameters
            parametersForReplacement.put("planId", rootPlanId);

            // Replace parameter placeholders (<< >>) with actual input parameters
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
            } else {
                log.debug("No parameter replacement needed - replacementParams: {}",
                        replacementParams != null ? replacementParams.size() : 0);
            }

            // Parse the plan JSON to create PlanInterface
            PlanInterface plan = objectMapper.readValue(planJson, PlanInterface.class);

            // Handle uploaded files if present
            if (uploadedFiles != null && !uploadedFiles.isEmpty()) {
                log.info("Uploaded files will be handled by the execution context for plan template: {}",
                        uploadedFiles.size());

                // Attach uploaded files to each step's stepRequirement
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

            // Log uploadKey if provided
            if (uploadKey != null) {
                log.info("Executing plan with upload key: {}", uploadKey);
            }

            // Execute using the PlanningCoordinator
            CompletableFuture<PlanExecutionResult> future = planningCoordinator.executeByPlan(plan, rootPlanId, null,
                    currentPlanId, null, isVueRequest, uploadKey);

            // Return the wrapper containing both the future and rootPlanId
            return new PlanExecutionWrapper(future, rootPlanId);

        } catch (Exception e) {
            log.error("Failed to execute plan template: {}", planTemplateId, e);
            log.error("Failed to execute plan json : {}", planJson);
            CompletableFuture<PlanExecutionResult> failedFuture = new CompletableFuture<>();
            failedFuture.completeExceptionally(new RuntimeException("Plan execution failed: " + e.getMessage(), e));
            return new PlanExecutionWrapper(failedFuture, null);
        }
    }
    
    /**
     * 处理简单问题 - 以 Jmanus 助手的身份回答，不执行计划模板
     * @param message 用户消息
     * @param userId 用户ID
     * @return 响应结果
     */
    private ResponseEntity<Map<String, Object>> handleSimpleQuestion(String message, String userId) {
        try {
            log.info("🤖 开始生成简单问题的 Jmanus 助手回答...");
            
            ChatClient chatClient = llmService.getDiaChatClient();
            
            // 构建 Jmanus 助手的系统提示词
            String systemPrompt = buildJmanusSystemPrompt();
            log.info("提示词："+systemPrompt);

            // 以 Jmanus 助手的身份回答
            String answer = chatClient.prompt()
                    .system(systemPrompt)
                    .user(message)
                    .call()
                    .content();
            
            log.info("✅ Jmanus 助手回答生成完成，长度: {}", answer != null ? answer.length() : 0);
            
            // 通过SSE广播AI的回答
            sseService.broadcast(userId, ResponseMessage.text(sseService.generateId(), "assistant", answer));
            
            // 返回成功响应
            Map<String, Object> response = new HashMap<>();
            response.put("status", "completed");
            response.put("message", "Simple question answered by Jmanus assistant");
            response.put("answer", answer);
            response.put("isSimpleQuestion", true);
            
            return ResponseEntity.ok(response);
            
        } catch (Exception e) {
            log.error("处理简单问题时出错", e);
            
            // 返回默认回复（保持 Jmanus 身份）
            String fallbackAnswer = "您好！我是 Jmanus，很高兴为您服务。请问有什么可以帮助您的？";
            sseService.broadcast(userId, ResponseMessage.text(sseService.generateId(), "assistant", fallbackAnswer));
            
            Map<String, Object> response = new HashMap<>();
            response.put("status", "completed");
            response.put("message", "Fallback answer provided by Jmanus");
            response.put("answer", fallbackAnswer);
            response.put("isSimpleQuestion", true);
            
            return ResponseEntity.ok(response);
        }
    }
    
    /**
     * 构建 Jmanus 助手的系统提示词（包含用户上下文信息）
     * 使用 PromptService 从数据库加载标准提示词，并注入当前用户信息
     * @return Jmanus 助手的个性化人设描述
     */
    private String buildJmanusSystemPrompt() {
        // 从 ThreadLocal 获取当前用户上下文
        UserContext userContext = UserContextHolder.getContext();
        
        // 如果没有用户上下文，使用默认值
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
}

