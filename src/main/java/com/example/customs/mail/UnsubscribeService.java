package com.example.customs.mail;

import com.example.customs.customer.Contact;
import com.example.customs.customer.ContactRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.Optional;

/**
 * 退订链接：token = 消息ID + "." + HMAC(消息ID)。
 * 用签名而不是可猜测的自增 ID，避免别人遍历退订别人的邮箱（GDPR 下这是硬要求）。
 */
@Service
public class UnsubscribeService {

    private static final Logger log = LoggerFactory.getLogger(UnsubscribeService.class);

    private final EmailMessageRepository messages;
    private final ContactRepository contacts;
    private final MailService mailService;
    private final MailSendService sendService;

    @Value("${app.mail.unsubscribe-secret:please-change-this-secret}")
    private String secret;

    @Value("${app.public-base-url:http://localhost:8081}")
    private String baseUrl;

    public UnsubscribeService(EmailMessageRepository messages, ContactRepository contacts,
                              MailService mailService, MailSendService sendService) {
        this.messages = messages;
        this.contacts = contacts;
        this.mailService = mailService;
        this.sendService = sendService;
    }

    public String link(Long messageId) {
        String token = messageId + "." + sign(String.valueOf(messageId));
        return baseUrl + "/api/public/unsubscribe?token=" + token;
    }

    public Optional<Long> verify(String token) {
        if (token == null) return Optional.empty();
        int dot = token.indexOf('.');
        if (dot <= 0) return Optional.empty();
        String id = token.substring(0, dot);
        String sig = token.substring(dot + 1);
        if (!sign(id).equalsIgnoreCase(sig)) return Optional.empty();
        try {
            return Optional.of(Long.parseLong(id));
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    /** 退订：进抑制名单 + 联系人订阅置 false；已发的消息状态不回改（历史事实） */
    @Transactional
    public boolean unsubscribe(Long messageId, String source) {
        EmailMessage m = messages.findById(messageId).orElse(null);
        if (m == null) return false;
        mailService.suppress(m.getEmail(), Suppression.UNSUBSCRIBE, source);
        if (m.getContactId() != null) {
            contacts.findByIdAndDeletedFalse(m.getContactId()).ifPresent(ct -> {
                Contact c = ct;
                c.setSubscribed(false);
                contacts.save(c);
            });
        }
        log.info("退订成功 messageId={} email={}", messageId, m.getEmail());
        return true;
    }

    public void markBounced(Long messageId, String reason) {
        sendService.markBounced(messageId, reason);
    }

    private String sign(String value) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("退订签名失败", e);
        }
    }
}
