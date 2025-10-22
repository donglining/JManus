package com.br.common.publisher;

import com.br.common.mq.RocketMQConsumerReadyManager;
import com.br.common.util.JsonUtil;
import com.br.common.vo.ResponseCallTool;
import com.br.common.vo.ResponseMessage;

import org.apache.rocketmq.spring.core.RocketMQTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;


@Component
public class EventPublisher {

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(EventPublisher.class);

    @Autowired
	private RocketMQTemplate rocketMQTemplate;

    public static final String TOPIC = "AURORA-PROXY-EVENT-TOPIC";

	public void sendMessage(String tag, String message) {
        String destination = TOPIC + ":" + tag;
        log.info("🚀 [EventPublisher.sendMessage] 准备发送消息");
        log.info("   📍 Destination: {}", destination);
        log.info("   🏷️  Tag: {}", tag);
        log.info("   📦 Message: {}", message.length() > 200 ? message.substring(0, 200) + "..." : message);
        
        try {
            rocketMQTemplate.convertAndSend(destination, message);
            log.info("✅ [EventPublisher.sendMessage] 消息发送成功: tag={}", tag);
        } catch (Exception e) {
            log.error("❌ [EventPublisher.sendMessage] 消息发送失败: tag={}", tag, e);
            throw e;
        }
	}

    public void publishResponseMessage(String userId,String message) {
        log.info("发送响应消息");
        waitForConsumerReady();  // 等待消费者就绪
        ResponseMessage responseMessage = ResponseMessage.textAssistant(message);
        sendMessage("response-message", JsonUtil.toJsonString(new EventWrapper<>(userId, responseMessage)));
    }

    public void publishResponseMessage(String userId,ResponseMessage responseMessage) {
        log.info("发送响应消息");
        waitForConsumerReady();  // 等待消费者就绪
        sendMessage("response-message", JsonUtil.toJsonString(new EventWrapper<>(userId, responseMessage)));
    }

    public void publishToolCall(String userId, ResponseCallTool callTool) {
        log.info("🔧 发送工具调用消息: toolId={}", callTool.getToolId());
        waitForConsumerReady();  // ⚠️ 关键修复：等待消费者就绪！
        sendMessage("call-tool", JsonUtil.toJsonString(new EventWrapper<>(userId, callTool)));
    }
    
    /**
     * 发送工具调用消息（支持sessionId，用于多会话隔离）
     * @param userId 用户ID
     * @param sessionId 会话ID
     * @param callTool 工具调用信息
     */
    public void publishToolCall(String userId, String sessionId, ResponseCallTool callTool) {
        log.info("🔧 发送工具调用消息: toolId={}, sessionId={}", callTool.getToolId(), sessionId);
        waitForConsumerReady();
        sendMessage("call-tool", JsonUtil.toJsonString(new EventWrapper<>(userId, sessionId, callTool)));
    }

    /**
     * 发送请求消息（带sessionId）
     * @param userId 用户ID
     * @param sessionId 会话ID
     * @param message 消息内容
     */
    public void publishRequestMessage(String userId, String sessionId, String message) {
        log.info("发送请求消息：userId={}, sessionId={}, message={}", userId, sessionId, message);

        waitForConsumerReady();

        sendMessage("request-message", JsonUtil.toJsonString(new EventWrapper<>(userId, sessionId, message)));
    }
    
    /**
     * 发送请求消息（向后兼容，不带sessionId）
     * @deprecated 建议使用 publishRequestMessage(String userId, String sessionId, String message)
     * @param userId 用户ID  
     * @param message 消息内容
     */
    @Deprecated
    public void publishRequestMessage(String userId, String message) {
        publishRequestMessage(userId, userId, message);  // 使用userId作为sessionId
    }

    /**
     * 发送表单提交消息
     * @param userId 用户ID
     * @param planId 计划ID
     * @param formData 表单数据
     */
    public void publishFormSubmit(String userId, String planId, java.util.Map<String, String> formData) {
        log.info("发送表单提交消息: planId={}, userId={}", planId, userId);
        waitForConsumerReady();
        
        com.br.common.vo.FormSubmitRequest formSubmitRequest = 
            new com.br.common.vo.FormSubmitRequest(planId, formData);
        sendMessage("form-submit", JsonUtil.toJsonString(new EventWrapper<>(userId, formSubmitRequest)));
    }

    /**
     * 等待 RocketMQ 消费者就绪
     * 检查所有消费者的就绪状态
     */
    private void waitForConsumerReady() {
        try {
            // 如果消费者已就绪，直接返回
            if (RocketMQConsumerReadyManager.isAllConsumersReady()) {
                return;
            }

            // 如果消费者未就绪，等待最多 10 秒
            log.warn("⚠️ RocketMQ 消费者尚未就绪，等待中...");
            int maxWaitSeconds = 10;
            for (int i = 0; i < maxWaitSeconds; i++) {
                Thread.sleep(1000);
                if (RocketMQConsumerReadyManager.isAllConsumersReady()) {
                    log.info("✅ RocketMQ 消费者已就绪（等待了 {} 秒）", i + 1);
                    return;
                }
            }
            
            log.warn("⚠️ 等待 {} 秒后，RocketMQ 消费者仍未就绪，强制发送消息", maxWaitSeconds);

        } catch (InterruptedException e) {
            log.warn("⚠️ 等待 RocketMQ 消费者就绪时被中断: {}", e.getMessage());
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            log.warn("⚠️ 无法检查 RocketMQ 消费者状态，直接发送消息: {}", e.getMessage());
        }
    }
}

