package com.example.customs.customer;

import com.example.customs.ApiException;
import com.example.customs.PageResult;
import com.example.customs.security.CurrentUser;
import com.example.customs.security.Permissions;
import com.example.customs.security.UserContext;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * 客户资源中心的核心规则都在这里：
 *  1. 邮箱全库唯一（落库前 trim + 小写），重复直接拒绝并提示走合并；
 *  2. 域名唯一，一个域名只能属于一个客户；
 *  3. 公司名相似只生成"待审重复"，绝不自动合并或删除；
 *  4. 数据权限：没有 data:all 只能看自己名下和共享给自己的客户；
 *  5. 字段权限：没有 field:contact.email / phone 时出参脱敏。
 */
@Service
public class CustomerService {

    private static final double SIMILARITY_THRESHOLD = 0.86;

    private final CustomerRepository customers;
    private final ContactRepository contacts;
    private final CustomerDomainRepository domains;
    private final CustomerPhoneRepository phones;
    private final CustomerSocialRepository socials;
    private final CustomerTagRepository tags;
    private final FollowUpRepository followUps;
    private final DedupeReviewRepository dedupes;
    private final CustomerMergeLogRepository mergeLogs;
    private final CustomerShareRepository shares;

    public CustomerService(CustomerRepository customers, ContactRepository contacts,
                           CustomerDomainRepository domains, CustomerPhoneRepository phones,
                           CustomerSocialRepository socials, CustomerTagRepository tags,
                           FollowUpRepository followUps, DedupeReviewRepository dedupes,
                           CustomerMergeLogRepository mergeLogs, CustomerShareRepository shares) {
        this.customers = customers;
        this.contacts = contacts;
        this.domains = domains;
        this.phones = phones;
        this.socials = socials;
        this.tags = tags;
        this.followUps = followUps;
        this.dedupes = dedupes;
        this.mergeLogs = mergeLogs;
        this.shares = shares;
    }

    /* ==================== 新建 / 修改 ==================== */

    @Transactional
    public Map<String, Object> create(Map<String, Object> body) {
        String name = str(body.get("name"));
        if (name.isBlank()) throw ApiException.badRequest("公司名称不能为空");

        String email = normalizeEmail(str(body.get("email")));
        if (!email.isBlank()) {
            contacts.findByEmailNormalizedAndDeletedFalse(email).ifPresent(c -> {
                throw ApiException.badRequest("邮箱 " + email + " 已存在于联系人 #" + c.getId() + "，请走客户合并");
            });
        }

        String domain = normalizeDomain(str(body.get("domain")));
        if (!domain.isBlank()) {
            domains.findByDomain(domain).ifPresent(d -> {
                throw ApiException.badRequest("域名 " + domain + " 已属于客户 #" + d.getCustomerId());
            });
        }

        Customer c = new Customer();
        c.setName(name);
        c.setNormalizedName(normalizeName(name));
        c.setCountry(str(body.get("country")));
        c.setWebsite(str(body.get("website")));
        c.setIndustry(str(body.get("industry")));
        c.setSource(body.get("source") == null ? "MANUAL" : str(body.get("source")));
        c.setTradeCompanyKey(str(body.get("tradeCompanyKey")));
        c.setRemark(str(body.get("remark")));
        CurrentUser me = UserContext.get();
        if (me != null) {
            c.setOwnerId(me.id());
            c.setOwnerName(me.displayName() == null ? me.username() : me.displayName());
            c.setCreatedBy(me.id());
        }
        Long ownerId = asLong(body.get("ownerId"));
        if (ownerId != null && canSeeAll()) {
            c.setOwnerId(ownerId);
            c.setOwnerName(str(body.get("ownerName")));
        }
        customers.save(c);

        if (!domain.isBlank()) {
            domains.save(new CustomerDomain(c.getId(), domain, true, true));
        }
        if (!email.isBlank()) {
            Contact contact = new Contact();
            contact.setCustomerId(c.getId());
            contact.setName(str(body.get("contactName")));
            contact.setEmail(email);
            contact.setPrimary(true);
            contacts.save(contact);
        }
        String phone = str(body.get("phone"));
        if (!phone.isBlank()) {
            phones.save(new CustomerPhone(c.getId(), phone, "主要"));
        }
        String tagText = str(body.get("tags"));
        if (!tagText.isBlank()) {
            for (String t : tagText.split("[,，]")) {
                if (!t.isBlank()) tags.save(new CustomerTag(c.getId(), t.trim()));
            }
        }

        // 疑似重复：只登记，不自动处理
        List<Customer> sameName = customers.findByNormalizedNameAndDeletedFalse(c.getNormalizedName());
        for (Customer other : sameName) {
            if (other.getId().equals(c.getId())) continue;
            enqueueDedupe(c.getId(), other.getId(), 1.0, "公司名完全一致");
        }
        // 模糊比对是 O(n)，客户量大时只在导入/录入阶段做有限次，避免批量导入被拖慢
        if (customers.count() <= 2000) {
            for (Customer other : customers.findAll()) {
                if (other.getId().equals(c.getId()) || other.isDeleted()) continue;
                double sim = similarity(c.getNormalizedName(), other.getNormalizedName());
                if (sim >= SIMILARITY_THRESHOLD) {
                    enqueueDedupe(c.getId(), other.getId(), sim, "公司名高度相似");
                }
            }
        }

        Map<String, Object> view = view(c, false);
        view.put("dedupePending", dedupes.countByStatus(DedupeReview.PENDING));
        return view;
    }

