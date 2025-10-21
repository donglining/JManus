package com.br.aurora.component.redis;


import java.util.Date;
import java.util.concurrent.TimeUnit;

public interface RedisClient<K, V> {

    V get(K key);

    void set(String key, String value);

    void setnx(String key, String value, long timeout, TimeUnit unit);

    void setex(String key, String value, long timeout, TimeUnit unit);

    void setnx(String key, String value);

    Boolean del(String key);

    Boolean expire(String key, long timeout, TimeUnit unit);

    Boolean expireat(String key, Date date);

    String hget(String key, String hashKey);

    void hset(String key, String hashKey, String value);
}
