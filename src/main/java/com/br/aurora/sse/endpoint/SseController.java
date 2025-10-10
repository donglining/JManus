package com.br.aurora.sse.endpoint;

import java.util.HashMap;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.alibaba.cloud.ai.manus.tool.UserInteractionTool;
import com.br.aurora.common.vo.ResponseCallTool;
import com.br.aurora.common.vo.ResponseData;
import com.br.aurora.common.vo.ResponseMessage;
import com.br.aurora.sse.service.SseService;

@RestController
@RequestMapping("/api/v1")
public class SseController {

    @Autowired
    private SseService sseService;

    @GetMapping("/sse")
    @CrossOrigin(origins = "*")
    public SseEmitter handleSse(String sessionId) {
        return sseService.getSseEmitter(sessionId);
    }

    @PostMapping("/sendMessage")
    @CrossOrigin(origins = "*")
    public void sendMessage(@RequestBody String message) {
        System.out.println("message: " + message);
        sseService.broadcast(ResponseMessage.text(sseService.generateId(), "user", message));
        sseService.broadcast(ResponseMessage.text(sseService.generateId(), "assistant", message));
    }

    @PostMapping("/callTool")
    @CrossOrigin(origins = "*")
    public void callTool(@RequestBody String toolId) {
        System.out.println("toolId: " + toolId);
        Map<String, Object> parameters = new HashMap<>();
        parameters.put("name", "testName");
        sseService.broadcast(ResponseMessage.text(sseService.generateId(), "assistant", "调用工具中..."));
        sseService.broadcast(ResponseData.callTool(new ResponseCallTool(toolId, parameters)));
    }


    @PostMapping("/callToolResult")
    @CrossOrigin(origins = "*")
    public void callToolResult(@RequestBody String result) {
        if (UserInteractionTool.resultFuture != null) {
            UserInteractionTool.resultFuture.complete(result);
        }
        sseService.broadcast(ResponseMessage.text(sseService.generateId(), "assistant", "调用工具完成"));
    }

}