    @Transactional
    public Map<String, Object> update(Long id, Map<String, Object> body) {
        Customer c = requireAccessible(id, true);
        if (body.containsKey("name")) {
            String name = str(body.get("name"));
            if (name.isBlank()) throw ApiException.badRequest("公司名称不能为空");
            c.setName(name);
            c.setNormalizedName(normalizeName(name));
        }
        if (body.containsKey("country")) c.setCountry(str(body.get("country")));
        if (body.containsKey("website")) c.setWebsite(str(body.get("website")));
        if (body.containsKey("industry")) c.setIndustry(str(body.get("industry")));
        if (body.containsKey("remark")) c.setRemark(str(body.get("remark")));
        if (body.containsKey("tags")) {
            tags.deleteByCustomerId(c.getId());
            String tagText = str(body.get("tags"));
            for (String t : tagText.split("[,，]")) {
                if (!t.isBlank()) tags.save(new CustomerTag(c.getId(), t.trim()));
            }
        }
        customers.save(c);
        return view(c, true);
    }

    /* ==================== 查询 ==================== */

    public PageResult<Map<String, Object>> list(String keyword, String country, Long ownerId, String status,
                                                String tag, int page, int size) {
        CurrentUser me = UserContext.get();
        List<Long> sharedIds = me == null ? List.of()
                : shares.findByUserId(me.id()).stream().map(CustomerShare::getCustomerId).toList();

        List<Long> tagCustomerIds = null;
        if (tag != null && !tag.isBlank()) {
            tagCustomerIds = tags.findByTag(tag.trim()).stream().map(CustomerTag::getCustomerId).toList();
            if (tagCustomerIds.isEmpty()) return new PageResult<>(List.of(), 0, 1, size, 0);
        }
        List<Long> tagIds = tagCustomerIds;

        Specification<Customer> spec = (root, cq, cb) -> {
            List<Predicate> ps = new ArrayList<>();
            ps.add(cb.isFalse(root.get("deleted")));
            if (!canSeeAll()) {
                Long myId = me == null ? -1L : me.id();
                if (sharedIds.isEmpty()) {
                    ps.add(cb.equal(root.get("ownerId"), myId));
                } else {
                    ps.add(cb.or(cb.equal(root.get("ownerId"), myId), root.get("id").in(sharedIds)));
                }
            }
            if (ownerId != null && canSeeAll()) ps.add(cb.equal(root.get("ownerId"), ownerId));
            if (keyword != null && !keyword.isBlank()) {
                String like = "%" + keyword.trim().toLowerCase() + "%";
                ps.add(cb.or(cb.like(cb.lower(root.get("name")), like),
                        cb.like(cb.lower(root.get("remark")), like),
                        cb.like(cb.lower(root.get("website")), like)));
            }
            if (country != null && !country.isBlank()) ps.add(cb.equal(root.get("country"), country.trim()));
            if (status != null && !status.isBlank()) ps.add(cb.equal(root.get("status"), status.trim()));
            if (tagIds != null) ps.add(root.get("id").in(tagIds));
            return cb.and(ps.toArray(new Predicate[0]));
        };
        int p = Math.max(page, 1);
        Pageable pageable = PageRequest.of(p - 1, Math.min(Math.max(size, 1), 100),
                Sort.by(Sort.Direction.DESC, "updatedAt"));
        Page<Customer> result = customers.findAll(spec, pageable);
        return PageResult.of(result, p).map(c -> view(c, false));
    }

