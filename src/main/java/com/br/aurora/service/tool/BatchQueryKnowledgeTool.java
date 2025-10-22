package com.br.aurora.service.tool;

import com.alibaba.cloud.ai.manus.tool.code.ToolExecuteResult;
import com.br.aurora.service.CybertronService;
import com.br.common.vo.ResponseMessage;
import com.br.proxy.sse.service.SseService;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

/**
 * 批量查询知识库工具
 * 🚀 性能优化：支持一次查询多个问题，并行执行，大幅提升速度
 * 🚀 用户体验优化：实时推送查询进度
 * 
 * 使用场景：当用户提出多个问题时，一次性查询所有问题，而不是逐个查询
 * 例如："公司的简介是怎么样的？年假怎么计算？报销流程是什么？"
 */
@Slf4j
public class BatchQueryKnowledgeTool extends ReasoningTool<BatchQueryKnowledgeTool.Input> {
    
    private final CybertronService cybertronService;
    private final String userId;
    private final String sessionId;
    private final Executor executor; // 专用线程池
    private final SseService sseService;
    
    public BatchQueryKnowledgeTool(CybertronService cybertronService, String userId, String sessionId, Executor executor, SseService sseService) {
        this.cybertronService = cybertronService;
        this.userId = userId;
        this.sessionId = sessionId;
        this.executor = executor;
        this.sseService = sseService;
    }
    
    @Data
    public static class Input {
        private List<String> questions; // 要查询的多个问题
    }
    
    @Override
    public String getName() {
        return "batch_query_knowledge_base";
    }
    
    @Override
    public String getDescription() {
        return """
                批量查询企业知识库（高性能版本）。
                适用于：
                - 用户一次提出多个问题时
                - 需要查询多个不同主题的规则或政策时
                
                优势：并行查询，速度快3-5倍
                
                注意：
                - 每个问题应该是独立的，明确的查询
                - 建议一次查询2-5个问题
                - 如果只有1个问题，请使用 query_knowledge_base
                """;
    }
    
    @Override
    public String getParameters() {
        return """
                {
                    "type": "object",
                    "properties": {
                        "questions": {
                            "type": "array",
                            "items": {
                                "type": "string"
                            },
                            "description": "要查询的多个问题列表，如['年假计算规则是什么', '报销流程怎么办理', '公司地址是哪里']",
                            "minItems": 2,
                            "maxItems": 10
                        }
                    },
                    "required": ["questions"]
                }
                """;
    }
    
    @Override
    public Class<Input> getInputType() {
        return Input.class;
    }
    
    @Override
    public ToolExecuteResult run(Input input) {
        String statusMessageId = sseService.generateId();
        
        try {
            List<String> questions = input.getQuestions();
            if (questions == null || questions.isEmpty()) {
                return new ToolExecuteResult("未提供查询问题");
            }
            
            log.info("🚀 [BatchQueryKnowledgeTool] 开始并行查询 {} 个问题", questions.size());
            
            // ✅ 推送查询开始状态（精确推送到指定 session）
            if (sessionId != null && !sessionId.isEmpty()) {
                sseService.sendToSession(sessionId, 
                    ResponseMessage.text(statusMessageId, "assistant", 
                        String.format("\n\n🔍 正在并行查询 %d 个问题...\n", questions.size())));
            } else {
                sseService.broadcast(userId, 
                    ResponseMessage.text(statusMessageId, "assistant", 
                        String.format("\n\n🔍 正在并行查询 %d 个问题...\n", questions.size())));
            }
            
            long startTime = System.currentTimeMillis();
            AtomicInteger completedCount = new AtomicInteger(0);
            
            // 🔥 关键优化：并行查询所有问题
            List<CompletableFuture<QueryResult>> futures = questions.stream()
                .map(question -> CompletableFuture.supplyAsync(() -> {
                    QueryResult result = querySingleQuestion(question);
                    
                    // ✅ 每完成一个问题，推送进度更新（精确推送到指定 session）
                    int completed = completedCount.incrementAndGet();
                    if (sessionId != null && !sessionId.isEmpty()) {
                        sseService.sendToSession(sessionId, 
                            ResponseMessage.text(statusMessageId, "assistant", 
                                String.format("⏳ 进度: %d/%d\n", completed, questions.size())));
                    } else {
                        sseService.broadcast(userId, 
                            ResponseMessage.text(statusMessageId, "assistant", 
                                String.format("⏳ 进度: %d/%d\n", completed, questions.size())));
                    }
                    
                    return result;
                }, executor))
                .collect(Collectors.toList());
            
            // 等待所有查询完成
            CompletableFuture.allOf(futures.toArray(new CompletableFuture[0])).join();
            
            // 收集结果
            List<QueryResult> results = futures.stream()
                .map(CompletableFuture::join)
                .collect(Collectors.toList());
            
            long elapsed = System.currentTimeMillis() - startTime;
            long successCount = results.stream().filter(r -> r.success).count();
            log.info("✅ [BatchQueryKnowledgeTool] 并行查询完成，耗时: {}ms，成功: {}/{}", 
                elapsed, successCount, questions.size());
            
            // ✅ 推送查询完成状态（精确推送到指定 session）
            if (sessionId != null && !sessionId.isEmpty()) {
                sseService.sendToSession(sessionId, 
                    ResponseMessage.text(statusMessageId, "assistant", 
                        String.format("✅ 批量查询完成！耗时 %.1f 秒，成功 %d/%d\n\n", 
                            elapsed / 1000.0, successCount, questions.size())));
            } else {
                sseService.broadcast(userId, 
                    ResponseMessage.text(statusMessageId, "assistant", 
                        String.format("✅ 批量查询完成！耗时 %.1f 秒，成功 %d/%d\n\n", 
                            elapsed / 1000.0, successCount, questions.size())));
            }
            
            // 构建格式化的结果
            StringBuilder response = new StringBuilder();
            response.append("知识库查询结果（共").append(questions.size()).append("个问题）：\n\n");
            
            for (int i = 0; i < results.size(); i++) {
                QueryResult result = results.get(i);
                response.append("【问题").append(i + 1).append("】").append(result.question).append("\n");
                
                if (result.success) {
                    response.append("回答：").append(result.answer).append("\n\n");
                } else {
                    response.append("回答：知识库中未找到相关信息\n\n");
                }
            }
            
            return new ToolExecuteResult(response.toString());
            
        } catch (Exception e) {
            log.error("[BatchQueryKnowledgeTool] 批量查询失败", e);
            return new ToolExecuteResult("批量查询失败: " + e.getMessage());
        }
    }
    
    /**
     * 查询单个问题（内部方法）
     */
    private QueryResult querySingleQuestion(String question) {
        try {
            log.info("[BatchQueryKnowledgeTool] 查询单个问题: {}", question);
            
            String answer = cybertronService.query(question, userId);
            
            // 判断是否是有效答案
            boolean isValid = answer != null && !answer.trim().isEmpty() 
                && cybertronService.isValidKnowledgeAnswer(question, answer);
            
            if (isValid) {
                return new QueryResult(question, answer, true);
            } else {
                return new QueryResult(question, null, false);
            }
            
        } catch (Exception e) {
            log.error("[BatchQueryKnowledgeTool] 查询单个问题失败: {}", question, e);
            return new QueryResult(question, null, false);
        }
    }
    
    /**
     * 查询结果封装
     */
    private static class QueryResult {
        final String question;
        final String answer;
        final boolean success;
        
        QueryResult(String question, String answer, boolean success) {
            this.question = question;
            this.answer = answer;
            this.success = success;
        }
    }
}

