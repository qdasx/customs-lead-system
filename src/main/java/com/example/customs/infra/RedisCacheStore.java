package com.example.customs.infra;

import io.lettuce.core.RedisClient;
import io.lettuce.core.RedisURI;
import io.lettuce.core.api.StatefulRedisConnection;
import io.lettuce.core.api.sync.RedisCommands;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;

/**
 * Redis 实现：多实例部署时用它共享限流计数。
 * 连接是懒建立的，没装 Redis 也不会拖慢启动；运行期连不上会抛异常，由调用方兜底。
 */
@Component
@ConditionalOnProperty(name = "app.cache.type", havingValue = "redis")
public class RedisCacheStore implements CacheStore {

    private static final Logger log = LoggerFactory.getLogger(RedisCacheStore.class);

    @Value("${app.redis.host:127.0.0.1}")
    private String host;
    @Value("${app.redis.port:6379}")
    private int port;
    @Value("${app.redis.password:}")
    private String password;

    private RedisClient client;
    private StatefulRedisConnection<String, String> connection;

    @PostConstruct
    void init() {
        RedisURI.Builder builder = RedisURI.builder().withHost(host).withPort(port).withTimeout(java.time.Duration.ofSeconds(3));
        if (password != null && !password.isBlank()) builder.withPassword(password.toCharArray());
        client = RedisClient.create(builder.build());
        try {
            connection = client.connect();
            connection.sync().ping();
            log.info("Redis 已连接 {}:{}", host, port);
        } catch (Exception e) {
            log.warn("Redis 连接失败（{}:{}）：{}，限流会退化为进程内计数", host, port, e.getMessage());
        }
    }

    @PreDestroy
    void close() {
        if (connection != null) connection.close();
        if (client != null) client.shutdown();
    }

    private RedisCommands<String, String> cmd() {
        if (connection == null) throw new IllegalStateException("Redis 不可用");
        return connection.sync();
    }

    @Override
    public long incr(String key, long ttlSeconds) {
        long v = cmd().incr(key);
        if (v == 1) cmd().expire(key, ttlSeconds);
        return v;
    }

    @Override
    public String get(String key) {
        return cmd().get(key);
    }

    @Override
    public void set(String key, String value, long ttlSeconds) {
        cmd().setex(key, ttlSeconds, value);
    }

    @Override
    public void delete(String key) {
        cmd().del(key);
    }
}
