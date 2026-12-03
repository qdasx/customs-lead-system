package com.example.customs.infra;

/**
 * 计数/限流的最小抽象。
 * memory：单机 ConcurrentHashMap；redis：多实例共享（app.cache.type=redis 时启用）。
 * 只保留本项目需要的四个动作，不引 Spring Cache 是因为这里要的是"按窗口计数"而不是 KV 缓存。
 */
public interface CacheStore {

    long incr(String key, long ttlSeconds);

    String get(String key);

    void set(String key, String value, long ttlSeconds);

    void delete(String key);

    /** 固定窗口限流：window 秒内最多 limit 次 */
    default boolean tryAcquire(String key, int limit, long windowSeconds) {
        long n = incr(key, windowSeconds);
        return n <= limit;
    }
}
