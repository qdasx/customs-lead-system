package com.example.customs.dashboard;

import com.example.customs.LeadRepository;
import com.example.customs.customer.ContactRepository;
import com.example.customs.customer.Customer;
import com.example.customs.customer.CustomerRepository;
import com.example.customs.customer.FollowUp;
import com.example.customs.customer.FollowUpRepository;
import com.example.customs.mail.Campaign;
import com.example.customs.mail.CampaignRepository;
import com.example.customs.mail.EmailMessage;
import com.example.customs.mail.EmailMessageRepository;
import com.example.customs.mail.SuppressionRepository;
import com.example.customs.security.CurrentUser;
import com.example.customs.security.UserContext;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 数据分析中心：统一口径的漏斗。
 * 口径写死在这里，避免不同页面各算一套：
 *   客户数 -> 有邮箱的客户 -> 已发信 -> 已送达 -> 有回复（人工标记）
 */
@RestController
@RequestMapping("/api/dashboard")
public class DashboardController {

    private final CustomerRepository customers;
    private final ContactRepository contacts;
    private final LeadRepository leads;
    private final EmailMessageRepository messages;
    private final CampaignRepository campaigns;
    private final SuppressionRepository suppressions;
    private final FollowUpRepository followUps;

    public DashboardController(CustomerRepository customers, ContactRepository contacts, LeadRepository leads,
                               EmailMessageRepository messages, CampaignRepository campaigns,
                               SuppressionRepository suppressions, FollowUpRepository followUps) {
        this.customers = customers;
        this.contacts = contacts;
        this.leads = leads;
        this.messages = messages;
        this.campaigns = campaigns;
        this.suppressions = suppressions;
        this.followUps = followUps;
    }

    @GetMapping("/overview")
    public Map<String, Object> overview() {
        CurrentUser me = UserContext.get();
        boolean all = me == null || me.canSeeAllData();

        long customerCount = all ? customers.countByDeletedFalse() : customers.countByOwnerIdAndDeletedFalse(me.id());
        long contactCount = contacts.count();

        Map<String, Object> m = new LinkedHashMap<>();
        m.put("customers", customerCount);
        m.put("contacts", contactCount);
        m.put("leads", leads.count());
        m.put("suppressions", suppressions.count());
        m.put("runningCampaigns", campaigns.countByStatus(Campaign.RUNNING));
        m.put("sent", messages.countByStatus(EmailMessage.SENT));
        m.put("pending", messages.countByStatus(EmailMessage.PENDING));
        m.put("dead", messages.countByStatus(EmailMessage.DEAD));
        m.put("bounced", messages.countByStatus(EmailMessage.BOUNCED));
        m.put("suppressedMessages", messages.countByStatus(EmailMessage.SUPPRESSED));
        return m;
    }

    /** 漏斗：客户 -> 有联系人 -> 已发信 -> 已送达 -> 有回复（以跟进记录里 type=EMAIL 且客户状态推进为准） */
    @GetMapping("/funnel")
    public Map<String, Object> funnel() {
        long customersAll = customers.countByDeletedFalse();
        long withContact = 0;
        for (Customer c : customers.findAll()) {
            if (c.isDeleted()) continue;
            if (contacts.countByCustomerIdAndDeletedFalse(c.getId()) > 0) withContact++;
        }
        long sent = messages.findAll().stream().filter(x -> EmailMessage.SENT.equals(x.getStatus())).count();
        long replied = 0;
        List<FollowUp> all = followUps.findAll();
        replied = all.stream().map(FollowUp::getCustomerId).distinct().count();

        Map<String, Object> m = new LinkedHashMap<>();
        List<Map<String, Object>> steps = new ArrayList<>();
        steps.add(step("客户", customersAll));
        steps.add(step("有联系人", withContact));
        steps.add(step("已发信", sent));
        steps.add(step("有跟进", replied));
        m.put("steps", steps);
        return m;
    }

    /** 团队排行：按负责人统计客户数（团队协作中心的简单视图） */
    @GetMapping("/team")
    public List<Map<String, Object>> team() {
        Map<String, Long> byOwner = new LinkedHashMap<>();
        for (Customer c : customers.findAll()) {
            if (c.isDeleted()) continue;
            String key = c.getOwnerName() == null || c.getOwnerName().isBlank() ? "未分配" : c.getOwnerName();
            byOwner.merge(key, 1L, Long::sum);
        }
        List<Map<String, Object>> out = new ArrayList<>();
        byOwner.forEach((k, v) -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("owner", k);
            m.put("customers", v);
            out.add(m);
        });
        out.sort((a, b) -> Long.compare((Long) b.get("customers"), (Long) a.get("customers")));
        return out;
    }

    private static Map<String, Object> step(String name, long value) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", name);
        m.put("value", value);
        return m;
    }
}
