package com.example.customs.mail;

import com.example.customs.ApiException;
import com.example.customs.PageResult;
import com.example.customs.customer.Contact;
import com.example.customs.customer.ContactRepository;
import com.example.customs.customer.Customer;
import com.example.customs.customer.CustomerRepository;
import com.example.customs.customer.CustomerTag;
import com.example.customs.customer.CustomerTagRepository;
import com.example.customs.security.CurrentUser;
import com.example.customs.security.UserContext;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * 邮件营销中心的业务编排：模板、任务、目标快照、消息与抑制名单。
 *
 * 设计要点（对应规范里的"邮件发送可靠性规则"）：
 *  1. 任务启动时固化名单（campaign_target），发送只认快照；
 *  2. 消息 (campaign_id, contact_id) 唯一，天然幂等，重复投递不会发两封；
 *  3. 业务事务里只写 outbox_event，由中继负责真正投递（Outbox 模式）；
 *  4. 发送前统一过全局抑制名单（退订/退信/投诉）；
 *  5. 失败按 retry_count 重试，超过上限进 DEAD，人工重试。
 */
@Service
public class MailService {

    private final EmailTemplateRepository templates;
    private final CampaignRepository campaigns;
    private final CampaignTargetRepository targets;
    private final EmailMessageRepository messages;
    private final SuppressionRepository suppressions;
    private final OutboxEventRepository outbox;
    private final MailAttemptRepository attempts;
    private final ContactRepository contacts;
    private final CustomerRepository customers;
    private final CustomerTagRepository tags;

    public MailService(EmailTemplateRepository templates, CampaignRepository campaigns,
                       CampaignTargetRepository targets, EmailMessageRepository messages,
                       SuppressionRepository suppressions, OutboxEventRepository outbox,
                       MailAttemptRepository attempts, ContactRepository contacts,
                       CustomerRepository customers, CustomerTagRepository tags) {
        this.templates = templates;
        this.campaigns = campaigns;
        this.targets = targets;
        this.messages = messages;
        this.suppressions = suppressions;
        this.outbox = outbox;
        this.attempts = attempts;
        this.contacts = contacts;
        this.customers = customers;
        this.tags = tags;
    }

    /* ==================== 模板 ==================== */

    public PageResult<Map<String, Object>> templateList(int page, int size) {
        int p = Math.max(page, 1);
        Page<EmailTemplate> result = templates.findByDeletedFalseOrderByIdDesc(
                PageRequest.of(p - 1, Math.min(Math.max(size, 1), 100)));
        return PageResult.of(result, p).map(this::templateView);
    }

    @Transactional
    public Map<String, Object> saveTemplate(Long id, Map<String, Object> body) {
        String name = str(body.get("name"));
        String subject = str(body.get("subject"));
        if (name.isBlank()) throw ApiException.badRequest("模板名称不能为空");
        if (subject.isBlank()) throw ApiException.badRequest("邮件主题不能为空");
        EmailTemplate t = id == null ? new EmailTemplate() : templates.findById(id)
                .orElseThrow(() -> ApiException.notFound("模板不存在"));
        t.setName(name);
        t.setSubject(subject);
        t.setHtmlBody(str(body.get("htmlBody")));
        t.setTextBody(str(body.get("textBody")));
        CurrentUser me = UserContext.get();
        if (t.getId() == null && me != null) t.setOwnerId(me.id());
        t.setCreatedAt(t.getCreatedAt() == null ? LocalDateTime.now() : t.getCreatedAt());
        t.setUpdatedAt(LocalDateTime.now());
        templates.save(t);
        return templateView(t);
    }

    @Transactional
    public void deleteTemplate(Long id) {
        EmailTemplate t = templates.findById(id).orElseThrow(() -> ApiException.notFound("模板不存在"));
        t.setDeleted(true);
        templates.save(t);
    }

    /* ==================== 任务 ==================== */

    public PageResult<Map<String, Object>> campaignList(int page, int size) {
        int p = Math.max(page, 1);
        Page<Campaign> result = campaigns.findAllByOrderByIdDesc(
                PageRequest.of(p - 1, Math.min(Math.max(size, 1), 100)));
        return PageResult.of(result, p).map(this::campaignView);
    }

    public Map<String, Object> campaignDetail(Long id) {
        Campaign c = campaigns.findById(id).orElseThrow(() -> ApiException.notFound("任务不存在"));
        Map<String, Object> m = campaignView(c);
        m.put("targets", targets.findByCampaignId(id).size());
        m.put("pending", messages.countByCampaignIdAndStatus(id, EmailMessage.PENDING));
        m.put("sent", messages.countByCampaignIdAndStatus(id, EmailMessage.SENT));
        m.put("failed", messages.countByCampaignIdAndStatus(id, EmailMessage.FAILED)
                + messages.countByCampaignIdAndStatus(id, EmailMessage.DEAD));
        m.put("suppressed", messages.countByCampaignIdAndStatus(id, EmailMessage.SUPPRESSED));
        return m;
    }

