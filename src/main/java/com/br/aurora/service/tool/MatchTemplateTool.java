package com.br.aurora.service.tool;

import com.alibaba.cloud.ai.manus.tool.code.ToolExecuteResult;
import com.br.aurora.service.IntentParserService.Intent;
import com.br.aurora.service.IntentParserService.IntentType;
import com.br.aurora.service.intent.ActionIntentHandler;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;

/**
 * 匹配并执行操作模板工具
 * 用于查找并执行任务模板
 * 直接调用ActionIntentHandler（ACTION本来就是异步的，不会影响推理过程）
 */
@Slf4j
public class MatchTemplateTool extends ReasoningTool<MatchTemplateTool.Input> {
    
    private final ActionIntentHandler actionIntentHandler;
    private final String userId;
    private final String sessionId;
    
    public MatchTemplateTool(ActionIntentHandler actionIntentHandler, String userId, String sessionId) {
        this.actionIntentHandler = actionIntentHandler;
        this.userId = userId;
        this.sessionId = sessionId;
    }
    
    @Data
    public static class Input {
        private String task; // 要执行的任务描述
    }
    
    @Override
    public String getName() {
        return "match_template";
    }
    
    @Override
    public String getDescription() {
        return """
                匹配并执行指定的操作任务。
                适用于：
                - 用户需要执行某个操作（如请假、报销、发送消息）
                - 系统会自动匹配模板并异步执行
                
                注意：操作会在后台异步执行，可能需要用户填写表单。
                """;
    }
    
    @Override
    public String getParameters() {
        return """
                {
                    "type": "object",
                    "properties": {
                        "task": {
                            "type": "string",
                            "description": "要执行的任务描述，如'帮我请假'、'发送钉钉消息'"
                        }
                    },
                    "required": ["task"]
                }
                """;
    }
    
    @Override
    public Class<Input> getInputType() {
        return Input.class;
    }
    
    @Override
    public ToolExecuteResult run(Input input) {
        try {
            log.info("[MatchTemplateTool] 委托给 ActionIntentHandler 执行操作，task={}", input.getTask());
            
            // 创建 Intent 对象
            Intent intent = new Intent(IntentType.ACTION, input.getTask(), 1);
            
            // ✅ 委托给 ActionIntentHandler 处理（会异步执行，支持多会话隔离）
            String result = actionIntentHandler.handle(intent, userId, sessionId);
            
            log.info("[MatchTemplateTool] ActionIntentHandler 已启动执行: {}", result);
            
            // 🔧 优化：返回标记，告诉AI不要输出技术细节，只需简单告知用户
            return new ToolExecuteResult("[内部消息-不要复述] 操作已在后台启动，表单将弹出");
            
        } catch (Exception e) {
            log.error("[MatchTemplateTool] 执行操作失败", e);
            return new ToolExecuteResult("操作执行失败，请稍后重试");
        }
    }
}

