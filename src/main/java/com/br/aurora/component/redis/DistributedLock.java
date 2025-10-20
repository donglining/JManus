package com.br.aurora.component.redis;

import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

/**
 * @describe: redis分布式锁
 */
@Slf4j
@Component
public class DistributedLock {

    @Resource
    private RedissonClient brRedissonClient;

    /**
     * 默认锁时间 30s,防止死锁（如果没拿到锁，会等待）
     */
    public void lock(String lockKey) {
        RLock lock = brRedissonClient.getLock(lockKey);
        lock.lock();
    }

    /**
     * 释放锁
     */
    public void unlock(String lockKey) {
        RLock lock = brRedissonClient.getLock(lockKey);
        lock.unlock();
    }

    /**
     * 手动设置锁时间 ,防止死锁（如果没拿到锁，会等待）
     */
    public void lock(String lockKey, int leaseTime) {
        RLock lock = brRedissonClient.getLock(lockKey);
        lock.lock(leaseTime, TimeUnit.SECONDS);
    }

    public void lock(String lockKey, int leaseTime, TimeUnit unit) {
        RLock lock = brRedissonClient.getLock(lockKey);
        lock.lock(leaseTime, unit);
    }

    /**
     * 尝试获取锁，获取不到直接放弃
     */
    public boolean tryLock(String lockKey) {
        RLock lock = brRedissonClient.getLock(lockKey);
        return lock.tryLock();
    }

    /**
     * 不等待锁，但任务占用一定时常，防止还没执行完，下次又开始执行了(多节点，定时任务，用这个比较方便)
     */
    public boolean tryLock(String lockKey, int leaseTime, TimeUnit unit) {
        return tryLock(lockKey, 0, leaseTime, unit);
    }

    /**
     * 竞争锁
     *
     * @param lockKey
     * @param waitTime  竞争时间
     * @param leaseTime 锁过期时间
     */
    public boolean tryLock(String lockKey, int waitTime, int leaseTime, TimeUnit unit) {
        RLock lock = brRedissonClient.getLock(lockKey);
        try {
            return lock.tryLock(waitTime, leaseTime, unit);
        } catch (Exception e) {
            log.error("tryLock error,lockKey:{},waitTime:{},leaseTime:{},error:", lockKey, waitTime, leaseTime, e);
        }
        return false;
    }
}
