package com.example.customs;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 线索管理：把"查到的公司"变成"要跟的客户"。
 *   GET    /api/leads?status=&page=&size=
 *   GET    /api/leads/summary
 *   POST   /api/leads              存为线索（同一公司幂等）
 *   PATCH  /api/leads/{id}         改状态/备注/负责人
 *   DELETE /api/leads/{id}
 *   GET    /api/leads/export       导出 CSV
 */
@RestController
@RequestMapping("/api/leads")
public class LeadController {

    private final LeadRepository leads;

    public LeadController(LeadRepository leads) {
        this.leads = leads;
    }

    public record LeadRequest(@NotBlank String companyKey, String companyName, String countryCode,
                              String note, String owner, String status) {
    }

    @GetMapping
    public PageResult<Map<String, Object>> list(@RequestParam(required = false) String status,
                                                @RequestParam(defaultValue = "1") int page,
                                                @RequestParam(defaultValue = "20") int size) {
        Pageable pageable = PageRequest.of(Math.max(page, 1) - 1,
                Math.min(Math.max(size, 1), 100),
                Sort.by(Sort.Direction.DESC, "updatedAt"));
        Page<Lead> result = (status == null || status.isBlank())
                ? leads.findAll(pageable)
                : leads.findByStatus(status.trim().toUpperCase(), pageable);
        return PageResult.of(result, Math.max(page, 1)).map(this::toMap);
    }

    @GetMapping("/summary")
    public Map<String, Long> summary() {
        Map<String, Long> m = new LinkedHashMap<>();
        m.put("total", leads.count());
        m.put(Lead.NEW, leads.countByStatus(Lead.NEW));
        m.put(Lead.CONTACTED, leads.countByStatus(Lead.CONTACTED));
        m.put(Lead.REPLIED, leads.countByStatus(Lead.REPLIED));
        m.put(Lead.CLOSED, leads.countByStatus(Lead.CLOSED));
        return m;
    }

    @PostMapping
    public Map<String, Object> create(@Valid @RequestBody LeadRequest req) {
        if (req.status() != null && !req.status().isBlank() && !Lead.validStatus(req.status())) {
            throw ApiException.badRequest("status 只能是 NEW/CONTACTED/REPLIED/CLOSED");
        }
        Lead lead = leads.findByCompanyKey(req.companyKey().trim()).orElseGet(Lead::new);
        lead.setCompanyKey(req.companyKey().trim());
        if (req.companyName() != null && !req.companyName().isBlank()) lead.setCompanyName(req.companyName());
        if (req.countryCode() != null) lead.setCountryCode(req.countryCode());
        if (req.note() != null) lead.setNote(req.note());
        if (req.owner() != null) lead.setOwner(req.owner());
        if (req.status() != null && !req.status().isBlank()) {
            lead.setStatus(req.status().toUpperCase());
        } else if (lead.getStatus() == null || lead.getStatus().isBlank()) {
            lead.setStatus(Lead.NEW);
        }
        return toMap(leads.save(lead));
    }

    @PatchMapping("/{id}")
    public Map<String, Object> update(@PathVariable Long id, @RequestBody Map<String, String> body) {
        Lead lead = leads.findById(id).orElseThrow(() -> ApiException.notFound("线索不存在：" + id));
        String status = body.get("status");
        if (status != null && !status.isBlank()) {
            if (!Lead.validStatus(status.toUpperCase())) {
                throw ApiException.badRequest("status 只能是 NEW/CONTACTED/REPLIED/CLOSED");
            }
            lead.setStatus(status.toUpperCase());
        }
        if (body.containsKey("note")) lead.setNote(body.get("note"));
        if (body.containsKey("owner")) lead.setOwner(body.get("owner"));
        return toMap(leads.save(lead));
    }

    @DeleteMapping("/{id}")
    public Map<String, Object> delete(@PathVariable Long id) {
        if (!leads.existsById(id)) throw ApiException.notFound("线索不存在：" + id);
        leads.deleteById(id);
        return Map.of("deleted", id);
    }

    @GetMapping("/export")
    public void export(HttpServletResponse response) throws IOException {
        StringBuilder sb = new StringBuilder();
        sb.append("公司Key,公司名称,国家,状态,备注,负责人,更新时间\n");
        for (Lead l : leads.findAll(Sort.by(Sort.Direction.DESC, "updatedAt"))) {
            sb.append(csv(l.getCompanyKey())).append(',')
                    .append(csv(l.getCompanyName())).append(',')
                    .append(csv(l.getCountryCode())).append(',')
                    .append(csv(l.getStatus())).append(',')
                    .append(csv(l.getNote())).append(',')
                    .append(csv(l.getOwner())).append(',')
                    .append(csv(l.getUpdatedAt() == null ? "" : l.getUpdatedAt().toString())).append('\n');
        }
        LocalTradeController.writeCsv(response, "leads.csv", sb.toString());
    }

    private Map<String, Object> toMap(Lead l) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", l.getId());
        m.put("companyKey", l.getCompanyKey());
        m.put("companyName", l.getCompanyName());
        m.put("countryCode", l.getCountryCode());
        m.put("status", l.getStatus());
        m.put("note", l.getNote());
        m.put("owner", l.getOwner());
        m.put("createdAt", l.getCreatedAt() == null ? "" : l.getCreatedAt().toString());
        m.put("updatedAt", l.getUpdatedAt() == null ? "" : l.getUpdatedAt().toString());
        return m;
    }

    private static String csv(String v) {
        if (v == null) return "";
        String s = v.replace("\r", " ").replace("\n", " ").trim();
        return s.contains(",") || s.contains("\"") ? "\"" + s.replace("\"", "\"\"") + "\"" : s;
    }
}
