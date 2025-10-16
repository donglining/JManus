package com.br.common.publisher;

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
        log.info("发送消息：{}, {}", tag, message);
		rocketMQTemplate.convertAndSend(TOPIC+":"+tag, message);
	}

    public void publishResponseMessage(String userId,String message) {
        ResponseMessage responseMessage = ResponseMessage.textAssistant(message);
        sendMessage("response-message", JsonUtil.toJsonString(new EventWrapper<>(userId, responseMessage)));
    }

    public void publishResponseMessage(String userId,ResponseMessage responseMessage) {
        sendMessage("response-message", JsonUtil.toJsonString(new EventWrapper<>(userId, responseMessage)));
    }

    public void publishToolCall(String userId, ResponseCallTool callTool) {
        sendMessage("call-tool", JsonUtil.toJsonString(new EventWrapper<>(userId, callTool)));
    }

    public void publishRequestMessage(String userId, String message) {
        log.info("发送请求消息：{}", message);
        sendMessage("request-message", JsonUtil.toJsonString(new EventWrapper<>(userId, message)));
    }

}
