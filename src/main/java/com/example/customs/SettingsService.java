package com.example.customs;

import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class SettingsService {

    private final SettingsRepository repository;

    @Value("${app.proxy.enabled:false}")
    private String defEnabled;
    @Value("${app.proxy.host:}")
    private String defHost;
    @Value("${app.proxy.port:10809}")
    private int defPort;
    @Value("${app.api.token:}")
    private String defToken;
    @Value("${app.seed.daily-limit:450}")
    private int defSeedLimit;

    private final Map<String, String> cache = new ConcurrentHashMap<>();

    public SettingsService(SettingsRepository repository) {
        this.repository = repository;
    }

    @PostConstruct
    public void init() {
        for (Setting s : repository.findAll()) {
            cache.put(s.getKey(), s.getValue());
        }
    }

    public String get(String key, String fallback) {
        String v = cache.get(key);
        return v == null || v.isBlank() ? fallback : v;
    }

    public void set(String key, String value) {
        if (value == null) value = "";
        repository.save(new Setting(key, value));
        cache.put(key, value);
    }

    /* ---------- ImportYeti 官方 API（播种源） ---------- */

    public String importyetiApiKey() {
        return get("importyeti.apiKey", "");
    }

    public void saveImportyeti(String key) {
        if (key != null) set("importyeti.apiKey", key.trim());
    }

    /* ---------- 出网代理 ---------- */

    public boolean proxyEnabled() {
        return "true".equalsIgnoreCase(get("proxy.enabled", defEnabled));
    }

    public String proxyHost() {
        return get("proxy.host", defHost).trim();
    }

    public int proxyPort() {
        try {
            return Integer.parseInt(get("proxy.port", String.valueOf(defPort)).trim());
        } catch (Exception e) {
            return defPort;
        }
    }

    /* ---------- 接口令牌 ---------- */

    /** 采集/设置类接口令牌；留空表示不校验（仅限本地开发）。 */
    public String apiToken() {
        return get("app.api.token", defToken);
    }

    /* ---------- 采集配额 ---------- */

    public int seedDailyLimit() {
        return defSeedLimit <= 0 ? 450 : defSeedLimit;
    }

    /**
     * 申请一次采集额度：按天计数，超过上限返回 false。
     * 公开源是 500 次/日/IP 的硬限制，超了会把 IP 打进黑名单，所以入口先卡住。
     */
    public synchronized boolean acquireSeedSlot() {
        String key = "seed.count." + LocalDate.now();
        int used;
        try {
            used = Integer.parseInt(get(key, "0").trim());
        } catch (Exception e) {
            used = 0;
        }
        if (used >= seedDailyLimit()) return false;
        set(key, String.valueOf(used + 1));
        set("seed.lastAt", LocalDateTime.now().toString());
        return true;
    }

    public String lastSeedAt() {
        return get("seed.lastAt", "");
    }
}