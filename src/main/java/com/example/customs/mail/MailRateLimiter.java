package com.example.customs.mail;

import com.example.customs.infra.CacheStore;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * 发送限速：
 *  - 每任务每分钟上限（rate_per_minute），防止突发把服务商配额打满；
 *  - 全局每日上限（app.mail.daily-limit）；
 *  - 计数器走 CacheStore，单机是内存、多实例是 Redis。
 * 注意：这只是"我们的"窗口，服务商侧的配额仍需按运营商政策留余量。
 */
@Component
public class MailRateLimiter {

    private static final DateTimeFormatter MINUTE = DateTimeFormatter.ofPattern("yyyyMMddHHmm");

    private final CacheStore cache;

    public MailRateLimiter(CacheStore cache) {
        this.cache = cache;
    }

    public boolean allowCampaign(Long campaignId, int perMinute) {
        String key = "mail:rate:" + campaignId + ":" + LocalDateTime.now().format(MINUTE);
        return cache.tryAcquire(key, Math.max(perMinute, 1), 120);
    }

    public boolean allowGlobal(int dailyLimit) {
        String key = "mail:day:" + LocalDate.now();
        return cache.tryAcquire(key, Math.max(dailyLimit, 1), 26 * 3600L);
    }

    public long todaySent() {
        String v = cache.get("mail:day:" + LocalDate.now());
        return v == null ? 0 : Long.parseLong(v);
    }
}
