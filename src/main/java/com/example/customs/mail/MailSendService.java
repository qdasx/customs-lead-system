package com.example.customs.mail;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * 消息状态迁移。所有"认领 -> 发送 -> 记结果"的写操作集中在这里，
 * 发送本身（SMTP）不在事务里做，避免长事务把连接池拖死。
 */
@Service
public class MailSendService {

    private static final Logger log = LoggerFactory.getLogger(MailSendService.class);

    private final EmailMessageRepository messages;
    private final MailAttemptRepository attempts;
    private final MailService mailService;

    public MailSendService(EmailMessageRepository messages, MailAttemptRepository attempts, MailService mailService) {
        this.messages = messages;
        this.attempts = attempts;
        this.mailService = mailService;
    }

    /** 认领消息：加行锁，防并发重复发送；命中抑制名单直接判 SUPPRESSED */
    @Transactional
    public boolean claim(Long messageId) {
        EmailMessage m = messages.lockById(messageId).orElse(null);
        if (m == null) return false;
        if (EmailMessage.SENT.equals(m.getStatus())
                || EmailMessage.DEAD.equals(m.getStatus())
                || EmailMessage.SUPPRESSED.equals(m.getStatus())
                || EmailMessage.BOUNCED.equals(m.getStatus())) {
            return false;
        }
        // 5 分钟内仍是 SENDING，认为另一条线程在发，跳过
        if (EmailMessage.SENDING.equals(m.getStatus())
                && m.getLastAttemptAt() != null
                && m.getLastAttemptAt().isAfter(LocalDateTime.now().minusMinutes(5))) {
            return false;
        }
        if (mailService.isSuppressed(m.getEmail())) {
            m.setStatus(EmailMessage.SUPPRESSED);
            m.setLastError("命中全局抑制名单（退订/退信/投诉）");
            m.setUpdatedAt(LocalDateTime.now());
            messages.save(m);
            return false;
        }
        m.setStatus(EmailMessage.SENDING);
        m.setLastAttemptAt(LocalDateTime.now());
        m.setUpdatedAt(LocalDateTime.now());
        messages.save(m);
        return true;
    }

    @Transactional
    public void markSent(Long messageId, String providerMessageId) {
        messages.findById(messageId).ifPresent(m -> {
            m.setStatus(EmailMessage.SENT);
            m.setProviderMessageId(providerMessageId);
            m.setSentAt(LocalDateTime.now());
            m.setUpdatedAt(LocalDateTime.now());
            m.setLastError(null);
            messages.save(m);
            attempts.save(new MailAttempt(messageId, m.getRetryCount() + 1, "OK", null, "已提交服务商"));
        });
    }

    /** 失败：未超上限置 RETRYING 并重新入队；超过上限进 DEAD（等价死信） */
    @Transactional
    public void markFailure(Long messageId, String error, String errorCode) {
        messages.findById(messageId).ifPresent(m -> {
            m.setRetryCount(m.getRetryCount() + 1);
            m.setLastError(truncate(error));
            m.setUpdatedAt(LocalDateTime.now());
            if (m.getRetryCount() >= m.getMaxRetry()) {
                m.setStatus(EmailMessage.DEAD);
                log.warn("消息 {} 超过最大重试次数，进入死信", messageId);
            } else {
                m.setStatus(EmailMessage.RETRYING);
            }
            messages.save(m);
            attempts.save(new MailAttempt(messageId, m.getRetryCount(), "FAIL", errorCode, truncate(error)));
        });
    }

    @Transactional
    public void markBounced(Long messageId, String reason) {
        messages.findById(messageId).ifPresent(m -> {
            m.setStatus(EmailMessage.BOUNCED);
            m.setLastError(truncate(reason));
            m.setUpdatedAt(LocalDateTime.now());
            messages.save(m);
            attempts.save(new MailAttempt(messageId, m.getRetryCount() + 1, "BOUNCE", "550", truncate(reason)));
        });
    }

    /** 放回待发：限速或任务暂停时使用，不算失败次数 */
    @Transactional
    public void release(Long messageId) {
        messages.findById(messageId).ifPresent(m -> {
            if (EmailMessage.SENDING.equals(m.getStatus()) || EmailMessage.RETRYING.equals(m.getStatus())) {
                m.setStatus(EmailMessage.PENDING);
                m.setUpdatedAt(LocalDateTime.now());
                messages.save(m);
            }
        });
    }

    /** 崩溃恢复：SENDING 卡住超过 10 分钟的消息重新排队 */
    @Transactional
    public int recoverStuck() {
        int n = 0;
        for (EmailMessage m : messages.findByStatusOrderByIdAsc(EmailMessage.SENDING,
                org.springframework.data.domain.PageRequest.of(0, 200)).getContent()) {
            if (m.getLastAttemptAt() != null && m.getLastAttemptAt().isBefore(LocalDateTime.now().minusMinutes(10))) {
                m.setStatus(EmailMessage.PENDING);
                m.setUpdatedAt(LocalDateTime.now());
                messages.save(m);
                n++;
            }
        }
        return n;
    }

    private static String truncate(String s) {
        if (s == null) return null;
        return s.length() <= 480 ? s : s.substring(0, 480) + "…";
    }
}
