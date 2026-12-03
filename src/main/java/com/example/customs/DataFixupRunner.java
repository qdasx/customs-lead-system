package com.example.customs;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 启动时补齐历史数据：
 * 早期落库的公司没有 primary_hs 字段，导致 HS 前缀检索失效，这里按 hs_codes 回填一次。
 * 只在真的有脏数据时写库，重复启动不会反复更新。
 */
@Component
public class DataFixupRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DataFixupRunner.class);

    private final TradeCompanyRepository companies;

    public DataFixupRunner(TradeCompanyRepository companies) {
        this.companies = companies;
    }

    @Override
    public void run(ApplicationArguments args) {
        int filled = 0;
        filled += backfill(() -> companies.findByPrimaryHsIsNull(PageRequest.of(0, 500)));
        filled += backfill(() -> companies.findByPrimaryHs("", PageRequest.of(0, 500)));
        if (filled > 0) {
            log.info("已补全 {} 家公司的 primary_hs", filled);
        }
    }

    private int backfill(java.util.function.Supplier<Page<TradeCompany>> supplier) {
        int total = 0;
        while (true) {
            List<TradeCompany> batch = supplier.get().getContent();
            if (batch.isEmpty()) break;
            List<TradeCompany> changed = new ArrayList<>();
            for (TradeCompany c : batch) {
                String hs = LocalTradeService.firstHs(c.getHsCodes());
                if (!hs.isBlank()) {
                    c.setPrimaryHs(hs);
                    changed.add(c);
                }
            }
            if (changed.isEmpty()) break;
            companies.saveAll(changed);
            total += changed.size();
            if (batch.size() < 500) break;
        }
        return total;
    }
}