    @Transactional
    public Map<String, Object> createCampaign(Map<String, Object> body) {
        String name = str(body.get("name"));
        if (name.isBlank()) throw ApiException.badRequest("任务名称不能为空");
        Long templateId = asLong(body.get("templateId"));
        if (templateId == null) throw ApiException.badRequest("必须选择邮件模板");
        templates.findById(templateId).filter(t -> !t.isDeleted())
                .orElseThrow(() -> ApiException.badRequest("模板不存在或已删除"));

        Campaign c = new Campaign();
        c.setName(name);
        c.setTemplateId(templateId);
        c.setStatus(Campaign.DRAFT);
        c.setRatePerMinute(intOr(body.get("ratePerMinute"), 20));
        c.setDailyLimit(intOr(body.get("dailyLimit"), 200));
        CurrentUser me = UserContext.get();
        if (me != null) {
            c.setCreatedBy(me.id());
            c.setCreatedByName(me.displayName() == null ? me.username() : me.displayName());
        }
        c.setCreatedAt(LocalDateTime.now());
        campaigns.save(c);

        int snapshot = buildTargets(c.getId(), body);
        c.setTotalTargets(snapshot);
        campaigns.save(c);
        return campaignDetail(c.getId());
    }

    /** 固化名单：按联系人 ID / 客户 ID / 标签三种方式选人，去重后写快照 */
    @Transactional
    public int buildTargets(Long campaignId, Map<String, Object> body) {
        Set<String> seen = new LinkedHashSet<>();
        List<CampaignTarget> rows = new ArrayList<>();

        for (Long contactId : longList(body.get("contactIds"))) {
            contacts.findByIdAndDeletedFalse(contactId).ifPresent(ct -> addTarget(campaignId, ct, seen, rows));
        }
        for (Long customerId : longList(body.get("customerIds"))) {
            for (Contact ct : contacts.findByCustomerIdAndDeletedFalseOrderByPrimaryDescIdAsc(customerId)) {
                addTarget(campaignId, ct, seen, rows);
            }
        }
        String tag = str(body.get("tag"));
        if (!tag.isBlank()) {
            for (CustomerTag ct : tags.findByTag(tag)) {
                for (Contact contact : contacts.findByCustomerIdAndDeletedFalseOrderByPrimaryDescIdAsc(ct.getCustomerId())) {
                    addTarget(campaignId, contact, seen, rows);
                }
            }
        }
        targets.saveAll(rows);
        return rows.size();
    }

    private void addTarget(Long campaignId, Contact ct, Set<String> seen, List<CampaignTarget> rows) {
        String email = ct.getEmailNormalized();
        if (email == null || email.isBlank() || !ct.isSubscribed()) return;
        if (!seen.add(email)) return;
        if (targets.existsByCampaignIdAndContactId(campaignId, ct.getId())) return;
        String companyName = customers.findById(ct.getCustomerId()).map(Customer::getName).orElse("");
        rows.add(new CampaignTarget(campaignId, ct.getId(), ct.getCustomerId(), email, ct.getName(), companyName));
    }

    /**
     * 启动任务：生成消息 + 写 Outbox。全程一个事务，保证"名单、消息、待投递事件"三者一致。
     */
    @Transactional
    public Map<String, Object> startCampaign(Long id, boolean confirm) {
        if (!confirm) throw ApiException.badRequest("群发属于敏感操作，请传 confirm=true 二次确认");
        Campaign c = campaigns.findById(id).orElseThrow(() -> ApiException.notFound("任务不存在"));
        if (Campaign.RUNNING.equals(c.getStatus())) throw ApiException.badRequest("任务已在运行");
        if (Campaign.FINISHED.equals(c.getStatus())) throw ApiException.badRequest("任务已结束，请复制新任务");

        List<CampaignTarget> list = targets.findByCampaignId(id);
        if (list.isEmpty()) throw ApiException.badRequest("任务没有目标，先添加名单");
        EmailTemplate template = templates.findById(c.getTemplateId())
                .orElseThrow(() -> ApiException.badRequest("模板不存在"));

        int created = 0;
        int suppressed = 0;
        for (CampaignTarget t : list) {
            if (messages.findByCampaignIdAndContactId(id, t.getContactId()).isPresent()) continue;
            EmailMessage m = new EmailMessage();
            m.setCampaignId(id);
            m.setContactId(t.getContactId());
            m.setEmail(t.getEmail());
            m.setSubject(render(template.getSubject(), t));
            m.setStatus(EmailMessage.PENDING);
            m.setCreatedAt(LocalDateTime.now());
            m.setUpdatedAt(LocalDateTime.now());
            if (isSuppressed(t.getEmail())) {
                m.setStatus(EmailMessage.SUPPRESSED);
                m.setLastError("命中全局抑制名单");
                suppressed++;
            }
            messages.save(m);
            if (EmailMessage.PENDING.equals(m.getStatus())) {
                outbox.save(new OutboxEvent("MAIL_SEND", String.valueOf(m.getId())));
            }
            created++;
        }
        c.setStatus(Campaign.RUNNING);
        c.setStartedAt(LocalDateTime.now());
        c.setTotalTargets(list.size());
        campaigns.save(c);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("campaignId", id);
        out.put("messagesCreated", created);
        out.put("suppressed", suppressed);
        out.put("status", c.getStatus());
        return out;
    }

