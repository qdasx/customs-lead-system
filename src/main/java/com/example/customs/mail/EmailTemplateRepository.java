package com.example.customs.mail;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EmailTemplateRepository extends JpaRepository<EmailTemplate, Long> {

    Page<EmailTemplate> findByDeletedFalseOrderByIdDesc(Pageable pageable);

    java.util.List<EmailTemplate> findByDeletedFalseOrderByIdDesc();
}
