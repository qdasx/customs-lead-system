package com.example.customs.mail;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface MailAttemptRepository extends JpaRepository<MailAttempt, Long> {

    List<MailAttempt> findByMessageIdOrderByIdDesc(Long messageId);
}
