package com.br.aurora.service;

import com.br.aurora.service.IntentParserService.Intent;
import com.br.aurora.service.IntentParserService.IntentType;
import com.br.aurora.service.intent.IntentHandler;
import com.br.common.vo.ResponseMessage;
import com.br.proxy.sse.service.SseService;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;

import jakarta.annotation.PostConstruct;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * 复合问题处理器
 * 负责顺序执行多个意图，汇总结果
 */
@Slf4j
@Service
public class CompositeQuestionHandler {
    
    @Autowired
    private SseService sseService;
    
    @Autowired
    private List<IntentHandler> intentHandlers;
    
    @Autowired
    @Qualifier("intentExecutor")
    private Executor intentExecutor;
    
    // 策略映射：IntentType -> IntentHandler
    private Map<IntentType, IntentHandler> handlerMap = new HashMap<>();
    
    // 意图执行超时时间（秒）
    private static final int INTENT_TIMEOUT_SECONDS = 30;
    
    @PostConstruct
    public void init() {
        // 根据 Handler 类名自动映射到 IntentType
        for (IntentHandler handler : intentHandlers) {
            String handlerName = handler.getClass().getSimpleName();
            if (handlerName.contains("Simple")) {
                handlerMap.put(IntentType.SIMPLE, handler);
                log.info("[CompositeQuestionHandler.init] 注册 SIMPLE 处理器: {}", handlerName);
            } else if (handlerName.contains("Query")) {
                handlerMap.put(IntentType.QUERY, handler);
                log.info("[CompositeQuestionHandler.init] 注册 QUERY 处理器: {}", handlerName);
            } else if (handlerName.contains("Action")) {
                handlerMap.put(IntentType.ACTION, handler);
                log.info("[CompositeQuestionHandler.init] 注册 ACTION 处理器: {}", handlerName);
            }
        }
    }
    
    /**
     * 意图执行结果
     */
    @Data
    @AllArgsConstructor
    public static class IntentResult {
        private Intent intent;
        private boolean success;
        private String result;
        private String errorMessage;
        
        public static IntentResult success(Intent intent, String result) {
            return new IntentResult(intent, true, result, null);
        }
        
        public static IntentResult failure(Intent intent, String errorMessage) {
            return new IntentResult(intent, false, null, errorMessage);
        }
    }
    
