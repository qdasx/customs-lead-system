package com.example.customs.customer;

import com.example.customs.ApiException;
import com.example.customs.PageResult;
import com.example.customs.audit.Audited;
import com.example.customs.security.CurrentUser;
import com.example.customs.security.UserContext;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 客户跟进中心：记录每次触达，并把"下次跟进时间"变成待办列表 */
@RestController
@RequestMapping("/api/follow-ups")
public class FollowUpController {

    private static final Set<String> TYPES = Set.of("CALL", "EMAIL", "WECHAT", "MEETING", "OTHER");

    private final FollowUpRepository followUps;
    private final CustomerRepository customers;
    private final CustomerService customerService;

    public FollowUpController(FollowUpRepository followUps, CustomerRepository customers,
                              CustomerService customerService) {
        this.followUps = followUps;
        this.customers = customers;
        this.customerService = customerService;
    }

    @PostMapping
    @Audited(action = "新增跟进记录", targetType = "customer")
    public Map<String, Object> add(@RequestBody Map<String, Object> body) {
        Long customerId = toLong(body.get("customerId"));
        if (customerId == null) throw ApiException.badRequest("customerId 不能为空");
        // 复用客户的可访问性校验（数据权限）
        customerService.requireAccessible(customerId, true);

        String type = body.get("type") == null ? "OTHER" : String.valueOf(body.get("type")).toUpperCase();
        if (!TYPES.contains(type)) throw ApiException.badRequest("type 只能是 " + TYPES);

        CurrentUser me = UserContext.get();
        FollowUp f = new FollowUp(customerId, toLong(body.get("contactId")),
                me == null ? null : me.id(), me == null ? "system" : me.username(),
                type, body.get("content") == null ? "" : String.valueOf(body.get("content")),
                parseTime(body.get("nextFollowAt")));
        followUps.save(f);
        return view(f);
    }

    @GetMapping
    public PageResult<Map<String, Object>> list(@RequestParam Long customerId,
                                                @RequestParam(defaultValue = "1") int page,
                                                @RequestParam(defaultValue = "20") int size) {
        customerService.requireAccessible(customerId, false);
        int p = Math.max(page, 1);
        var result = followUps.findByCustomerIdOrderByCreatedAtDesc(customerId,
                PageRequest.of(p - 1, Math.min(Math.max(size, 1), 100), Sort.unsorted()));
        return PageResult.of(result, p).map(this::view);
    }

    /** 待办：未来 N 天内要跟进的客户 */
    @GetMapping("/todo")
    public List<Map<String, Object>> todo(@RequestParam(defaultValue = "7") int days) {
        CurrentUser me = UserContext.get();
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime until = now.plusDays(Math.max(days, 1));
        List<Long> myIds = new ArrayList<>();
        for (Customer c : customers.findAll()) {
            if (c.isDeleted()) continue;
            if (me == null || me.canSeeAllData() || me.id().equals(c.getOwnerId())) myIds.add(c.getId());
        }
        if (myIds.isEmpty()) return List.of();
        List<Map<String, Object>> out = new ArrayList<>();
        for (FollowUp f : followUps.findByNextFollowAtBetweenAndCustomerIdInOrderByNextFollowAtAsc(now, until, myIds)) {
            out.add(view(f));
        }
        return out;
    }

    @GetMapping("/customer/{customerId}")
    public List<Map<String, Object>> byCustomer(@PathVariable Long customerId) {
        customerService.requireAccessible(customerId, false);
        return followUps.findByCustomerIdOrderByCreatedAtDesc(customerId, PageRequest.of(0, 100)).getContent()
                .stream().map(this::view).toList();
    }

    private Map<String, Object> view(FollowUp f) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", f.getId());
        m.put("customerId", f.getCustomerId());
        m.put("customerName", customers.findById(f.getCustomerId()).map(Customer::getName).orElse(""));
        m.put("contactId", f.getContactId());
        m.put("username", f.getUsername());
        m.put("type", f.getType());
        m.put("content", f.getContent());
        m.put("nextFollowAt", f.getNextFollowAt() == null ? "" : f.getNextFollowAt().toString());
        m.put("createdAt", f.getCreatedAt() == null ? "" : f.getCreatedAt().toString());
        return m;
    }

    private static LocalDateTime parseTime(Object o) {
        if (o == null) return null;
        String s = String.valueOf(o).trim();
        if (s.isEmpty()) return null;
        try {
            return LocalDateTime.parse(s.length() == 10 ? s + "T09:00:00" : s);
        } catch (Exception e) {
            return null;
        }
    }

    private static Long toLong(Object o) {
        if (o == null) return null;
        try {
            return Long.parseLong(String.valueOf(o).trim());
        } catch (Exception e) {
            return null;
        }
    }
}
