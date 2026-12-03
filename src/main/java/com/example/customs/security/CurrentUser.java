package com.example.customs.security;

import java.util.Set;

/**
 * 当前请求的登录用户快照。字段权限判断靠 permissions 里的 field:* 编码，
 * 数据范围判断靠 data:all / data:own。
 */
public record CurrentUser(Long id, String username, String displayName, String department,
                          Set<String> roles, Set<String> permissions) {

    public boolean has(String code) {
        return permissions.contains(code);
    }

    public boolean isAdmin() {
        return roles.contains("ADMIN") || permissions.contains("*");
    }

    /** 数据范围：没有 data:all 就只能看自己的客户 */
    public boolean canSeeAllData() {
        return isAdmin() || has(Permissions.DATA_ALL);
    }

    /** 字段权限：无权限时返回脱敏值 */
    public String maskIfDenied(String fieldCode, String value, String masked) {
        if (value == null || value.isBlank()) return value;
        return has(fieldCode) ? value : masked;
    }
}
