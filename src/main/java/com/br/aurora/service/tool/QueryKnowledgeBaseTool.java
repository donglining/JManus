package com.br.aurora.service.tool;

import com.alibaba.cloud.ai.manus.tool.code.ToolExecuteResult;
import com.br.aurora.service.CybertronService;
import com.br.common.vo.ResponseMessage;
import com.br.proxy.sse.service.SseService;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;

/**
 * 查询知识库工具
 * 用于查询企业知识库中的规则、制度、流程等信息
 * 🚀 优化：添加查询状态实时推送，提升用户体验
 */
@Slf4j
public class QueryKnowledgeBaseTool extends ReasoningTool<QueryKnowledgeBaseTool.Input> {
    
    private final CybertronService cybertronService;
    private final String userId;
    private final String sessionId;
    private final SseService sseService;
    
    public QueryKnowledgeBaseTool(CybertronService cybertronService, String userId, String sessionId, SseService sseService) {
        this.cybertronService = cybertronService;
        this.userId = userId;
        this.sessionId = sessionId;
        this.sseService = sseService;
    }
    
    @Data
    public static class Input {
        private String question; // 要查询的问题
    }
    
    @Override
    public String getName() {
        return "query_knowledge_base";
    }
    
    @Override
    public String getDescription() {
        return """
                查询企业知识库以获取规则、制度、流程等信息。
                适用于：
                - 查询公司政策和规定（如年假计算规则、报销制度）
                - 查询办事流程和指南
                - 查询企业信息（如地址、联系方式）
                
                注意：知识库中不包含个人信息，个人信息请使用 get_user_info 工具。
                """;
    }
    
    @Override
    public String getParameters() {
        return """
                {
                    "type": "object",
                    "properties": {
                        "question": {
                            "type": "string",
                            "description": "要查询的问题，建议明确具体，如'年假计算规则是什么'、'报销流程怎么办理'"
                        }
                    },
                    "required": ["question"]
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
            log.info("[QueryKnowledgeBaseTool] 查询知识库，question={}", input.getQuestion());
            
            // ✅ 推送查询开始状态（精确推送到指定 session）
            if (sessionId != null && !sessionId.isEmpty()) {
                sseService.sendToSession(sessionId, 
                    ResponseMessage.text(statusMessageId, "assistant", "\n\n🔍 正在查询知识库...\n"));
            } else {
                sseService.broadcast(userId, 
                    ResponseMessage.text(statusMessageId, "assistant", "\n\n🔍 正在查询知识库...\n"));
            }
            
            // 查询知识库
            String knowledgeAnswer = cybertronService.query(input.getQuestion(), userId);
            
            // 判断是否是有效答案
            if (knowledgeAnswer != null && !knowledgeAnswer.trim().isEmpty() 
                && cybertronService.isValidKnowledgeAnswer(input.getQuestion(), knowledgeAnswer)) {
                log.info("[QueryKnowledgeBaseTool] 知识库检索到有效答案");
                
                // ✅ 推送查询完成状态（精确推送到指定 session）
                if (sessionId != null && !sessionId.isEmpty()) {
                    sseService.sendToSession(sessionId, 
                        ResponseMessage.text(statusMessageId, "assistant", "✅ 知识库查询完成\n\n"));
                } else {
                    sseService.broadcast(userId, 
                        ResponseMessage.text(statusMessageId, "assistant", "✅ 知识库查询完成\n\n"));
                }
                
                return new ToolExecuteResult(knowledgeAnswer);
            }
            
            log.warn("[QueryKnowledgeBaseTool] 知识库未找到有效答案");
            
            // ✅ 推送未找到结果状态（精确推送到指定 session）
            if (sessionId != null && !sessionId.isEmpty()) {
                sseService.sendToSession(sessionId, 
                    ResponseMessage.text(statusMessageId, "assistant", "⚠️ 知识库中未找到相关信息\n\n"));
            } else {
                sseService.broadcast(userId, 
                    ResponseMessage.text(statusMessageId, "assistant", "⚠️ 知识库中未找到相关信息\n\n"));
            }
            
            return new ToolExecuteResult("知识库中未找到相关信息");
            
        } catch (Exception e) {
            log.error("[QueryKnowledgeBaseTool] 查询知识库失败", e);
            
            // ✅ 推送错误状态（精确推送到指定 session）
            if (sessionId != null && !sessionId.isEmpty()) {
                sseService.sendToSession(sessionId, 
                    ResponseMessage.text(statusMessageId, "assistant", "❌ 知识库查询失败\n\n"));
            } else {
                sseService.broadcast(userId, 
                    ResponseMessage.text(statusMessageId, "assistant", "❌ 知识库查询失败\n\n"));
            }
            
            return new ToolExecuteResult("查询知识库失败: " + e.getMessage());
        }
    }
}

