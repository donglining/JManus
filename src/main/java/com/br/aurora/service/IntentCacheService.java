package com.br.aurora.service;

import com.br.aurora.service.IntentParserService.Intent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 意图缓存服务
 * 使用 ConcurrentHashMap 实现简单缓存，减少重复的 AI 调用
 * 参考 Jmanus 的 McpCacheManager
 */
@Slf4j
@Service
public class IntentCacheService {

    // 意图缓存：key=用户消息的hash, value=缓存条目
    private final Map<String, CacheEntry> intentCache = new ConcurrentHashMap<>();
    
    // 缓存统计
    private final AtomicLong hitCount = new AtomicLong(0);
    private final AtomicLong missCount = new AtomicLong(0);
    
    // 缓存配置
    private static final int MAX_CACHE_SIZE = 10000;
    private static final long EXPIRE_TIME_MS = 5 * 60 * 1000; // 5分钟

    public IntentCacheService() {
        log.info("✅ Intent cache initialized: maxSize={}, expireTime=5min", MAX_CACHE_SIZE);
        
        // 启动清理线程
        startCleanupThread();
    }

    /**
     * 获取缓存的意图解析结果
     */
    public List<Intent> getIntents(String message) {
        String cacheKey = generateCacheKey(message);
        CacheEntry entry = intentCache.get(cacheKey);
        
        if (entry != null && !entry.isExpired()) {
            hitCount.incrementAndGet();
            log.info("🎯 [IntentCache] 命中缓存: {}", message.substring(0, Math.min(50, message.length())));
            return entry.intents;
        }
        
        missCount.incrementAndGet();
        return null;
    }

    /**
     * 缓存意图解析结果
     */
    public void putIntents(String message, List<Intent> intents) {
        // 检查缓存大小
        if (intentCache.size() >= MAX_CACHE_SIZE) {
            // 简单的LRU：清除所有缓存（生产环境应该实现更好的策略）
            log.warn("⚠️ [IntentCache] 缓存已满，清空缓存");
            intentCache.clear();
        }
        
        String cacheKey = generateCacheKey(message);
        intentCache.put(cacheKey, new CacheEntry(intents));
        log.debug("💾 [IntentCache] 缓存意图结果: {}", message.substring(0, Math.min(50, message.length())));
    }

    /**
     * 生成缓存键
     */
    private String generateCacheKey(String message) {
        // 使用消息的 hash 作为缓存键
        return String.valueOf(message.hashCode());
    }

    /**
     * 获取缓存统计信息
     */
    public CacheStats getStats() {
        long hits = hitCount.get();
        long misses = missCount.get();
        long total = hits + misses;
        double hitRate = total > 0 ? (double) hits / total : 0;
        
        return new CacheStats(hits, misses, hitRate, intentCache.size());
    }

    /**
     * 清空缓存
     */
    public void clear() {
        intentCache.clear();
        hitCount.set(0);
        missCount.set(0);
        log.info("🧹 [IntentCache] 缓存已清空");
    }

    /**
     * 启动定期清理过期缓存的线程
     */
    private void startCleanupThread() {
        Thread cleanupThread = new Thread(() -> {
            while (true) {
                try {
                    Thread.sleep(60000); // 每分钟清理一次
                    cleanupExpiredEntries();
                } catch (InterruptedException e) {
                    log.warn("缓存清理线程被中断", e);
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        }, "intent-cache-cleanup");
        cleanupThread.setDaemon(true);
        cleanupThread.start();
    }

    /**
     * 清理过期的缓存条目
     */
    private void cleanupExpiredEntries() {
        int removedCount = 0;
        for (Map.Entry<String, CacheEntry> entry : intentCache.entrySet()) {
            if (entry.getValue().isExpired()) {
                intentCache.remove(entry.getKey());
                removedCount++;
            }
        }
        if (removedCount > 0) {
            log.debug("🧹 [IntentCache] 清理了 {} 个过期缓存条目", removedCount);
        }
    }

    /**
     * 缓存条目
     */
    private static class CacheEntry {
        final List<Intent> intents;
        final long createTime;

        CacheEntry(List<Intent> intents) {
            this.intents = intents;
            this.createTime = System.currentTimeMillis();
        }

        boolean isExpired() {
            return System.currentTimeMillis() - createTime > EXPIRE_TIME_MS;
        }
    }

    /**
     * 缓存统计信息
     */
    public record CacheStats(
        long hitCount,
        long missCount,
        double hitRate,
        long size
    ) {}
}

