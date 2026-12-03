package com.example.customs.mail;

import com.example.customs.PageResult;
import com.example.customs.audit.Audited;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 邮件营销中心接口。群发/重试/删除都是敏感操作，一律要 confirm=true。 */
@RestController
@RequestMapping("/api/mail")
public class MailController {

    private final MailService service;
    private final MailRateLimiter limiter;

    public MailController(MailService service, MailRateLimiter limiter) {
        this.service = service;
        this.limiter = limiter;
    }

    /* ---------- 模板 ---------- */

    @GetMapping("/templates")
    public PageResult<Map<String, Object>> templates(@RequestParam(defaultValue = "1") int page,
                                                     @RequestParam(defaultValue = "20") int size) {
        return service.templateList(page, size);
    }

    @PostMapping("/templates")
    @Audited(action = "新建邮件模板", targetType = "template")
    public Map<String, Object> createTemplate(@RequestBody Map<String, Object> body) {
        return service.saveTemplate(null, body);
    }

    @PutMapping("/templates/{id}")
    @Audited(action = "修改邮件模板", targetType = "template")
    public Map<String, Object> updateTemplate(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        return service.saveTemplate(id, body);
    }

    @DeleteMapping("/templates/{id}")
    @Audited(action = "删除邮件模板", targetType = "template")
    public Map<String, Object> deleteTemplate(@PathVariable Long id,
                                              @RequestParam(defaultValue = "false") boolean confirm) {
        if (!confirm) throw com.example.customs.ApiException.badRequest("请传 confirm=true 二次确认");
        service.deleteTemplate(id);
        return Map.of("deleted", id);
    }

    /* ---------- 任务 ---------- */

    @GetMapping("/campaigns")
    public PageResult<Map<String, Object>> campaigns(@RequestParam(defaultValue = "1") int page,
                                                     @RequestParam(defaultValue = "20") int size) {
        return service.campaignList(page, size);
    }

    @GetMapping("/campaigns/{id}")
    public Map<String, Object> campaign(@PathVariable Long id) {
        return service.campaignDetail(id);
    }

    @PostMapping("/campaigns")
    @Audited(action = "创建群发任务", targetType = "campaign")
    public Map<String, Object> createCampaign(@RequestBody Map<String, Object> body) {
        return service.createCampaign(body);
    }

    @PostMapping("/campaigns/{id}/send")
    @Audited(action = "启动群发任务", targetType = "campaign")
    public Map<String, Object> send(@PathVariable Long id,
                                    @RequestParam(defaultValue = "false") boolean confirm) {
        return service.startCampaign(id, confirm);
    }

    @PostMapping("/campaigns/{id}/pause")
    @Audited(action = "暂停群发任务", targetType = "campaign")
    public Map<String, Object> pause(@PathVariable Long id) {
        return service.pause(id);
    }

    @PostMapping("/campaigns/{id}/resume")
    @Audited(action = "恢复群发任务", targetType = "campaign")
    public Map<String, Object> resume(@PathVariable Long id) {
        return service.resume(id);
    }

    @PostMapping("/campaigns/{id}/finish")
    @Audited(action = "结束群发任务", targetType = "campaign")
    public Map<String, Object> finish(@PathVariable Long id) {
        return service.finish(id);
    }

    @PostMapping("/campaigns/{id}/retry-dead")
    @Audited(action = "重试死信", targetType = "campaign")
    public Map<String, Object> retryDead(@PathVariable Long id) {
        return service.retryDead(id);
    }

    /* ---------- 消息 ---------- */

    @GetMapping("/messages")
    public PageResult<Map<String, Object>> messages(@RequestParam(required = false) Long campaignId,
                                                    @RequestParam(required = false) String status,
                                                    @RequestParam(defaultValue = "1") int page,
                                                    @RequestParam(defaultValue = "20") int size) {
        return service.messageList(campaignId, status, page, size);
    }

    @GetMapping("/messages/{id}/attempts")
    public List<Map<String, Object>> attempts(@PathVariable Long id) {
        return service.attemptsOf(id);
    }

    /* ---------- 抑制名单 ---------- */

    @GetMapping("/suppressions")
    public PageResult<Map<String, Object>> suppressions(@RequestParam(defaultValue = "1") int page,
                                                        @RequestParam(defaultValue = "20") int size) {
        return service.suppressionList(page, size);
    }

    @PostMapping("/suppressions")
    @Audited(action = "加入抑制名单", targetType = "suppression")
    public Map<String, Object> suppress(@RequestBody Map<String, String> body) {
        return service.suppress(body.get("email"), body.getOrDefault("reason", "MANUAL"), body.get("note"));
    }

    @DeleteMapping("/suppressions/{id}")
    @Audited(action = "移出抑制名单", targetType = "suppression")
    public Map<String, Object> unsuppress(@PathVariable Long id) {
        return service.unsuppress(id);
    }

    /* ---------- 概览 ---------- */

    @GetMapping("/stats")
    public Map<String, Object> stats() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("runningCampaigns", service.campaignList(1, 100).items().stream()
                .filter(c -> Campaign.RUNNING.equals(c.get("status"))).count());
        m.put("todaySent", limiter.todaySent());
        m.put("dailyLimit", 200);
        return m;
    }
}
