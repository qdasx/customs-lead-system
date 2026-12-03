package com.example.customs.audit;

import com.example.customs.PageResult;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/** 审计查询：按操作人 / 动作过滤，分页倒序 */
@RestController
@RequestMapping("/api/audit")
public class AuditController {

    private final AuditLogRepository repository;

    public AuditController(AuditLogRepository repository) {
        this.repository = repository;
    }

    @GetMapping
    public PageResult<Map<String, Object>> list(@RequestParam(required = false) String username,
                                                @RequestParam(required = false) String action,
                                                @RequestParam(defaultValue = "1") int page,
                                                @RequestParam(defaultValue = "20") int size) {
        int p = Math.max(page, 1);
        var pageable = PageRequest.of(p - 1, Math.min(Math.max(size, 1), 100),
                Sort.by(Sort.Direction.DESC, "id"));
        Page<AuditLog> result;
        if (username != null && !username.isBlank()) {
            result = repository.findByUsernameContainingOrderByIdDesc(username.trim(), pageable);
        } else if (action != null && !action.isBlank()) {
            result = repository.findByActionOrderByIdDesc(action.trim(), pageable);
        } else {
            result = repository.findAll(pageable);
        }
        return PageResult.of(result, p).map(a -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", a.getId());
            m.put("username", a.getUsername());
            m.put("action", a.getAction());
            m.put("targetType", a.getTargetType());
            m.put("targetId", a.getTargetId());
            m.put("detail", a.getDetail());
            m.put("ip", a.getIp());
            m.put("result", a.getResult());
            m.put("error", a.getError());
            m.put("createdAt", a.getCreatedAt() == null ? "" : a.getCreatedAt().toString());
            return m;
        });
    }
}
