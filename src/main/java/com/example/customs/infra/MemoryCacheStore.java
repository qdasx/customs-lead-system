package com.example.customs.infra;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** 默认实现：进程内带过期时间的计数器，重启即清零（限流计数不需要持久化）。 */
@Component
@ConditionalOnProperty(name = "app.cache.type", havingValue = "memory", matchIfMissing = true)
public class MemoryCacheStore implements CacheStore {

    private record Entry(String value, long expireAt) {
    }

    private final Map<String, Entry> store = new ConcurrentHashMap<>();

    @Override
    public long incr(String key, long ttlSeconds) {
        long now = System.currentTimeMillis();
        Entry updated = store.compute(key, (k, old) -> {
            if (old == null || old.expireAt() <= now) {
                return new Entry("1", now + ttlSeconds * 1000);
            }
            long v = parse(old.value()) + 1;
            return new Entry(String.valueOf(v), old.expireAt());
        });
        return parse(updated.value());
    }

    @Override
    public String get(String key) {
        Entry e = store.get(key);
        if (e == null) return null;
        if (e.expireAt() <= System.currentTimeMillis()) {
            store.remove(key);
            return null;
        }
        return e.value();
    }

    @Override
    public void set(String key, String value, long ttlSeconds) {
        store.put(key, new Entry(value, System.currentTimeMillis() + ttlSeconds * 1000));
    }

    @Override
    public void delete(String key) {
        store.remove(key);
    }

    private static long parse(String v) {
        try {
            return Long.parseLong(v);
        } catch (Exception e) {
            return 0;
        }
    }
}
