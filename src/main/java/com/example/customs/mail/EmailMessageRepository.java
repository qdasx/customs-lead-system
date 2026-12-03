package com.example.customs.mail;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface EmailMessageRepository extends JpaRepository<EmailMessage, Long> {

    Page<EmailMessage> findByCampaignIdOrderByIdAsc(Long campaignId, Pageable pageable);

    Page<EmailMessage> findByStatusOrderByIdAsc(String status, Pageable pageable);

    long countByCampaignIdAndStatus(Long campaignId, String status);

    long countByStatus(String status);

    long countByCampaignId(Long campaignId);

    List<EmailMessage> findByCampaignIdAndStatusIn(Long campaignId, List<String> statuses);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select m from EmailMessage m where m.id = :id")
    Optional<EmailMessage> lockById(@Param("id") Long id);

    Optional<EmailMessage> findByCampaignIdAndContactId(Long campaignId, Long contactId);
}
