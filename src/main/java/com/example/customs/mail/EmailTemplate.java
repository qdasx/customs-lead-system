package com.example.customs.mail;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/** 邮件模板：主题 + HTML 正文，支持 {{name}} {{company}} 这类占位符 */
@Entity
@Table(name = "email_template", indexes = {
        @Index(name = "idx_template_name", columnList = "name")
})
@Getter
@Setter
@NoArgsConstructor
public class EmailTemplate {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(length = 100, nullable = false)
    private String name;

    @Column(length = 300, nullable = false)
    private String subject;

    @Column(name = "html_body", length = 20000)
    private String htmlBody;

    @Column(name = "text_body", length = 10000)
    private String textBody;

    @Column(name = "owner_id")
    private Long ownerId;

    private boolean deleted = false;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