    public Map<String, Object> detail(Long id) {
        Customer c = requireAccessible(id, false);
        return view(c, true);
    }

    /* ==================== 联系人 / 域名 / 标签 ==================== */

    @Transactional
    public Map<String, Object> addContact(Long customerId, Map<String, Object> body) {
        Customer c = requireAccessible(customerId, true);
        String email = normalizeEmail(str(body.get("email")));
        if (email.isBlank()) throw ApiException.badRequest("邮箱不能为空");
        contacts.findByEmailNormalizedAndDeletedFalse(email).ifPresent(existing -> {
            throw ApiException.badRequest("邮箱已存在（联系人 #" + existing.getId()
                    + "，客户 #" + existing.getCustomerId() + "），请走客户合并");
        });
        Contact ct = new Contact();
        ct.setCustomerId(customerId);
        ct.setName(str(body.get("name")));
        ct.setTitle(str(body.get("title")));
        ct.setEmail(email);
        ct.setPhone(str(body.get("phone")));
        ct.setWechat(str(body.get("wechat")));
        ct.setPrimary(Boolean.parseBoolean(String.valueOf(body.getOrDefault("primary", "false"))));
        contacts.save(ct);
        customerTouched(c);
        return contactView(ct);
    }

    @Transactional
    public Map<String, Object> updateContact(Long customerId, Long contactId, Map<String, Object> body) {
        requireAccessible(customerId, true);
        Contact ct = contacts.findByIdAndDeletedFalse(contactId)
                .orElseThrow(() -> ApiException.notFound("联系人不存在"));
        if (!ct.getCustomerId().equals(customerId)) throw ApiException.badRequest("联系人不在该客户下");
        if (body.containsKey("email")) {
            String email = normalizeEmail(str(body.get("email")));
            contacts.findByEmailNormalizedAndDeletedFalse(email).ifPresent(other -> {
                if (!other.getId().equals(contactId)) {
                    throw ApiException.badRequest("邮箱已被其他联系人占用：" + email);
                }
            });
            ct.setEmail(email);
        }
        if (body.containsKey("name")) ct.setName(str(body.get("name")));
        if (body.containsKey("title")) ct.setTitle(str(body.get("title")));
        if (body.containsKey("phone")) ct.setPhone(str(body.get("phone")));
        if (body.containsKey("wechat")) ct.setWechat(str(body.get("wechat")));
        contacts.save(ct);
        return contactView(ct);
    }

    @Transactional
    public void deleteContact(Long customerId, Long contactId) {
        requireAccessible(customerId, true);
        Contact ct = contacts.findByIdAndDeletedFalse(contactId)
                .orElseThrow(() -> ApiException.notFound("联系人不存在"));
        ct.setDeleted(true);
        // 释放唯一槽位，允许以后重新录入同一个邮箱
        ct.setEmailNormalized(ct.getEmailNormalized() + "#deleted-" + ct.getId());
        contacts.save(ct);
    }

