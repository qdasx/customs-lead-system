package com.example.customs;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/settings")
public class SettingsController {

    private final SettingsService settings;
    private final LocalTradeService local;

    public SettingsController(SettingsService settings, LocalTradeService local) {
        this.settings = settings;
        this.local = local;
    }

    @GetMapping("/importyeti")
    public Map<String, String> importyeti() {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("apiKey", settings.importyetiApiKey());
        return m;
    }

    @PostMapping("/importyeti")
    public Map<String, String> saveImportyeti(@RequestBody Map<String, String> body) {
        settings.saveImportyeti(body.get("apiKey"));
        return importyeti();
    }

    /** 测试 ImportYeti 官方 Key */
    @PostMapping("/importyeti/test")
    public Map<String, Object> testImportyeti(@RequestBody(required = false) Map<String, String> body) {
        String key = body == null ? null : body.get("key");
        if (key == null || key.isBlank()) key = settings.importyetiApiKey();
        ImportYetiApiService svc = new ImportYetiApiService(settings, new AppProxy(settings));
        return svc.test(key);
    }

    @GetMapping("/proxy")
    public Map<String, Object> proxy() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("enabled", settings.proxyEnabled());
        m.put("host", settings.proxyHost());
        m.put("port", settings.proxyPort());
        return m;
    }

    @PostMapping("/proxy")
    public Map<String, Object> saveProxy(@RequestBody Map<String, String> body) {
        if (body.containsKey("enabled")) settings.set("proxy.enabled", String.valueOf(body.get("enabled")).toLowerCase());
        if (body.containsKey("host")) settings.set("proxy.host", String.valueOf(body.get("host")));
        if (body.containsKey("port")) settings.set("proxy.port", String.valueOf(body.get("port")));
        return proxy();
    }

    @GetMapping("/status")
    public Map<String, Object> status() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("companies", local.companyCount());
        m.put("bols", local.bolCount());
        m.put("officialKeyConfigured", local.hasOfficialKey());
        return m;
    }

    static ResponseEntity<?> bad(String msg) {
        return ResponseEntity.badRequest().body(Map.of("message", msg));
    }
}