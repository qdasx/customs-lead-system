package com.example.customs.mail;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Outbox 中继 + 实际发送。
 *
 * 两种运行方式：
 *  - app.mq.enabled=false：中继直接从库里取事件、发完标 SENT（本机免装 MQ 也能跑）；
 *  - app.mq.enabled=true ：中继把事件投到 RabbitMQ，由消费者回调 deliver()。
 * 两条路径复用同一套 claim/markSent/markFailure，状态机不会分叉。
 */
@Component
public class MailDispatcher {

    private static final Logger log = LoggerFactory.getLogger(MailDispatcher.class);

    public enum Result { DELIVERED, SKIPPED, RATE_LIMITED, FAILED }

    private final OutboxEventRepository outbox;
    private final EmailMessageRepository messages;
    private final CampaignRepository campaigns;
    private final CampaignTargetRepository targets;
    private final EmailTemplateRepository templates;
    private final MailSendService sendService;
    private final MailService mailService;
    private final MailRateLimiter limiter;
    private final SmtpMailer mailer;
    private final UnsubscribeService unsubscribe;
    private final org.springframework.beans.factory.ObjectProvider<RabbitMailQueue> rabbitProvider;

    @Value("${app.mail.daily-limit:200}")
    private int dailyLimit;

    @Value("${app.mq.enabled:false}")
    private boolean mqEnabled;

    public MailDispatcher(OutboxEventRepository outbox, EmailMessageRepository messages,
                          CampaignRepository campaigns, CampaignTargetRepository targets,
                          EmailTemplateRepository templates, MailSendService sendService,
                          MailService mailService, MailRateLimiter limiter, SmtpMailer mailer,
                          UnsubscribeService unsubscribe,
                          org.springframework.beans.factory.ObjectProvider<RabbitMailQueue> rabbitProvider) {
        this.outbox = outbox;
        this.messages = messages;
        this.campaigns = campaigns;
        this.targets = targets;
        this.templates = templates;
        this.sendService = sendService;
        this.mailService = mailService;
        this.limiter = limiter;
        this.mailer = mailer;
        this.unsubscribe = unsubscribe;
        this.rabbitProvider = rabbitProvider;
    }

    /** 每 4 秒扫一次 Outbox。量小、够稳，比引入调度框架省事。 */
    @Scheduled(fixedDelayString = "${app.mail.relay-interval-ms:4000}", initialDelay = 8000)
    public void relay() {
        List<OutboxEvent> events = outbox.findTop50ByStatusOrderByIdAsc(OutboxEvent.NEW);
        RabbitMailQueue rabbit = rabbitProvider.getIfAvailable();
        for (OutboxEvent event : events) {
            Long messageId = parseId(event.getPayload());
            if (messageId == null) {
                event.setStatus(OutboxEvent.FAILED);
                event.setLastError("payload 无法解析");
                outbox.save(event);
                continue;
            }

            // MQ 模式：只负责投递，真正的发送在消费者线程里
            if (mqEnabled && rabbit != null) {
                if (rabbit.publish(messageId)) {
                    event.setStatus(OutboxEvent.SENT);
                    event.setPublishedAt(LocalDateTime.now());
                } else {
                    event.setAttempts(event.getAttempts() + 1);
                    event.setLastError("投递 MQ 失败");
                    if (event.getAttempts() >= 5) event.setStatus(OutboxEvent.FAILED);
                }
                outbox.save(event);
                continue;
            }

            Result result;
            try {
                result = deliver(messageId);
            } catch (Exception e) {
                log.warn("发送异常 messageId={} err={}", messageId, e.getMessage());
                result = Result.FAILED;
            }
            switch (result) {
                case DELIVERED, SKIPPED -> {
                    event.setStatus(OutboxEvent.SENT);
                    event.setPublishedAt(LocalDateTime.now());
                }
                case RATE_LIMITED -> {
                    // 留到下一轮，别把限速当失败
                }
                case FAILED -> {
                    event.setAttempts(event.getAttempts() + 1);
                    event.setLastError("投递失败");
                    if (event.getAttempts() >= 5) event.setStatus(OutboxEvent.FAILED);
                }
            }
            outbox.save(event);
        }
    }

    /** 真正发一封。任何入口（本地中继 / RabbitMQ 消费者）都走这里。 */
    public Result deliver(Long messageId) {
        if (!sendService.claim(messageId)) return Result.SKIPPED;
        EmailMessage m = messages.findById(messageId).orElse(null);
        if (m == null) return Result.SKIPPED;

        Campaign campaign = campaigns.findById(m.getCampaignId()).orElse(null);
        if (campaign == null || !Campaign.RUNNING.equals(campaign.getStatus())) {
            sendService.release(messageId);
            return Result.SKIPPED;
        }
        if (!limiter.allowGlobal(dailyLimit)) {
            sendService.release(messageId);
            log.debug("全局日发送上限已到，暂停本轮");
            return Result.RATE_LIMITED;
        }
        int perMinute = campaign.getRatePerMinute() == null ? 20 : campaign.getRatePerMinute();
        if (!limiter.allowCampaign(campaign.getId(), perMinute)) {
            sendService.release(messageId);
            return Result.RATE_LIMITED;
        }

        CampaignTarget target = targets.findByCampaignIdAndContactId(campaign.getId(), m.getContactId()).orElse(null);
        EmailTemplate template = templates.findById(campaign.getTemplateId()).orElse(null);
        String html = template == null ? "" : MailService.render(template.getHtmlBody(), targetOr(m, target));
        String subject = m.getSubject() == null ? "Hello" : m.getSubject();
        String link = unsubscribe.link(messageId);

        try {
            String providerId = mailer.send(m.getEmail(), subject, html, link);
            sendService.markSent(messageId, providerId);
            return Result.DELIVERED;
        } catch (Exception e) {
            String code = classify(e);
            log.warn("发送失败 messageId={} email={} code={} err={}", messageId, m.getEmail(), code, e.getMessage());
            sendService.markFailure(messageId, e.getMessage(), code);
            if ("550".equals(code)) {
                // 硬退信：直接拉黑该地址，避免反复打扰
                mailService.suppress(m.getEmail(), Suppression.BOUNCE, "SMTP 550 硬退信");
                sendService.markBounced(messageId, "SMTP 550");
            }
            return Result.FAILED;
        }
    }

    /** 每小时兜一次：SENDING 卡住的消息放回队列 */
    @Scheduled(fixedDelay = 3_600_000, initialDelay = 600_000)
    public void recover() {
        int n = sendService.recoverStuck();
        if (n > 0) log.warn("恢复 {} 条卡在 SENDING 的消息", n);
    }

    private static CampaignTarget targetOr(EmailMessage m, CampaignTarget t) {
        if (t != null) return t;
        CampaignTarget fallback = new CampaignTarget(m.getCampaignId(), m.getContactId(), null, m.getEmail(), null, null);
        return fallback;
    }

    private static String classify(Exception e) {
        String msg = e.getMessage() == null ? "" : e.getMessage();
        if (msg.contains("550")) return "550";
        if (msg.contains("421") || msg.contains("450") || msg.contains("timed out")) return "TEMP";
        if (msg.contains("535") || msg.contains("Authentication")) return "AUTH";
        return "SMTP_ERROR";
    }

    private static Long parseId(String payload) {
        try {
            return Long.parseLong(payload.trim());
        } catch (Exception e) {
            return null;
        }
    }
}
