package com.example.customs.security;

import com.example.customs.ApiException;
import com.example.customs.PageResult;
import com.example.customs.audit.Audited;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 系统管理：账号、角色、角色权限。
 * 初始化密码只返回一次，管理员线下转达；重置密码同样一次性返回。
 */
@RestController
@RequestMapping("/api")
public class UserAdminController {

    private final SysUserRepository users;
    private final SysRoleRepository roles;
    private final SysUserRoleRepository userRoles;
    private final SysRolePermissionRepository rolePermissions;
    private final SysPermissionRepository permissions;
    private final AuthService authService;
    private final PasswordHasher hasher;

    public UserAdminController(SysUserRepository users, SysRoleRepository roles, SysUserRoleRepository userRoles,
                              SysRolePermissionRepository rolePermissions, SysPermissionRepository permissions,
                              AuthService authService, PasswordHasher hasher) {
        this.users = users;
        this.roles = roles;
        this.userRoles = userRoles;
        this.rolePermissions = rolePermissions;
        this.permissions = permissions;
        this.authService = authService;
        this.hasher = hasher;
    }

    @GetMapping("/users")
    public PageResult<Map<String, Object>> list(@org.springframework.web.bind.annotation.RequestParam(defaultValue = "1") int page,
                                                @org.springframework.web.bind.annotation.RequestParam(defaultValue = "20") int size) {
        int p = Math.max(page, 1);
        var pageable = PageRequest.of(p - 1, Math.min(Math.max(size, 1), 100), Sort.by(Sort.Direction.DESC, "id"));
        return PageResult.of(users.findAll(pageable), p).map(u -> {
            Map<String, Object> m = new LinkedHashMap<>(authService.userView(u));
            m.put("roles", authService.rolesOf(u.getId()));
            m.put("mustChangePassword", u.isMustChangePassword());
            return m;
        });
    }

    @PostMapping("/users")
    @Audited(action = "创建账号", targetType = "user")
    public Map<String, Object> create(@RequestBody Map<String, Object> body) {
        String username = str(body.get("username"));
        if (username.isBlank()) throw ApiException.badRequest("用户名不能为空");
        if (users.existsByUsername(username)) throw ApiException.badRequest("用户名已存在");

        String initial = hasher.randomPassword();
        SysUser user = new SysUser();
        user.setUsername(username);
        user.setDisplayName(str(body.get("displayName")));
        user.setEmail(str(body.get("email")));
        user.setPhone(str(body.get("phone")));
        user.setDepartment(str(body.get("department")));
        user.setPasswordHash(hasher.hash(initial));
        user.setStatus(SysUser.ACTIVE);
        user.setMustChangePassword(true);
        user.setCreatedAt(LocalDateTime.now());
        users.save(user);

        String roleCode = str(body.get("roleCode"));
        final String finalRoleCode = roleCode.isBlank() ? "VIEWER" : roleCode;
        SysRole role = roles.findByCode(finalRoleCode)
                .orElseThrow(() -> ApiException.badRequest("角色不存在：" + finalRoleCode));
        userRoles.save(new SysUserRole(user.getId(), role.getId()));

        Map<String, Object> out = new LinkedHashMap<>(authService.userView(user));
        out.put("initialPassword", initial);
        out.put("message", "初始密码只显示这一次，请让本人登录后立即修改");
        return out;
    }

    @PostMapping("/users/{id}/disable")
    @Audited(action = "停用账号", targetType = "user")
    public Map<String, Object> disable(@PathVariable Long id) {
        SysUser u = users.findById(id).orElseThrow(() -> ApiException.notFound("账号不存在"));
        u.setStatus(SysUser.DISABLED);
        users.save(u);
        return Map.of("id", id, "status", u.getStatus());
    }

    @PostMapping("/users/{id}/enable")
    @Audited(action = "启用账号", targetType = "user")
    public Map<String, Object> enable(@PathVariable Long id) {
        SysUser u = users.findById(id).orElseThrow(() -> ApiException.notFound("账号不存在"));
        u.setStatus(SysUser.ACTIVE);
        users.save(u);
        return Map.of("id", id, "status", u.getStatus());
    }

    @PostMapping("/users/{id}/reset-password")
    @Audited(action = "重置密码", targetType = "user")
    public Map<String, Object> resetPassword(@PathVariable Long id) {
        SysUser u = users.findById(id).orElseThrow(() -> ApiException.notFound("账号不存在"));
        String pwd = hasher.randomPassword();
        u.setPasswordHash(hasher.hash(pwd));
        u.setMustChangePassword(true);
        users.save(u);
        return Map.of("id", id, "initialPassword", pwd);
    }

    @PostMapping("/users/{id}/roles")
    @Audited(action = "调整用户角色", targetType = "user")
    public Map<String, Object> setRoles(@PathVariable Long id, @RequestBody Map<String, List<String>> body) {
        users.findById(id).orElseThrow(() -> ApiException.notFound("账号不存在"));
        List<String> codes = body.getOrDefault("roleCodes", List.of());
        if (codes.isEmpty()) throw ApiException.badRequest("至少保留一个角色");
        userRoles.deleteByUserId(id);
        for (String code : codes) {
            SysRole role = roles.findByCode(code).orElseThrow(() -> ApiException.badRequest("角色不存在：" + code));
            userRoles.save(new SysUserRole(id, role.getId()));
        }
        return Map.of("id", id, "roles", codes);
    }

    @GetMapping("/roles")
    public List<Map<String, Object>> roles() {
        List<Map<String, Object>> out = new ArrayList<>();
        for (SysRole role : roles.findAll()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", role.getId());
            m.put("code", role.getCode());
            m.put("name", role.getName());
            m.put("description", role.getDescription());
            m.put("permissions", rolePermissions.findByRoleIdIn(List.of(role.getId()))
                    .stream().map(SysRolePermission::getPermissionCode).toList());
            out.add(m);
        }
        return out;
    }

    @PostMapping("/roles/{code}/permissions")
    @Audited(action = "调整角色权限", targetType = "role")
    public Map<String, Object> setPermissions(@PathVariable String code, @RequestBody Map<String, List<String>> body) {
        SysRole role = roles.findByCode(code).orElseThrow(() -> ApiException.notFound("角色不存在：" + code));
        List<String> codes = body.getOrDefault("codes", List.of());
        rolePermissions.deleteByRoleId(role.getId());
        for (String c : codes) {
            rolePermissions.save(new SysRolePermission(role.getId(), c));
        }
        return Map.of("code", code, "count", codes.size());
    }

    @GetMapping("/roles/permissions")
    public List<Map<String, Object>> permissionCatalog() {
        List<Map<String, Object>> out = new ArrayList<>();
        for (SysPermission p : permissions.findAll()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("code", p.getCode());
            m.put("name", p.getName());
            m.put("type", p.getType());
            m.put("apiPattern", p.getApiPattern());
            m.put("method", p.getMethod());
            out.add(m);
        }
        return out;
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }
}
