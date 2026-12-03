package com.example.customs;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.List;

/**
 * 增量刷新：每周一把"线索库里还在跟的公司"重新播一次种，只补新提单。
 * 用 @Scheduled 而不是消息队列——单机、低频、失败了下次再来，够用且好维护。
 */
@Component
@ConditionalOnProperty(name = "app.refresh.enabled", havingValue = "true", matchIfMissing = true)
public class RefreshJob {

    private static final Logger log = LoggerFactory.getLogger(RefreshJob.class);

    private final LeadRepository leads;
    private final KirchnerSource kirchner;
    private final LocalTradeService local;
    private final SettingsService settings;

    @Value("${app.refresh.max-per-run:5}")
    private int maxPerRun;

    public RefreshJob(LeadRepository leads, KirchnerSource kirchner,
                      LocalTradeService local, SettingsService settings) {
        this.leads = leads;
        this.kirchner = kirchner;
        this.local = local;
        this.settings = settings;
    }

    @Scheduled(cron = "0 0 3 * * MON")
    public void refreshTrackedCompanies() {
        List<Lead> tracked = leads.findByStatusNot(Lead.CLOSED);
        if (tracked.isEmpty()) return;

        int year = LocalDate.now().getYear();
        int done = 0;
        for (Lead lead : tracked) {
            if (done >= maxPerRun) break;
            String name = lead.getCompanyName();
            if (name == null || name.isBlank()) continue;
            if (!settings.acquireSeedSlot()) {
                log.warn("今日采集配额已用完，本轮刷新提前结束");
                break;
            }
            try {
                kirchner.ingestCompany(name, year - 2, year, local);
                done++;
            } catch (Exception e) {
                log.warn("刷新公司失败 name={} err={}", name, e.getMessage());
            }
        }
        log.info("定时刷新完成，处理 {} 家公司", done);
    }
}
