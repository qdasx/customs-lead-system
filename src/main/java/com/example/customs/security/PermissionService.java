package com.example.customs.security;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * 权限判定：
 *  1. API 权限用"路径模式 -> 权限码"表匹配，避免每个 Controller 方法写注解、也避免漏配；
 *  2. 数据权限、字段权限、导出权限由业务代码调用 CurrentUser 上的方法判定；
 *  3. 权限表 60 秒缓存，改完角色最多一分钟生效。
 */
@Service
public class PermissionService {

    private static final Logger log = LoggerFactory.getLogger(PermissionService.class);

    private final SysPermissionRepository permissions;

    private volatile List<Rule> ruleCache = List.of();
    private volatile long loadedAt = 0;

    public PermissionService(SysPermissionRepository permissions) {
        this.permissions = permissions;
    }

    private record Rule(String code, String method, Pattern pattern) {
    }

    /** 该方法是否允许访问：没有匹配到任何规则视为"仅需登录"，匹配到则要求持有对应权限码。 */
    public boolean allowed(CurrentUser user, String method, String path) {
        if (user == null) return false;
        if (user.isAdmin()) return true;
        for (Rule rule : rules()) {
            if (rule.method() != null && !rule.method().equalsIgnoreCase(method)) continue;
            if (!rule.pattern().matcher(path).matches()) continue;
            if (user.has(rule.code())) return true;
            log.debug("拒绝访问 path={} method={} 需要 {}", path, method, rule.code());
            return false;
        }
        return true;
    }

    /** 当前用户可见的菜单/页面编码，前端据此渲染导航 */
    public List<String> visibleMenus(CurrentUser user) {
        List<String> out = new ArrayList<>();
        if (user == null) return out;
        for (String code : user.permissions()) {
            if (code.startsWith("menu:") || code.startsWith("page:")) out.add(code);
        }
        return out;
    }

    public void refresh() {
        loadedAt = 0;
        rules();
    }

    private List<Rule> rules() {
        long now = System.currentTimeMillis();
        if (now - loadedAt < 60_000 && !ruleCache.isEmpty()) return ruleCache;
        List<Rule> built = new ArrayList<>();
        for (SysPermission p : permissions.findByType(SysPermission.API)) {
            if (p.getApiPattern() == null || p.getApiPattern().isBlank()) continue;
            String method = (p.getMethod() == null || p.getMethod().isBlank()) ? null : p.getMethod();
            built.add(new Rule(p.getCode(), method, Pattern.compile(antToRegex(p.getApiPattern()))));
        }
        // 具体规则优先于通配规则：/api/mail/campaigns/*/send 必须排在 /api/mail/** 前面
        built.sort((a, b) -> Integer.compare(b.pattern().pattern().length(), a.pattern().pattern().length()));
        ruleCache = built;
        loadedAt = now;
        return built;
    }

    /** /api/customer/** -> ^/api/customer/.*$ ；/api/leads/{id} 这种也支持 */
    static String antToRegex(String ant) {
        StringBuilder sb = new StringBuilder("^");
        String[] parts = ant.split("/", -1);
        for (int i = 0; i < parts.length; i++) {
            String part = parts[i];
            if (i > 0) sb.append('/');
            if ("**".equals(part)) {
                sb.append(".*");
            } else if (part.startsWith("{")) {
                sb.append("[^/]+");
            } else {
                sb.append(Pattern.quote(part));
            }
        }
        sb.append("$");
        return sb.toString().replace("/.*$", "(/.*)?$");
    }

    public Map<String, Object> describe() {
        return Map.of("rules", rules().size(), "loadedAt", loadedAt);
    }

    /** 权限变更后调用，清掉缓存 */
    private final Map<String, Boolean> dummy = new ConcurrentHashMap<>();
}
