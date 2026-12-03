package com.example.customs.mail;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 退订入口，必须免登录（收件人在邮件里点链接）。
 * 同时支持 GET 链接点击和 RFC 8058 的 One-Click POST。
 */
@RestController
@RequestMapping("/api/public")
public class UnsubscribeController {

    private final UnsubscribeService unsubscribe;

    public UnsubscribeController(UnsubscribeService unsubscribe) {
        this.unsubscribe = unsubscribe;
    }

    @GetMapping(value = "/unsubscribe", produces = "text/html;charset=UTF-8")
    public String page(@RequestParam String token) {
        boolean ok = unsubscribe.verify(token)
                .map(id -> unsubscribe.unsubscribe(id, "unsubscribe-link"))
                .orElse(false);
        return html(ok);
    }

    @PostMapping(value = "/unsubscribe", produces = "application/json")
    public Map<String, Object> oneClick(@RequestParam String token) {
        boolean ok = unsubscribe.verify(token)
                .map(id -> unsubscribe.unsubscribe(id, "one-click"))
                .orElse(false);
        return Map.of("ok", ok);
    }

    private static String html(boolean ok) {
        String title = ok ? "已退订" : "链接无效";
        String body = ok
                ? "我们不会再向该邮箱发送开发信。若这是误操作，可联系业务员恢复。"
                : "该退订链接已失效或签名不正确，请回复邮件告知我们。";
        return """
                <!doctype html><html lang="zh-CN"><head><meta charset="utf-8">
                <title>%s</title>
                <style>body{font-family:"Microsoft YaHei",system-ui,sans-serif;background:#f5f7fa;margin:0;
                display:flex;align-items:center;justify-content:center;height:100vh;color:#1f2937}
                .card{background:#fff;border:1px solid #e3e8ef;border-radius:10px;padding:36px 44px;max-width:460px;text-align:center}
                h1{font-size:20px;color:#0f2744;margin:0 0 12px}p{color:#4b5b6e;line-height:1.7;margin:0}</style>
                </head><body><div class="card"><h1>%s</h1><p>%s</p></div></body></html>
                """.formatted(title, title, body);
    }
}
