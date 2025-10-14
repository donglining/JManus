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
import com.br.aurora.service.PlanMatchingService;
import com.br.aurora.service.UserPlanService;
import com.br.common.vo.ResponseMessage;
import com.br.proxy.sse.service.SseService;
import com.fasterxml.jackson.databind.ObjectMapper;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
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

    @PostMapping("/chat")
    @CrossOrigin(origins = "*")
    public ResponseEntity<Map<String, Object>> handleChat(
            @RequestParam String sessionId, 
            @RequestParam(required = false, defaultValue = "default-user") String userId,
            @RequestBody String message) {
        
        // 广播用户消息
        sseService.broadcast(userId, ResponseMessage.text(sseService.generateId(), "user", message));
        
        try {
            // AI智能匹配计划模版
            String planTemplateId = planMatchingService.intelligentPlanMatching(message);
            
            // 如果没有匹配到模板，使用默认模板或返回错误
            if (planTemplateId == null || planTemplateId.trim().isEmpty()) {
                log.warn("❌ 未找到匹配的计划模板，使用默认模板");
                planTemplateId = "default-plan-id-001000222";
            } else {
                log.info("✅ AI智能匹配成功，使用模板: {}", planTemplateId);
            }
            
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
}

