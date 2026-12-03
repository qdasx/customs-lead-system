package com.example.customs;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.function.Supplier;

/**
 * 进程内查询缓存（Caffeine）。
 * 只缓存"读多写少、允许 60 秒内不一致"的结果：公司画像、资产统计。
 * 单机部署、无跨进程共享需求，因此不引入 Redis——面试可以讲这个取舍。
 */
@Component
public class QueryCache {

    private final Cache<String, Object> cache = Caffeine.newBuilder()
            .maximumSize(1_000)
            .expireAfterWrite(Duration.ofSeconds(60))
            .build();

    @SuppressWarnings("unchecked")
    public <T> T get(String key, Supplier<T> loader) {
        return (T) cache.get(key, k -> loader.get());
    }

    public void evict(String key) {
        cache.invalidate(key);
    }

    public void evictAll() {
        cache.invalidateAll();
    }
}