    @Transactional
    public Map<String, Object> pause(Long id) {
        Campaign c = campaigns.findById(id).orElseThrow(() -> ApiException.notFound("任务不存在"));
        if (!Campaign.RUNNING.equals(c.getStatus())) throw ApiException.badRequest("只有运行中的任务可以暂停");
        c.setStatus(Campaign.PAUSED);
        campaigns.save(c);
        return campaignView(c);
    }

    @Transactional
    public Map<String, Object> resume(Long id) {
        Campaign c = campaigns.findById(id).orElseThrow(() -> ApiException.notFound("任务不存在"));
        if (!Campaign.PAUSED.equals(c.getStatus())) throw ApiException.badRequest("只有暂停的任务可以恢复");
        c.setStatus(Campaign.RUNNING);
        campaigns.save(c);
        return campaignView(c);
    }

    @Transactional
    public Map<String, Object> finish(Long id) {
        Campaign c = campaigns.findById(id).orElseThrow(() -> ApiException.notFound("任务不存在"));
        c.setStatus(Campaign.FINISHED);
        c.setFinishedAt(LocalDateTime.now());
        c.setSentCount((int) messages.countByCampaignIdAndStatus(id, EmailMessage.SENT));
        c.setFailedCount((int) (messages.countByCampaignIdAndStatus(id, EmailMessage.DEAD)
                + messages.countByCampaignIdAndStatus(id, EmailMessage.FAILED)));
        campaigns.save(c);
        return campaignView(c);
    }

    /** 重试死信：把 DEAD 的消息重新放回队列（保留 retry_count，人工可多次重试） */
    @Transactional
    public Map<String, Object> retryDead(Long campaignId) {
        List<EmailMessage> dead = messages.findByCampaignIdAndStatusIn(campaignId, List.of(EmailMessage.DEAD));
        for (EmailMessage m : dead) {
            m.setStatus(EmailMessage.PENDING);
            m.setUpdatedAt(LocalDateTime.now());
            messages.save(m);
            outbox.save(new OutboxEvent("MAIL_SEND", String.valueOf(m.getId())));
        }
        return Map.of("campaignId", campaignId, "requeued", dead.size());
    }

    /* ==================== 消息 / 抑制 ==================== */

    public PageResult<Map<String, Object>> messageList(Long campaignId, String status, int page, int size) {
        int p = Math.max(page, 1);
        PageRequest pageable = PageRequest.of(p - 1, Math.min(Math.max(size, 1), 100));
        Page<EmailMessage> result = campaignId != null
                ? messages.findByCampaignIdOrderByIdAsc(campaignId, pageable)
                : (status == null || status.isBlank()
                ? messages.findAll(pageable)
                : messages.findByStatusOrderByIdAsc(status.toUpperCase(), pageable));
        return PageResult.of(result, p).map(this::messageView);
    }

