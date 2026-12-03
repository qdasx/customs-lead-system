package com.example.customs.mail;

import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;

/**
 * SMTP 发信适配。没配账号时进入"模拟发送"模式：
 * 仍然走完整状态机与重试逻辑，只是不真的连 SMTP——本地联调和演示用得上。
 *
 * 关键点：SMTP 接受成功 ≠ 邮件已送达。真正的送达/退信要靠服务商回执或 webhook，
 * 这里只记录"已提交"（SENT），退信由 BOUNCED 状态单独维护。
 */
@Component
public class SmtpMailer {

    private static final Logger log = LoggerFactory.getLogger(SmtpMailer.class);

    private final JavaMailSender mailSender;

    @Value("${spring.mail.username:}")
    private String username;
    @Value("${app.mail.from:}")
    private String from;
    @Value("${app.mail.from-name:Customs}")
    private String fromName;

    public SmtpMailer(JavaMailSender mailSender) {
        this.mailSender = mailSender;
    }

    public boolean configured() {
        return username != null && !username.isBlank();
    }

    /** 返回服务商消息 ID（模拟模式返回 SIMULATED-xxx） */
    public String send(String to, String subject, String html, String unsubscribeUrl) throws Exception {
        if (!configured()) {
            log.info("[模拟发送] to={} subject={}", to, subject);
            return "SIMULATED-" + System.currentTimeMillis();
        }
        MimeMessage message = mailSender.createMimeMessage();
        MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
        String sender = (from == null || from.isBlank()) ? username : from;
        helper.setFrom(sender, fromName);
        helper.setTo(to);
        helper.setSubject(subject);
        helper.setText(html == null ? "" : html, true);
        // 合规：退订入口用标准头，邮箱客户端会自己显示"退订"
        if (unsubscribeUrl != null) {
            message.setHeader("List-Unsubscribe", "<" + unsubscribeUrl + ">");
            message.setHeader("List-Unsubscribe-Post", "List-Unsubscribe=One-Click");
        }
        mailSender.send(message);
        return message.getMessageID();
    }
}
