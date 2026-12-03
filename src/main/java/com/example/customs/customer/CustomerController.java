package com.example.customs.customer;

import com.example.customs.ApiException;
import com.example.customs.PageResult;
import com.example.customs.audit.Audited;
import com.example.customs.security.CurrentUser;
import com.example.customs.security.Permissions;
import com.example.customs.security.UserContext;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/**
 * 客户资源中心接口。
 * 所有写操作都带 @Audited；删除/合并必须 confirm=true；
 * 导出单独校验 export:customer 权限。
 */
@RestController
@RequestMapping("/api/customer")
public class CustomerController {

    private final CustomerService service;

    public CustomerController(CustomerService service) {
        this.service = service;
    }

    @GetMapping
    public PageResult<Map<String, Object>> list(@RequestParam(required = false) String keyword,
                                                @RequestParam(required = false) String country,
                                                @RequestParam(required = false) Long ownerId,
                                                @RequestParam(required = false) String status,
                                                @RequestParam(required = false) String tag,
                                                @RequestParam(defaultValue = "1") int page,
                                                @RequestParam(defaultValue = "20") int size) {
        return service.list(keyword, country, ownerId, status, tag, page, size);
    }

    @GetMapping("/{id}")
    public Map<String, Object> detail(@PathVariable Long id) {
        return service.detail(id);
    }

    @PostMapping
    @Audited(action = "创建客户", targetType = "customer")
    public Map<String, Object> create(@RequestBody Map<String, Object> body) {
        return service.create(body);
    }

    @PutMapping("/{id}")
    @Audited(action = "修改客户", targetType = "customer")
    public Map<String, Object> update(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        return service.update(id, body);
    }

    @DeleteMapping("/{id}")
    @Audited(action = "删除客户", targetType = "customer")
    public Map<String, Object> delete(@PathVariable Long id,
                                      @RequestParam(defaultValue = "false") boolean confirm) {
        return service.softDelete(id, confirm);
    }

    @PostMapping("/{id}/restore")
    @Audited(action = "恢复客户", targetType = "customer")
    public Map<String, Object> restore(@PathVariable Long id) {
        return service.restore(id);
    }

    /* ---------- 联系人 ---------- */

    @PostMapping("/{id}/contacts")
    @Audited(action = "新增联系人", targetType = "contact")
    public Map<String, Object> addContact(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        return service.addContact(id, body);
    }

    @PutMapping("/{id}/contacts/{contactId}")
    @Audited(action = "修改联系人", targetType = "contact")
    public Map<String, Object> updateContact(@PathVariable Long id, @PathVariable Long contactId,
                                             @RequestBody Map<String, Object> body) {
        return service.updateContact(id, contactId, body);
    }

    @DeleteMapping("/{id}/contacts/{contactId}")
    @Audited(action = "删除联系人", targetType = "contact")
    public Map<String, Object> deleteContact(@PathVariable Long id, @PathVariable Long contactId,
                                             @RequestParam(defaultValue = "false") boolean confirm) {
        if (!confirm) throw ApiException.badRequest("请传 confirm=true 二次确认");
        service.deleteContact(id, contactId);
        return Map.of("deleted", contactId);
    }

    /* ---------- 域名 ---------- */

    @PostMapping("/{id}/domains")
    @Audited(action = "新增客户域名", targetType = "domain")
    public Map<String, Object> addDomain(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        return service.addDomain(id, body);
    }

    @DeleteMapping("/{id}/domains/{domainId}")
    @Audited(action = "删除客户域名", targetType = "domain")
    public Map<String, Object> deleteDomain(@PathVariable Long id, @PathVariable Long domainId,
                                            @RequestParam(defaultValue = "false") boolean confirm) {
        if (!confirm) throw ApiException.badRequest("请传 confirm=true 二次确认");
        service.deleteDomain(id, domainId);
        return Map.of("deleted", domainId);
    }

    /* ---------- 分配 / 共享 ---------- */

    @PostMapping("/{id}/assign")
    @Audited(action = "分配客户", targetType = "customer")
    public Map<String, Object> assign(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        Long ownerId = body.get("ownerId") == null ? null : Long.valueOf(String.valueOf(body.get("ownerId")));
        return service.assign(id, ownerId, body.get("ownerName") == null ? null : String.valueOf(body.get("ownerName")));
    }

    @PostMapping("/{id}/share")
    @Audited(action = "共享客户", targetType = "customer")
    public Map<String, Object> share(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        Long userId = body.get("userId") == null ? null : Long.valueOf(String.valueOf(body.get("userId")));
        if (userId == null) throw ApiException.badRequest("userId 不能为空");
        return service.share(id, userId, body.get("permission") == null ? "READ" : String.valueOf(body.get("permission")));
    }

    /* ---------- 合并 / 重复审核 ---------- */

    @PostMapping("/merge")
    @Audited(action = "合并客户", targetType = "customer")
    public Map<String, Object> merge(@RequestBody Map<String, Object> body,
                                     @RequestParam(defaultValue = "false") boolean confirm) {
        Long sourceId = Long.valueOf(String.valueOf(body.get("sourceId")));
        Long targetId = Long.valueOf(String.valueOf(body.get("targetId")));
        return service.merge(sourceId, targetId, confirm);
    }

    @GetMapping("/dedupe")
    public PageResult<Map<String, Object>> dedupe(@RequestParam(defaultValue = "1") int page,
                                                  @RequestParam(defaultValue = "20") int size) {
        return service.dedupeList(page, size);
    }

    @PostMapping("/dedupe/{id}/ignore")
    @Audited(action = "忽略重复提示", targetType = "dedupe")
    public Map<String, Object> ignoreDedupe(@PathVariable Long id) {
        return service.ignoreDedupe(id);
    }

    /* ---------- 导入 / 导出 ---------- */

    @PostMapping("/import")
    @Audited(action = "导入客户", targetType = "customer")
    public Map<String, Object> importCustomers(@RequestBody Map<String, String> body) {
        return service.importRows(body.get("text"));
    }

    @GetMapping("/export")
    public void export(@RequestParam(required = false) String keyword,
                       @RequestParam(required = false) String country,
                       HttpServletResponse response) throws IOException {
        CurrentUser me = UserContext.get();
        if (me != null && !me.has(Permissions.CUSTOMER_EXPORT) && !me.isAdmin()) {
            throw new ApiException(403, "没有导出权限（export:customer）");
        }
        byte[] bom = "\uFEFF".getBytes(StandardCharsets.UTF_8);
        byte[] data = service.exportCsv(keyword, country).getBytes(StandardCharsets.UTF_8);
        response.setContentType("text/csv;charset=UTF-8");
        response.setHeader("Content-Disposition",
                "attachment; filename*=UTF-8''" + URLEncoder.encode("customers.csv", StandardCharsets.UTF_8));
        response.getOutputStream().write(bom);
        response.getOutputStream().write(data);
    }
}