    @Transactional
    public Map<String, Object> addDomain(Long customerId, Map<String, Object> body) {
        Customer c = requireAccessible(customerId, true);
        String domain = normalizeDomain(str(body.get("domain")));
        if (domain.isBlank()) throw ApiException.badRequest("域名不能为空");
        Optional<CustomerDomain> existing = domains.findByDomain(domain);
        if (existing.isPresent() && !existing.get().getCustomerId().equals(customerId)) {
            throw ApiException.badRequest("域名已属于客户 #" + existing.get().getCustomerId());
        }
        CustomerDomain d = existing.orElseGet(() -> new CustomerDomain(customerId, domain, false, true));
        d.setPrimary(Boolean.parseBoolean(String.valueOf(body.getOrDefault("primary", "false"))));
        domains.save(d);
        customerTouched(c);
        return Map.of("id", d.getId(), "domain", d.getDomain(), "primary", d.isPrimary());
    }

    @Transactional
    public void deleteDomain(Long customerId, Long domainId) {
        requireAccessible(customerId, true);
        CustomerDomain d = domains.findById(domainId).orElseThrow(() -> ApiException.notFound("域名不存在"));
        if (!d.getCustomerId().equals(customerId)) throw ApiException.badRequest("域名不在该客户下");
        domains.delete(d);
    }

    /* ==================== 删除 / 恢复 ==================== */

    @Transactional
    public Map<String, Object> softDelete(Long id, boolean confirm) {
        if (!confirm) throw ApiException.badRequest("删除属于敏感操作，请传 confirm=true 二次确认");
        Customer c = requireAccessible(id, true);
        c.setDeleted(true);
        c.setStatus(Customer.DELETED);
        c.setDeletedAt(LocalDateTime.now());
        customers.save(c);

        for (Contact ct : contacts.findByCustomerIdAndDeletedFalseOrderByPrimaryDescIdAsc(id)) {
            ct.setDeleted(true);
            ct.setEmailNormalized(ct.getEmailNormalized() + "#deleted-" + ct.getId());
            contacts.save(ct);
        }
        for (CustomerDomain d : domains.findByCustomerId(id)) {
            d.setDomain(d.getDomain() + "#deleted-" + d.getId());
            domains.save(d);
        }
        return Map.of("id", id, "deleted", true, "restorable", true);
    }

    @Transactional
    public Map<String, Object> restore(Long id) {
        Customer c = customers.findById(id).orElseThrow(() -> ApiException.notFound("客户不存在"));
        if (!canSeeAll() && !isOwnerOrShared(c)) throw new ApiException(403, "无权操作该客户");
        c.setDeleted(false);
        c.setStatus(Customer.ACTIVE);
        c.setDeletedAt(null);
        customers.save(c);
        // 恢复联系人：把软删除时加的后缀去掉，唯一约束才能重新成立
        for (Contact ct : contacts.findByCustomerId(id)) {
            if (!ct.isDeleted()) continue;
            String email = ct.getEmailNormalized();
            int idx = email.indexOf("#deleted-");
            ct.setEmailNormalized(idx > 0 ? email.substring(0, idx) : email);
            ct.setEmail(ct.getEmailNormalized());
            ct.setDeleted(false);
            contacts.save(ct);
        }
        for (CustomerDomain d : domains.findByCustomerId(id)) {
            String domain = d.getDomain();
            int idx = domain.indexOf("#deleted-");
            if (idx > 0) {
                d.setDomain(domain.substring(0, idx));
                domains.save(d);
            }
        }
        return Map.of("id", id, "restored", true);
    }

    /* ==================== 合并 / 分配 / 共享 ==================== */

