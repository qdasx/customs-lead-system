package com.example.customs.security;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * 权限清单初始化：权限点写在代码里（版本可追溯），启动时补齐缺的行；
 * 角色和内置管理员只在库里没有时创建，避免覆盖线上改过的授权。
 */
@Component
public class SecuritySeed implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(SecuritySeed.class);
    private static final String DEFAULT_ADMIN = "admin";
    private static final String DEFAULT_PASSWORD = "Admin@12345";

    private final SysPermissionRepository permissions;
    private final SysRoleRepository roles;
    private final SysRolePermissionRepository rolePermissions;
    private final SysUserRepository users;
    private final SysUserRoleRepository userRoles;
    private final PasswordHasher hasher;

    public SecuritySeed(SysPermissionRepository permissions, SysRoleRepository roles,
                        SysRolePermissionRepository rolePermissions, SysUserRepository users,
                        SysUserRoleRepository userRoles, PasswordHasher hasher) {
        this.permissions = permissions;
        this.roles = roles;
        this.rolePermissions = rolePermissions;
        this.users = users;
        this.userRoles = userRoles;
        this.hasher = hasher;
    }

    private record P(String code, String name, String type, String pattern, String method) {
    }

    private static List<P> catalog() {
        List<P> list = new ArrayList<>();
        // 数据范围
        list.add(new P(Permissions.DATA_ALL, "查看全部数据", SysPermission.DATA, null, null));

        // 客户资源中心
        list.add(new P(Permissions.CUSTOMER_READ, "查看客户", SysPermission.API, "/api/customer/**", "GET"));
        list.add(new P(Permissions.CUSTOMER_WRITE, "新增/修改客户", SysPermission.API, "/api/customer/**", "POST"));
        list.add(new P(Permissions.CUSTOMER_WRITE, "新增/修改客户", SysPermission.API, "/api/customer/**", "PUT"));
        list.add(new P(Permissions.CUSTOMER_WRITE, "新增/修改客户", SysPermission.API, "/api/customer/**", "PATCH"));
        list.add(new P(Permissions.CUSTOMER_DELETE, "删除客户", SysPermission.API, "/api/customer/**", "DELETE"));
        list.add(new P(Permissions.CUSTOMER_MERGE, "合并客户", SysPermission.API, "/api/customer/merge", "POST"));
        list.add(new P(Permissions.CUSTOMER_ASSIGN, "分配客户", SysPermission.API, "/api/customer/*/assign", "POST"));
        list.add(new P(Permissions.CUSTOMER_IMPORT, "导入客户", SysPermission.API, "/api/customer/import", "POST"));
        list.add(new P(Permissions.CUSTOMER_EXPORT, "导出客户", SysPermission.EXPORT, "/api/customer/export", "GET"));
        list.add(new P(Permissions.FIELD_CONTACT_EMAIL, "查看联系人邮箱", SysPermission.FIELD, null, null));
        list.add(new P(Permissions.FIELD_CONTACT_PHONE, "查看联系人电话", SysPermission.FIELD, null, null));

        // 跟进
        list.add(new P("api:followup:read", "查看跟进记录", SysPermission.API, "/api/follow-ups/**", "GET"));
        list.add(new P("api:followup:write", "新增跟进记录", SysPermission.API, "/api/follow-ups/**", "POST"));

        // 线索采集中心（海关数据）
        list.add(new P(Permissions.TRADE_READ, "查看海关数据", SysPermission.API, "/api/local/**", "GET"));
        list.add(new P(Permissions.TRADE_SEED, "执行数据采集", SysPermission.API, "/api/local/**", "POST"));
        list.add(new P("api:lead:read", "查看线索", SysPermission.API, "/api/leads/**", "GET"));
        list.add(new P("api:lead:write", "维护线索", SysPermission.API, "/api/leads/**", "POST"));
        list.add(new P("api:lead:write", "维护线索", SysPermission.API, "/api/leads/**", "PATCH"));
        list.add(new P("api:lead:write", "维护线索", SysPermission.API, "/api/leads/**", "DELETE"));

        // 邮件营销中心
        list.add(new P(Permissions.MAIL_READ, "查看邮件任务", SysPermission.API, "/api/mail/**", "GET"));
        list.add(new P(Permissions.MAIL_WRITE, "创建/修改邮件任务", SysPermission.API, "/api/mail/**", "POST"));
        list.add(new P(Permissions.MAIL_WRITE, "创建/修改邮件任务", SysPermission.API, "/api/mail/**", "PUT"));
        list.add(new P(Permissions.MAIL_WRITE, "创建/修改邮件任务", SysPermission.API, "/api/mail/**", "PATCH"));
        list.add(new P(Permissions.MAIL_WRITE, "创建/修改邮件任务", SysPermission.API, "/api/mail/**", "DELETE"));
        list.add(new P(Permissions.MAIL_SEND, "发送邮件", SysPermission.API, "/api/mail/campaigns/*/send", "POST"));
        list.add(new P(Permissions.MAIL_SEND, "暂停/恢复任务", SysPermission.API, "/api/mail/campaigns/*/pause", "POST"));
        list.add(new P(Permissions.MAIL_TEMPLATE, "管理邮件模板", SysPermission.API, "/api/mail/templates/**", null));

        // 数据看板
        list.add(new P("api:dashboard:read", "查看数据看板", SysPermission.API, "/api/dashboard/**", "GET"));

        // 系统管理
        list.add(new P(Permissions.USER_MANAGE, "账号管理", SysPermission.API, "/api/users/**", null));
        list.add(new P(Permissions.ROLE_MANAGE, "角色权限管理", SysPermission.API, "/api/roles/**", null));
        list.add(new P(Permissions.AUDIT_READ, "查看操作日志", SysPermission.API, "/api/audit/**", "GET"));
        list.add(new P(Permissions.SETTINGS_MANAGE, "系统设置", SysPermission.API, "/api/settings/**", null));

        // 菜单 / 页面
        list.add(new P(Permissions.MENU_CUSTOMER, "客户资源中心", SysPermission.MENU, null, null));
        list.add(new P(Permissions.MENU_MAIL, "邮件营销中心", SysPermission.MENU, null, null));
        list.add(new P(Permissions.MENU_SYSTEM, "系统管理", SysPermission.MENU, null, null));
        list.add(new P(Permissions.PAGE_CUSTOMER_LIST, "客户列表页", SysPermission.PAGE, null, null));
        list.add(new P(Permissions.PAGE_CAMPAIGN_LIST, "邮件任务页", SysPermission.PAGE, null, null));
        return list;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        int added = 0;
        for (P p : catalog()) {
            if (permissions.findByCode(p.code()).isPresent()) continue;
            SysPermission entity = new SysPermission();
            entity.setCode(p.code());
            entity.setName(p.name());
            entity.setType(p.type());
            entity.setApiPattern(p.pattern());
            entity.setMethod(p.method());
            permissions.save(entity);
            added++;
        }
        if (added > 0) log.info("已补齐 {} 个权限点", added);

        SysRole admin = ensureRole("ADMIN", "系统管理员", "全部权限");
        SysRole sales = ensureRole("SALES", "业务员", "客户、邮件、海关数据");
        SysRole viewer = ensureRole("VIEWER", "只读用户", "只能查看，邮箱电话脱敏");

        Set<String> all = new LinkedHashSet<>();
        catalog().forEach(p -> all.add(p.code()));
        grant(admin, all);

        grant(sales, Set.of(
                Permissions.CUSTOMER_READ, Permissions.CUSTOMER_WRITE, Permissions.CUSTOMER_IMPORT,
                Permissions.CUSTOMER_ASSIGN, "api:followup:read", "api:followup:write",
                Permissions.FIELD_CONTACT_EMAIL, Permissions.FIELD_CONTACT_PHONE,
                Permissions.TRADE_READ, Permissions.TRADE_SEED,
                "api:lead:read", "api:lead:write",
                Permissions.MAIL_READ, Permissions.MAIL_WRITE, Permissions.MAIL_SEND, Permissions.MAIL_TEMPLATE,
                "api:dashboard:read",
                Permissions.MENU_CUSTOMER, Permissions.MENU_MAIL,
                Permissions.PAGE_CUSTOMER_LIST, Permissions.PAGE_CAMPAIGN_LIST));

        grant(viewer, Set.of(
                Permissions.CUSTOMER_READ, Permissions.TRADE_READ, "api:lead:read",
                Permissions.MAIL_READ, "api:dashboard:read",
                Permissions.MENU_CUSTOMER, Permissions.MENU_MAIL,
                Permissions.PAGE_CUSTOMER_LIST, Permissions.PAGE_CAMPAIGN_LIST));

        if (!users.existsByUsername(DEFAULT_ADMIN)) {
            SysUser adminUser = new SysUser();
            adminUser.setUsername(DEFAULT_ADMIN);
            adminUser.setDisplayName("系统管理员");
            adminUser.setPasswordHash(hasher.hash(DEFAULT_PASSWORD));
            adminUser.setStatus(SysUser.ACTIVE);
            adminUser.setMustChangePassword(true);
            adminUser.setCreatedAt(LocalDateTime.now());
            adminUser.setDepartment("管理部");
            users.save(adminUser);
            userRoles.save(new SysUserRole(adminUser.getId(), admin.getId()));
            log.warn("已创建默认管理员 {}，初始密码 {}，首次登录后必须修改", DEFAULT_ADMIN, DEFAULT_PASSWORD);
        }
        log.info("权限初始化完成：权限点 {} 个", permissions.count());
    }

    private SysRole ensureRole(String code, String name, String desc) {
        Optional<SysRole> existing = roles.findByCode(code);
        if (existing.isPresent()) return existing.get();
        SysRole role = new SysRole();
        role.setCode(code);
        role.setName(name);
        role.setDescription(desc);
        return roles.save(role);
    }

    private void grant(SysRole role, Set<String> codes) {
        if (!rolePermissions.findByRoleIdIn(List.of(role.getId())).isEmpty()) return;
        for (String code : codes) {
            rolePermissions.save(new SysRolePermission(role.getId(), code));
        }
    }
}