    /**
     * 处理问题（单个或多个意图）- 优化版：并行执行
     * 使用策略模式自动路由到对应的 Handler
     * 
     * 优化策略（参考 Jmanus 的 MapReducePlanExecutor）：
     * 1. SIMPLE/QUERY **并行执行**，使用 CompletableFuture + 专用线程池
     * 2. ACTION 异步执行（不阻塞返回），结果通过 SSE 推送
     * 3. 添加超时控制，避免慢查询阻塞
     * 
     * @param intents 意图列表（可能是1个或多个）
     * @param userId 用户ID
     * @return 响应结果
     */
    public ResponseEntity<Map<String, Object>> handleCompositeQuestion(
            List<Intent> intents, String userId) {
        
        long startTime = System.currentTimeMillis();
        log.info("🚀 [CompositeQuestionHandler.handleCompositeQuestion] 开始并行处理意图，数量: {}", intents.size());
        
        List<Intent> actionIntents = new ArrayList<>();
        List<CompletableFuture<IntentResult>> syncFutures = new ArrayList<>();
        
        // 第一阶段：并行执行所有 SIMPLE/QUERY 意图（使用 CompletableFuture）
        for (Intent intent : intents) {
            if (intent.getType() == IntentType.SIMPLE 
                || intent.getType() == IntentType.QUERY) {
                
                log.info("⚡ [CompositeQuestionHandler] 并行提交 {} 意图 {}: {}", 
                    intent.getType(), intent.getOrder(), intent.getContent());
                
                // 使用 CompletableFuture 并行执行（参考 Jmanus 的 MapReducePlanExecutor）
                CompletableFuture<IntentResult> future = CompletableFuture.supplyAsync(
                    () -> executeSyncIntent(intent, userId), 
                    intentExecutor
                ).orTimeout(INTENT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                 .exceptionally(ex -> {
                     log.error("❌ [CompositeQuestionHandler] 意图执行失败或超时: {}", intent.getContent(), ex);
                     return IntentResult.failure(intent, "执行超时或失败: " + ex.getMessage());
                 });
                
                syncFutures.add(future);
                
            } else if (intent.getType() == IntentType.ACTION) {
                // ACTION 意图暂存，异步执行
                actionIntents.add(intent);
            }
        }
        
        // 等待所有 SIMPLE/QUERY 并行执行完成（使用 CompletableFuture.allOf）
        List<IntentResult> syncResults = new ArrayList<>();
        if (!syncFutures.isEmpty()) {
            log.info("⏳ [CompositeQuestionHandler] 等待 {} 个并行意图执行完成...", syncFutures.size());
            
            try {
                // 等待所有任务完成（参考 Jmanus 的 CompletableFuture.allOf）
                CompletableFuture<Void> allFutures = CompletableFuture.allOf(
                    syncFutures.toArray(new CompletableFuture[0])
                );
                
                allFutures.join(); // 阻塞等待所有任务完成
                
                // 收集结果
                for (CompletableFuture<IntentResult> future : syncFutures) {
                    try {
                        IntentResult result = future.get();
                        syncResults.add(result);
                        logResult(result);
                    } catch (Exception e) {
                        log.error("❌ [CompositeQuestionHandler] 获取意图结果失败", e);
                    }
                }
                
                long elapsed = System.currentTimeMillis() - startTime;
                log.info("✅ [CompositeQuestionHandler] 并行执行完成，耗时: {}ms", elapsed);
                
            } catch (Exception e) {
                log.error("❌ [CompositeQuestionHandler] 并行执行出现异常", e);
            }
        }
        
        // 第二阶段：异步执行所有 ACTION 意图（不阻塞）
        if (!actionIntents.isEmpty()) {
            log.info("🔄 [CompositeQuestionHandler] 所有 SIMPLE/QUERY 执行完毕，异步启动 {} 个 ACTION 意图", 
                actionIntents.size());
            
            // 异步执行 ACTION，不等待完成
            executeActionsAsync(actionIntents, userId);
            
            // 为 ACTION 添加占位结果
            for (Intent actionIntent : actionIntents) {
                IntentResult placeholderResult = IntentResult.success(
                    actionIntent, 
                    "正在为您处理操作任务，稍后将通过消息推送结果"
                );
                syncResults.add(placeholderResult);
            }
        }
        
        // 第三阶段：立即返回 SIMPLE/QUERY 的结果（不等待 ACTION）
        return buildCompositeResponse(syncResults, userId, actionIntents.size());
    }
    
    /**
     * 同步执行意图（用于 SIMPLE/QUERY）
     * 根据意图类型自动路由到对应的 Handler
     */
    private IntentResult executeSyncIntent(Intent intent, String userId) {
        try {
            // 获取对应的 Handler
            IntentHandler handler = handlerMap.get(intent.getType());
            
            if (handler == null) {
                log.error("[CompositeQuestionHandler.executeSyncIntent] 未找到对应的 Handler: {}", intent.getType());
                return IntentResult.failure(intent, "不支持的意图类型");
            }
            
            // 同步调用 Handler 处理
            String result = handler.handle(intent, userId);
            
            return IntentResult.success(intent, result);
            
        } catch (Exception e) {
            log.error("[CompositeQuestionHandler.executeSyncIntent] 执行意图失败", e);
            return IntentResult.failure(intent, "执行失败: " + e.getMessage());
        }
    }
    
    /**
     * 启动所有 ACTION 意图执行
     * 不阻塞返回，结果通过 SSE 推送
     * 
     * 注意：ActionIntentHandler.handle() 内部调用的 PlanService.executePlan() 
     * 已经是异步的（fire-and-forget），所以这里直接调用即可
     */
    private void executeActionsAsync(List<Intent> actionIntents, String userId) {
        for (Intent actionIntent : actionIntents) {
            try {
                log.info("[CompositeQuestionHandler.executeActionsAsync] 启动 ACTION 意图 {}: {}", 
                    actionIntent.getOrder(), actionIntent.getContent());
                
                // 获取 ACTION Handler
                IntentHandler handler = handlerMap.get(IntentType.ACTION);
                
                if (handler != null) {
                    // 直接调用（内部 executePlan 已经是异步的）
                    handler.handle(actionIntent, userId);
                    
                    log.info("[CompositeQuestionHandler.executeActionsAsync] ACTION 意图 {} 已启动", 
                        actionIntent.getOrder());
                } else {
                    log.error("[CompositeQuestionHandler.executeActionsAsync] 未找到 ACTION Handler");
                }
                
            } catch (Exception e) {
                log.error("[CompositeQuestionHandler.executeActionsAsync] 启动 ACTION 失败", e);
                
                // 发送错误消息到前端
                String errorMsg = String.format("❌ 操作失败：%s\n原因：%s", 
                    actionIntent.getContent(), e.getMessage());
                sseService.broadcast(userId, 
                    ResponseMessage.text(sseService.generateId(), "assistant", errorMsg));
            }
        }
    }
    
    /**
     * 记录执行结果日志
     */
    private void logResult(IntentResult result) {
        if (result.isSuccess()) {
            log.info("[CompositeQuestionHandler] 意图执行成功");
        } else {
            log.warn("[CompositeQuestionHandler] 意图执行失败: {}", result.getErrorMessage());
        }
    }
    
    /**
     * 构建复合问题的响应结果
     * 
     * @param results 同步执行的结果（SIMPLE + QUERY + ACTION 占位符）
     * @param userId 用户ID
     * @param actionCount ACTION 意图数量（异步执行中）
     */
    private ResponseEntity<Map<String, Object>> buildCompositeResponse(
            List<IntentResult> results, String userId, int actionCount) {
        
        log.info("[CompositeQuestionHandler.buildCompositeResponse] 汇总同步执行结果，总数: {}，异步 ACTION: {}", 
            results.size(), actionCount);
        
        // 统计成功和失败数（不包括异步 ACTION）
        long syncSuccessCount = results.stream()
            .filter(r -> r.getIntent().getType() != IntentType.ACTION)
            .filter(IntentResult::isSuccess)
            .count();
        long syncFailureCount = results.stream()
            .filter(r -> r.getIntent().getType() != IntentType.ACTION)
            .count() - syncSuccessCount;
        
        log.info("[CompositeQuestionHandler.buildCompositeResponse] 同步结果 - 成功: {}, 失败: {}", 
            syncSuccessCount, syncFailureCount);
        
        // 构建汇总消息
        StringBuilder summary = new StringBuilder();
        
        // 1. SIMPLE/QUERY 的结果已经通过 SSE 实时发送，这里可以选择性地发送汇总
        if (syncFailureCount > 0) {
            String failureMsg = String.format("⚠️ 有 %d 个查询失败，请检查问题描述后重试", syncFailureCount);
            sseService.broadcast(userId, 
                ResponseMessage.text(sseService.generateId(), "assistant", failureMsg));
        }
        
        // 2. 如果有 ACTION，提示用户
        if (actionCount > 0) {
            String actionMsg = String.format("🔄 正在为您处理 %d 个操作任务，稍后将推送执行结果（如需填写表单会弹出提示）", actionCount);
            sseService.broadcast(userId, 
                ResponseMessage.text(sseService.generateId(), "assistant", actionMsg));
        }
        
        // 构建详细汇总（用于日志和返回）
        for (IntentResult result : results) {
            Intent intent = result.getIntent();
            
            if (result.isSuccess()) {
                summary.append("✅ ").append(intent.getType()).append(": ").append(intent.getContent()).append("\n");
                if (result.getResult() != null && !result.getResult().isEmpty()) {
                    summary.append("   ").append(result.getResult()).append("\n");
                }
            } else {
                summary.append("❌ ").append(intent.getType()).append(": ").append(intent.getContent()).append("\n");
                summary.append("   ").append(result.getErrorMessage()).append("\n");
            }
        }
        
        // 构建响应
        Map<String, Object> response = new HashMap<>();
        response.put("status", actionCount > 0 ? "processing" : "completed");
        response.put("message", "Query intents completed, action intents processing asynchronously");
        response.put("totalIntents", results.size());
        response.put("syncSuccessCount", syncSuccessCount);
        response.put("syncFailureCount", syncFailureCount);
        response.put("asyncActionCount", actionCount);
        response.put("isComposite", true);
        response.put("summary", summary.toString());
        
        // 添加详细结果
        List<Map<String, Object>> detailedResults = results.stream()
            .map(r -> {
                Map<String, Object> detail = new HashMap<>();
                detail.put("order", r.getIntent().getOrder());
                detail.put("type", r.getIntent().getType().toString());
                detail.put("content", r.getIntent().getContent());
                detail.put("success", r.isSuccess());
                detail.put("isAsync", r.getIntent().getType() == IntentType.ACTION);
                if (r.isSuccess()) {
                    detail.put("result", r.getResult());
                } else {
                    detail.put("error", r.getErrorMessage());
                }
                return detail;
            })
            .collect(Collectors.toList());
        
        response.put("results", detailedResults);
        
        return ResponseEntity.ok(response);
    }
}