    @Transactional
    public Map<String, Object> merge(Long sourceId, Long targetId, boolean confirm) {
        if (!confirm) throw ApiException.badRequest("合并属于不可逆操作，请传 confirm=true 二次确认");
        if (sourceId.equals(targetId)) throw ApiException.badRequest("不能合并到自己");
        Customer source = requireAccessible(sourceId, true);
        Customer target = requireAccessible(targetId, true);

        int movedContacts = 0;
        for (Contact ct : contacts.findByCustomerIdAndDeletedFalseOrderByPrimaryDescIdAsc(sourceId)) {
            Optional<Contact> clash = contacts.findByEmailNormalizedAndDeletedFalse(ct.getEmailNormalized());
            if (clash.isPresent() && !clash.get().getCustomerId().equals(targetId)) continue;
            ct.setCustomerId(targetId);
            contacts.save(ct);
            movedContacts++;
        }
        int movedDomains = 0;
        for (CustomerDomain d : domains.findByCustomerId(sourceId)) {
            Optional<CustomerDomain> clash = domains.findByDomain(d.getDomain());
            if (clash.isPresent() && !clash.get().getCustomerId().equals(targetId)) continue;
            d.setCustomerId(targetId);
            domains.save(d);
            movedDomains++;
        }
        int movedTags = 0;
        for (CustomerTag t : tags.findByCustomerId(sourceId)) {
            tags.save(new CustomerTag(targetId, t.getTag()));
            movedTags++;
        }
        for (FollowUp f : followUps.findByCustomerIdOrderByCreatedAtDesc(sourceId, PageRequest.of(0, 500)).getContent()) {
            f.setCustomerId(targetId);
            followUps.save(f);
        }

        source.setDeleted(true);
        source.setStatus(Customer.MERGED);
        source.setDeletedAt(LocalDateTime.now());
        customers.save(source);

        String detail = "contacts=" + movedContacts + ", domains=" + movedDomains + ", tags=" + movedTags;
        mergeLogs.save(new CustomerMergeLog(sourceId, source.getName(), targetId, target.getName(),
                detail, operatorName()));
        dedupes.findByCustomerAAndCustomerBAndStatus(sourceId, targetId, DedupeReview.PENDING)
                .forEach(d -> {
                    d.setStatus(DedupeReview.MERGED);
                    d.setHandledAt(LocalDateTime.now());
                    d.setOperator(operatorName());
                    dedupes.save(d);
                });

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("sourceId", sourceId);
        out.put("targetId", targetId);
        out.put("detail", detail);
        return out;
    }

    @Transactional
    public Map<String, Object> assign(Long customerId, Long ownerId, String ownerName) {
        if (ownerId == null) throw ApiException.badRequest("ownerId 不能为空");
        Customer c = requireAccessible(customerId, true);
        c.setOwnerId(ownerId);
        c.setOwnerName(ownerName);
        customers.save(c);
        return Map.of("id", customerId, "ownerId", ownerId, "ownerName", ownerName == null ? "" : ownerName);
    }

    @Transactional
    public Map<String, Object> share(Long customerId, Long userId, String permission) {
        requireAccessible(customerId, true);
        String perm = CustomerShare.WRITE.equalsIgnoreCase(permission) ? CustomerShare.WRITE : CustomerShare.READ;
        CustomerShare share = shares.findByCustomerIdAndUserId(customerId, userId)
                .orElseGet(() -> new CustomerShare(customerId, userId, perm, operatorName()));
        share.setPermission(perm);
        shares.save(share);
        return Map.of("customerId", customerId, "userId", userId, "permission", perm);
    }

    /* ==================== 重复审核 ==================== */

