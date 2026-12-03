package com.example.customs;

import org.springframework.stereotype.Service;

/**
 * 出网代理（curl.exe --proxy）。未启用返回 null（直连）。
 */
@Service
public class AppProxy {

    private final SettingsService settings;

    public AppProxy(SettingsService settings) {
        this.settings = settings;
    }

    /** curl --proxy 参数；null 表示直连。 */
    public String curlArg() {
        if (settings.proxyEnabled() && !settings.proxyHost().isBlank()) {
            return "http://" + settings.proxyHost() + ":" + settings.proxyPort();
        }
        return null;
    }
}