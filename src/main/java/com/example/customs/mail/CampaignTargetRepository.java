package com.example.customs.mail;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CampaignTargetRepository extends JpaRepository<CampaignTarget, Long> {

    List<CampaignTarget> findByCampaignId(Long campaignId);

    long countByCampaignId(Long campaignId);

    boolean existsByCampaignIdAndContactId(Long campaignId, Long contactId);

    java.util.Optional<CampaignTarget> findByCampaignIdAndContactId(Long campaignId, Long contactId);
}