    public PageResult<Map<String, Object>> dedupeList(int page, int size) {
        int p = Math.max(page, 1);
        Page<DedupeReview> result = dedupes.findByStatusOrderByIdDesc(DedupeReview.PENDING,
                PageRequest.of(p - 1, Math.min(Math.max(size, 1), 100)));
        return PageResult.of(result, p).map(d -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", d.getId());
            m.put("customerA", brief(d.getCustomerA()));
            m.put("customerB", brief(d.getCustomerB()));
            m.put("customerAId", d.getCustomerA());
            m.put("customerBId", d.getCustomerB());
            m.put("similarity", d.getSimilarity());
            m.put("reason", d.getReason());
            m.put("createdAt", d.getCreatedAt() == null ? "" : d.getCreatedAt().toString());
            return m;
        });
    }

    @Transactional
    public Map<String, Object> ignoreDedupe(Long id) {
        DedupeReview d = dedupes.findById(id).orElseThrow(() -> ApiException.notFound("重复记录不存在"));
        d.setStatus(DedupeReview.IGNORED);
        d.setHandledAt(LocalDateTime.now());
        d.setOperator(operatorName());
        dedupes.save(d);
        return Map.of("id", id, "status", d.getStatus());
    }

    /* ==================== 导入 / 导出 ==================== */

    @Transactional
    public Map<String, Object> importRows(String text) {
        if (text == null || text.isBlank()) throw ApiException.badRequest("导入内容为空");
        String[] lines = text.split("\\r?\\n");
        int created = 0;
        int skipped = 0;
        List<String> errors = new ArrayList<>();
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].trim();
            if (line.isEmpty()) continue;
            String[] cells = line.split("[,\\t]");
            if (i == 0 && looksLikeHeader(cells)) continue;
            if (cells.length < 1 || cells[0].isBlank()) {
                skipped++;
                continue;
            }
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("name", cells[0].trim());
            if (cells.length > 1) body.put("country", cells[1].trim());
            if (cells.length > 2) body.put("website", cells[2].trim());
            if (cells.length > 3) body.put("contactName", cells[3].trim());
            if (cells.length > 4) body.put("email", cells[4].trim());
            if (cells.length > 5) body.put("tags", cells[5].trim());
            // 有官网就顺便建一条域名记录，方便按域名去重和匹配邮箱
            if (cells.length > 2 && !cells[2].isBlank()) {
                String d = normalizeDomain(cells[2].trim());
                if (!d.isBlank()) body.put("domain", d);
            }
            body.put("source", "IMPORT");
            try {
                create(body);
                created++;
            } catch (Exception e) {
                skipped++;
                if (errors.size() < 20) errors.add("第 " + (i + 1) + " 行：" + e.getMessage());
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("created", created);
        out.put("skipped", skipped);
        out.put("errors", errors);
        return out;
    }

    public String exportCsv(String keyword, String country) {
        List<Map<String, Object>> rows = list(keyword, country, null, null, null, 1, 100).items();
        StringBuilder sb = new StringBuilder();
        sb.append("客户ID,公司名称,国家,官网,负责人,状态,联系人,邮箱,电话,标签,更新时间\n");
        for (Map<String, Object> row : rows) {
            sb.append(csv(row.get("id"))).append(',')
                    .append(csv(row.get("name"))).append(',')
                    .append(csv(row.get("country"))).append(',')
                    .append(csv(row.get("website"))).append(',')
                    .append(csv(row.get("ownerName"))).append(',')
                    .append(csv(row.get("status"))).append(',')
                    .append(csv(row.get("primaryContactName"))).append(',')
                    .append(csv(row.get("primaryEmail"))).append(',')
                    .append(csv(row.get("primaryPhone"))).append(',')
                    .append(csv(row.get("tags"))).append(',')
                    .append(csv(row.get("updatedAt"))).append('\n');
        }
        return sb.toString();
    }

    /* ==================== 视图与权限 ==================== */

    public Map<String, Object> view(Customer c, boolean withContacts) {
        CurrentUser me = UserContext.get();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", c.getId());
        m.put("name", c.getName());
        m.put("country", c.getCountry());
        m.put("website", c.getWebsite());
        m.put("industry", c.getIndustry());
        m.put("ownerId", c.getOwnerId());
        m.put("ownerName", c.getOwnerName());
        m.put("status", c.getStatus());
        m.put("source", c.getSource());
        m.put("tradeCompanyKey", c.getTradeCompanyKey());
        m.put("remark", c.getRemark());
        m.put("createdAt", c.getCreatedAt() == null ? "" : c.getCreatedAt().toString());
        m.put("updatedAt", c.getUpdatedAt() == null ? "" : c.getUpdatedAt().toString());

        List<Contact> list = contacts.findByCustomerIdAndDeletedFalseOrderByPrimaryDescIdAsc(c.getId());
        m.put("contactCount", list.size());
        m.put("domainCount", domains.findByCustomerId(c.getId()).size());
        m.put("tags", tags.findByCustomerId(c.getId()).stream().map(CustomerTag::getTag).toList());

        Contact primary = list.stream().filter(Contact::isPrimary).findFirst().orElse(list.isEmpty() ? null : list.get(0));
        if (primary != null) {
            m.put("primaryContactName", primary.getName());
            m.put("primaryEmail", maskEmail(primary.getEmail(), me));
            m.put("primaryPhone", maskPhone(primary.getPhone(), me));
        }
        if (withContacts) {
            m.put("contacts", list.stream().map(this::contactView).toList());
            m.put("domains", domains.findByCustomerId(c.getId()).stream().map(d -> {
                Map<String, Object> dm = new LinkedHashMap<>();
                dm.put("id", d.getId());
                dm.put("domain", d.getDomain());
                dm.put("primary", d.isPrimary());
                dm.put("verified", d.isVerified());
                return dm;
            }).toList());
            m.put("phones", phones.findByCustomerId(c.getId()).stream().map(p -> p.getPhone()).toList());
            m.put("socials", socials.findByCustomerId(c.getId()).stream()
                    .map(s -> s.getPlatform() + ":" + s.getAccount()).toList());
            m.put("shares", shares.findByCustomerId(c.getId()).stream().map(s -> {
                Map<String, Object> sm = new LinkedHashMap<>();
                sm.put("userId", s.getUserId());
                sm.put("permission", s.getPermission());
                return sm;
            }).toList());
        }
        return m;
    }

    public Map<String, Object> contactView(Contact ct) {
        CurrentUser me = UserContext.get();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", ct.getId());
        m.put("name", ct.getName());
        m.put("title", ct.getTitle());
        m.put("email", maskEmail(ct.getEmail(), me));
        m.put("phone", maskPhone(ct.getPhone(), me));
        m.put("wechat", ct.getWechat());
        m.put("primary", ct.isPrimary());
        m.put("subscribed", ct.isSubscribed());
        return m;
    }

    private String maskEmail(String email, CurrentUser me) {
        if (email == null || email.isBlank()) return email;
        if (me == null || me.has(Permissions.FIELD_CONTACT_EMAIL)) return email;
        int at = email.indexOf('@');
        if (at <= 0) return "***";
        String local = email.substring(0, at);
        String domain = email.substring(at);
        String head = local.length() <= 2 ? local.substring(0, 1) : local.substring(0, 2);
        return head + "***" + domain;
    }

    private String maskPhone(String phone, CurrentUser me) {
        if (phone == null || phone.isBlank()) return phone;
        if (me == null || me.has(Permissions.FIELD_CONTACT_PHONE)) return phone;
        return phone.length() <= 4 ? "***" : "***" + phone.substring(phone.length() - 4);
    }

    /** 数据权限：能看全部 / 是负责人 / 被共享 */
    Customer requireAccessible(Long id, boolean write) {
        Customer c = customers.findByIdAndDeletedFalse(id).orElseThrow(() -> ApiException.notFound("客户不存在：" + id));
        if (canSeeAll()) return c;
        CurrentUser me = UserContext.get();
        if (me == null) return c;
        if (me.id().equals(c.getOwnerId())) return c;
        Optional<CustomerShare> share = shares.findByCustomerIdAndUserId(id, me.id());
        if (share.isPresent() && (!write || CustomerShare.WRITE.equals(share.get().getPermission()))) return c;
        throw new ApiException(403, "无权访问该客户（不在你的数据范围内）");
    }

    private boolean isOwnerOrShared(Customer c) {
        CurrentUser me = UserContext.get();
        if (me == null) return true;
        return me.id().equals(c.getOwnerId()) || shares.findByCustomerIdAndUserId(c.getId(), me.id()).isPresent();
    }

    private static boolean canSeeAll() {
        CurrentUser me = UserContext.get();
        return me == null || me.canSeeAllData();
    }

    private String brief(Long customerId) {
        return customers.findById(customerId)
                .map(c -> c.getName() + "（#" + c.getId() + "）")
                .orElse("#" + customerId);
    }

    private void enqueueDedupe(Long a, Long b, double similarity, String reason) {
        Long left = Math.min(a, b);
        Long right = Math.max(a, b);
        if (!dedupes.findByCustomerAAndCustomerBAndStatus(left, right, DedupeReview.PENDING).isEmpty()) return;
        dedupes.save(new DedupeReview(left, right, similarity, reason));
    }

    private void customerTouched(Customer c) {
        c.setUpdatedAt(LocalDateTime.now());
        customers.save(c);
    }

    private static String operatorName() {
        CurrentUser me = UserContext.get();
        return me == null ? "system" : me.username();
    }

    /* ==================== 归一化与相似度 ==================== */

    public static String normalizeEmail(String s) {
        if (s == null) return "";
        return s.trim().toLowerCase();
    }

    public static String normalizeDomain(String s) {
        if (s == null) return "";
        String v = s.trim().toLowerCase();
        v = v.replaceFirst("^https?://", "").replaceFirst("^www\\.", "");
        int slash = v.indexOf('/');
        if (slash > 0) v = v.substring(0, slash);
        return v;
    }

    public static String normalizeName(String s) {
        if (s == null) return "";
        return s.toLowerCase()
                .replaceAll("[^a-z0-9\\u4e00-\\u9fa5]", "")
                .replaceAll("(co|coltd|company|inc|ltd|llc|limited)$", "");
    }

    /** 二元组 Jaccard 相似度：够用、可解释，不需要引第三方库 */
    static double similarity(String a, String b) {
        if (a == null || b == null) return 0;
        if (a.equals(b)) return 1;
        Set<String> ga = bigrams(a);
        Set<String> gb = bigrams(b);
        if (ga.isEmpty() || gb.isEmpty()) return 0;
        Set<String> inter = new LinkedHashSet<>(ga);
        inter.retainAll(gb);
        Set<String> union = new LinkedHashSet<>(ga);
        union.addAll(gb);
        return (double) inter.size() / union.size();
    }

    private static Set<String> bigrams(String s) {
        Set<String> set = new LinkedHashSet<>();
        for (int i = 0; i < s.length() - 1; i++) set.add(s.substring(i, i + 2));
        return set;
    }

    private static String csv(Object v) {
        if (v == null) return "";
        String s = String.valueOf(v).replace("\r", " ").replace("\n", " ").trim();
        return s.contains(",") || s.contains("\"") ? "\"" + s.replace("\"", "\"\"") + "\"" : s;
    }

    /** 首行是表头就跳过，避免把"公司名称"当成客户导进去 */
    private static boolean looksLikeHeader(String[] cells) {
        if (cells.length == 0 || cells[0].isBlank()) return false;
        String first = cells[0].toLowerCase();
        if (first.contains("公司") || first.contains("客户") || first.contains("company")
                || first.equals("name") || first.equals("customer")) {
            return true;
        }
        if (cells.length > 1) {
            String second = cells[1].toLowerCase();
            return second.contains("国家") || second.contains("country");
        }
        return false;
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
}