    public List<Map<String, Object>> attemptsOf(Long messageId) {
        return attempts.findByMessageIdOrderByIdDesc(messageId).stream().map(a -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("attemptNo", a.getAttemptNo());
            m.put("result", a.getResult());
            m.put("errorCode", a.getErrorCode());
            m.put("detail", a.getDetail());
            m.put("createdAt", a.getCreatedAt() == null ? "" : a.getCreatedAt().toString());
            return m;
        }).toList();
    }

    public PageResult<Map<String, Object>> suppressionList(int page, int size) {
        int p = Math.max(page, 1);
        Page<Suppression> result = suppressions.findAll(
                PageRequest.of(p - 1, Math.min(Math.max(size, 1), 100), Sort.by(Sort.Direction.DESC, "id")));
        return PageResult.of(result, p).map(s -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", s.getId());
            m.put("email", s.getEmailNormalized());
            m.put("domain", s.getDomain());
            m.put("reason", s.getReason());
            m.put("source", s.getSource());
            m.put("note", s.getNote());
            m.put("createdAt", s.getCreatedAt() == null ? "" : s.getCreatedAt().toString());
            return m;
        });
    }

    @Transactional
    public Map<String, Object> suppress(String email, String reason, String note) {
        String normalized = email == null ? "" : email.trim().toLowerCase();
        if (normalized.isBlank()) throw ApiException.badRequest("邮箱不能为空");
        Suppression s = suppressions.findByEmailNormalized(normalized)
                .orElseGet(() -> new Suppression(normalized, reason, "manual", note));
        s.setReason(reason == null ? Suppression.MANUAL : reason);
        s.setNote(note);
        suppressions.save(s);
        return Map.of("email", normalized, "reason", s.getReason());
    }

    @Transactional
    public Map<String, Object> unsuppress(Long id) {
        Suppression s = suppressions.findById(id).orElseThrow(() -> ApiException.notFound("抑制记录不存在"));
        suppressions.delete(s);
        return Map.of("id", id, "removed", true);
    }

    public boolean isSuppressed(String email) {
        if (email == null) return false;
        String normalized = email.trim().toLowerCase();
        if (suppressions.existsByEmailNormalized(normalized)) return true;
        int at = normalized.indexOf('@');
        if (at <= 0) return false;
        return !suppressions.findByDomain(normalized.substring(at + 1)).isEmpty();
    }

    /* ==================== 视图 ==================== */

    private Map<String, Object> templateView(EmailTemplate t) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", t.getId());
        m.put("name", t.getName());
        m.put("subject", t.getSubject());
        m.put("htmlBody", t.getHtmlBody());
        m.put("textBody", t.getTextBody());
        m.put("updatedAt", t.getUpdatedAt() == null ? "" : t.getUpdatedAt().toString());
        return m;
    }

    private Map<String, Object> campaignView(Campaign c) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", c.getId());
        m.put("name", c.getName());
        m.put("templateId", c.getTemplateId());
        m.put("templateName", c.getTemplateId() == null ? "" :
                templates.findById(c.getTemplateId()).map(EmailTemplate::getName).orElse(""));
        m.put("status", c.getStatus());
        m.put("ratePerMinute", c.getRatePerMinute());
        m.put("dailyLimit", c.getDailyLimit());
        m.put("totalTargets", c.getTotalTargets());
        m.put("sentCount", messages.countByCampaignIdAndStatus(c.getId(), EmailMessage.SENT));
        m.put("pendingCount", messages.countByCampaignIdAndStatus(c.getId(), EmailMessage.PENDING));
        m.put("deadCount", messages.countByCampaignIdAndStatus(c.getId(), EmailMessage.DEAD));
        m.put("suppressedCount", messages.countByCampaignIdAndStatus(c.getId(), EmailMessage.SUPPRESSED));
        m.put("createdByName", c.getCreatedByName());
        m.put("createdAt", c.getCreatedAt() == null ? "" : c.getCreatedAt().toString());
        m.put("startedAt", c.getStartedAt() == null ? "" : c.getStartedAt().toString());
        m.put("finishedAt", c.getFinishedAt() == null ? "" : c.getFinishedAt().toString());
        return m;
    }

    private Map<String, Object> messageView(EmailMessage m) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", m.getId());
        out.put("campaignId", m.getCampaignId());
        out.put("email", m.getEmail());
        out.put("subject", m.getSubject());
        out.put("status", m.getStatus());
        out.put("providerMessageId", m.getProviderMessageId() == null ? "" : m.getProviderMessageId());
        out.put("retryCount", m.getRetryCount());
        out.put("lastError", m.getLastError());
        out.put("sentAt", m.getSentAt() == null ? "" : m.getSentAt().toString());
        out.put("updatedAt", m.getUpdatedAt() == null ? "" : m.getUpdatedAt().toString());
        return out;
    }

    /** 模板占位符渲染：只做这三个，够用且不会误伤正文里的花括号 */
    public static String render(String template, CampaignTarget t) {
        if (template == null) return "";
        return template
                .replace("{{name}}", t.getContactName() == null ? "there" : t.getContactName())
                .replace("{{company}}", t.getCompanyName() == null ? "your company" : t.getCompanyName())
                .replace("{{email}}", t.getEmail() == null ? "" : t.getEmail());
    }

    public Optional<Campaign> campaign(Long id) {
        return campaigns.findById(id);
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }

    private static Long asLong(Object o) {
        if (o == null) return null;
        try {
            return Long.parseLong(String.valueOf(o).trim());
        } catch (Exception e) {
            return null;
        }
    }

    private static int intOr(Object o, int def) {
        if (o == null) return def;
        try {
            return Integer.parseInt(String.valueOf(o).trim());
        } catch (Exception e) {
            return def;
        }
    }

    private static List<Long> longList(Object o) {
        List<Long> out = new ArrayList<>();
        if (o instanceof List<?> list) {
            for (Object x : list) {
                Long v = asLong(x);
                if (v != null) out.add(v);
            }
        }
        return out;
    }
}
