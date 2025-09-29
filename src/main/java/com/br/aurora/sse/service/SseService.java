package com.br.aurora.sse.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.br.aurora.common.vo.ResponseData;
import com.br.aurora.common.vo.ResponseMessage;

import cn.hutool.core.util.StrUtil;

@Service
public class SseService {
    private static final Map<String, SseEmitter> emitters = new ConcurrentHashMap<>();

    private final AtomicLong idGenerator = new AtomicLong(0);

    public String generateId() {
        return StrUtil.fillBefore(String.valueOf(idGenerator.getAndIncrement()), '0', 10);
    }

    public SseEmitter getSseEmitter(String sessionId) {
        System.out.println("sessionId = " + sessionId);
        SseEmitter emitter = emitters.get(sessionId);
        if (emitter != null && sendHeartbeat(emitter)) {
            return emitter;
        }
        return newSseEmitter(sessionId);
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

    public SseEmitter newSseEmitter(String sessionId) {
        SseEmitter emitter = new SseEmitter(0L);
        emitters.put(sessionId, emitter);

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
        return emitter;
    }


    public <T> void broadcast(ResponseData<T> data) {
        List<String> deadEmitters = new ArrayList<>();
        emitters.forEach((sessionId, emitter) -> {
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
        deadEmitters.forEach(emitters::remove);
    }

    public void broadcast(ResponseMessage message) {
        broadcast(ResponseData.message(message));
    }
}
