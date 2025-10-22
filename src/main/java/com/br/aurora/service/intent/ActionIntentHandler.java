package com.br.aurora.service.intent;

import com.br.aurora.service.IntentParserService.Intent;
import com.br.aurora.service.PlanService;
import com.br.common.vo.ResponseMessage;
import com.br.proxy.sse.service.SseService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * ACTION 意图处理器
 * 负责处理操作类意图（匹配模板执行）
 * 
 * 参考原 ChatService.handleComplexAction() 实现
 */
@Slf4j
@Component
public class ActionIntentHandler implements IntentHandler {
    
    @Autowired
    private PlanService planService;
    
    @Autowired
    private SseService sseService;
    
    @Override
    public String handle(Intent intent, String userId) {
        return handle(intent, userId, null); // 调用新方法，sessionId 为 null（向后兼容）
    }
    
    /**
     * 处理 ACTION 意图（支持多会话隔离）
     * @param intent 意图对象
     * @param userId 用户ID
     * @param sessionId 会话ID（可选）
     * @return 处理结果
     */
    public String handle(Intent intent, String userId, String sessionId) {
        try {
            log.info("[ActionIntentHandler.handle] 开始智能匹配计划模板，操作: {}, sessionId: {}", intent.getContent(), sessionId);
            
            String planTemplateId = planService.matchPlanTemplate(intent.getContent());
            
            // 找到模板 - 执行模板
            if (planTemplateId != null && !planTemplateId.trim().isEmpty()) {
                log.info("[ActionIntentHandler.handle] 匹配到计划模板，执行: {}, sessionId: {}", planTemplateId, sessionId);
                
                // ✅ 执行计划（异步执行，结果通过 SSE 推送，支持多会话隔离）
                // 如果需要表单输入，会弹出表单（通过 SSE 的 callTool 消息）
                planService.executePlan(planTemplateId, intent.getContent(), userId, sessionId);
                
                return "已启动操作任务，请根据提示完成操作";
            }
            
            // 没有找到模板 - 返回友好提示
            log.warn("[ActionIntentHandler.handle] 未找到合适的计划模板");
            
            String fallbackMessage = "很抱歉，我目前还不支持执行这类任务。您可以：\n" +
                    "1. 查看我支持的功能列表\n" +
                    "2. 联系管理员添加相应的任务模板\n" +
                    "3. 如果只是想了解信息，可以换个问法（例如：XX是什么、XX怎么办理）";
            
            sseService.broadcast(userId, 
                ResponseMessage.text(sseService.generateId(), "assistant", fallbackMessage));
            
            return "未找到合适的计划模板";
            
        } catch (Exception e) {
            log.error("[ActionIntentHandler.handle] 匹配模板失败", e);
            
            // 发送错误消息
            String errorMessage = "抱歉，操作执行过程中出现错误，请稍后重试";
            sseService.broadcast(userId, 
                ResponseMessage.text(sseService.generateId(), "assistant", errorMessage));
            
            return "操作失败: " + e.getMessage();
        }
    }
}

