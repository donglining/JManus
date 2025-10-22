package com.br.proxy.sse.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicLong;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.br.common.vo.ResponseMessage;
import com.br.proxy.sse.vo.ResponseData;

import cn.hutool.core.util.StrUtil;

@Service
public class SseService {
    private static final Map<String, SseEmitter> emitters = new ConcurrentHashMap<>();
    private static final Map<String, ConcurrentLinkedQueue<String>> userSessionsMap = new ConcurrentHashMap<>();

    private final AtomicLong idGenerator = new AtomicLong(0);

    public String generateId() {
        return StrUtil.fillBefore(String.valueOf(idGenerator.getAndIncrement()), '0', 10);
    }

    public SseEmitter getSseEmitter(String sessionId, String userId) {
        System.out.println("sessionId = " + sessionId);
        SseEmitter emitter = emitters.get(sessionId);
        if (emitter != null && sendHeartbeat(emitter)) {
            return emitter;
        }
        return newSseEmitter(sessionId, userId);
    }

    @Scheduled(fixedRate = 30000) // 每30秒发送一次心跳
    public void sendHeartbeat() {
        List<String> deadEmitters = new ArrayList<>();
        emitters.forEach((sessionId, emitter) -> {
            if (!sendHeartbeat(emitter)) {
                System.out.println("sendHeartbeat error: remove emitter: " + sessionId);
                deadEmitters.add(sessionId);
            }
        });
        deadEmitters.forEach(emitters::remove);
        System.out.println("Heartbeat sent. Active emitters: " + emitters.size());
    }

    public boolean sendHeartbeat(SseEmitter emitter) {
        try {
            emitter.send(SseEmitter.event()
                    .id(UUID.randomUUID().toString())
                    .name("heartbeat")
                    .data(new ResponseData<>("heartbeat", "ok")));
            System.out.println("sendHeartbeat ok");
            return true;
        } catch (Throwable e) {
            return false;
        }
    }

    public SseEmitter newSseEmitter(String sessionId,String userId) {
        SseEmitter emitter = new SseEmitter(0L);
        emitters.put(sessionId, emitter);
        userSessionsMap.computeIfAbsent(userId, k -> new ConcurrentLinkedQueue<>()).add(sessionId);
        emitter.onError((e) -> {
            System.out.println("error");
            emitters.remove(sessionId, emitter);
        });
        emitter.onCompletion(() -> {
            System.out.println("completion");
            emitters.remove(sessionId, emitter);
        });
        emitter.onTimeout(() -> {
            System.out.println("timeout");
            emitters.remove(sessionId, emitter);
        });
        // 立即发送连接成功事件，确保SSE连接建立
        try {
            emitter.send(SseEmitter.event()
                    .id(UUID.randomUUID().toString())
                    .name("connected")
                    .data(new ResponseData<>("connected", Map.of("sessionId", sessionId, "userId", userId))));
            System.out.println("SSE connection established for session: " + sessionId);
        }
        catch (Exception e) {
            System.out.println("Failed to send initial SSE event: " + e.getMessage());
            emitters.remove(sessionId);
            throw new RuntimeException("Failed to establish SSE connection", e);
        }

        return emitter;
    }

    public <T> void broadcast(String userId,ResponseData<T> data) {
        Queue<String> sessions = userSessionsMap.get(userId);
        if (sessions == null || sessions.isEmpty()) {
            return;
        }
        List<String> deadEmitters = new ArrayList<>();
        sessions.forEach((sessionId) -> {
            SseEmitter emitter = emitters.get(sessionId);
            if (emitter == null) {
                deadEmitters.add(sessionId);
                return;
            }
            try {
                emitter.send(SseEmitter.event()
                        .id(UUID.randomUUID().toString())
                        .name("chat")
                        .data(data));
            } catch (Throwable e) {
                System.out.println("broadcast error: remove emitter: " + sessionId);
                deadEmitters.add(sessionId);
            }
        });
        sessions.removeAll(deadEmitters);
        deadEmitters.forEach(emitters::remove);
    }

    public void broadcast(String userId,ResponseMessage message) {
        broadcast(userId,ResponseData.message(message));
    }

    /**
     * 向指定 sessionId 推送消息（不广播）
     * @param sessionId 会话ID
     * @param data 响应数据
     * @param <T> 数据类型
     */
    public <T> void sendToSession(String sessionId, ResponseData<T> data) {
        SseEmitter emitter = emitters.get(sessionId);
        if (emitter == null) {
            System.out.println("sendToSession: emitter not found for sessionId: " + sessionId);
            return;
        }
        try {
            emitter.send(SseEmitter.event()
                    .id(UUID.randomUUID().toString())
                    .name("chat")
                    .data(data));
            System.out.println("✅ 消息已推送到 sessionId: " + sessionId);
        } catch (Throwable e) {
            System.out.println("sendToSession error for sessionId: " + sessionId + ", error: " + e.getMessage());
            emitters.remove(sessionId);
        }
    }

    /**
     * 向指定 sessionId 推送消息（不广播）
     * @param sessionId 会话ID
     * @param message 响应消息
     */
    public void sendToSession(String sessionId, ResponseMessage message) {
        sendToSession(sessionId, ResponseData.message(message));
    }
}
