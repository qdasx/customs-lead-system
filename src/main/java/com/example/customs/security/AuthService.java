package com.example.customs.security;

import com.example.customs.ApiException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 登录与会话：签发不透明 token（不做 JWT，是因为要支持"管理员强制下线"和"登录设备列表"，
 * 无状态令牌反而做不到）。token 落库，过期或吊销即失效。
 */
@Service
public class AuthService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final SysUserRepository users;
    private final SysUserRoleRepository userRoles;
    private final SysRoleRepository roles;
    private final SysRolePermissionRepository rolePermissions;
    private final AuthSessionRepository sessions;
    private final PasswordHasher hasher;

    @Value("${app.security.session-hours:12}")
    private int sessionHours;

    @Value("${app.security.max-sessions:5}")
    private int maxSessions;

    public AuthService(SysUserRepository users, SysUserRoleRepository userRoles, SysRoleRepository roles,
                       SysRolePermissionRepository rolePermissions, AuthSessionRepository sessions,
                       PasswordHasher hasher) {
        this.users = users;
        this.userRoles = userRoles;
        this.roles = roles;
        this.rolePermissions = rolePermissions;
        this.sessions = sessions;
        this.hasher = hasher;
    }

    @Transactional
    public Map<String, Object> login(String username, String rawPassword, String ip, String userAgent) {
        if (username == null || username.isBlank() || rawPassword == null || rawPassword.isBlank()) {
            throw ApiException.badRequest("用户名和密码不能为空");
        }
        SysUser user = users.findByUsername(username.trim())
                .orElseThrow(() -> ApiException.badRequest("用户名或密码错误"));
        if (SysUser.DISABLED.equals(user.getStatus())) {
            throw ApiException.badRequest("账号已停用，请联系管理员");
        }
        if (!hasher.matches(rawPassword, user.getPasswordHash())) {
            throw ApiException.badRequest("用户名或密码错误");
        }

        // 设备数上限：超出时踢掉最早登录的那台，避免 token 无限堆积
        List<AuthSession> live = sessions.findByUserIdAndRevokedFalse(user.getId());
        if (live.size() >= maxSessions) {
            live.sort(Comparator.comparing(AuthSession::getCreatedAt,
                    Comparator.nullsFirst(Comparator.naturalOrder())));
            int needKick = live.size() - maxSessions + 1;
            for (int i = 0; i < needKick && i < live.size(); i++) {
                AuthSession old = live.get(i);
                old.setRevoked(true);
                sessions.save(old);
            }
        }

        AuthSession session = new AuthSession();
        session.setToken(UUID.randomUUID().toString().replace("-", "") + randomSuffix());
        session.setUserId(user.getId());
        session.setUsername(user.getUsername());
        session.setIp(ip);
        session.setUserAgent(userAgent == null ? "" : userAgent.substring(0, Math.min(userAgent.length(), 300)));
        session.setCreatedAt(LocalDateTime.now());
        session.setExpiresAt(LocalDateTime.now().plusHours(Math.max(sessionHours, 1)));
        sessions.save(session);

        user.setLastLoginAt(LocalDateTime.now());
        users.save(user);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("token", session.getToken());
        out.put("expiresAt", session.getExpiresAt().toString());
        out.put("user", userView(user));
        out.put("roles", rolesOf(user.getId()));
        out.put("permissions", permissionsOf(user.getId()));
        out.put("mustChangePassword", user.isMustChangePassword());
        return out;
    }

    @Transactional
    public void logout(String token) {
        if (token == null) return;
        sessions.findById(token).ifPresent(s -> {
            s.setRevoked(true);
            sessions.save(s);
        });
    }

    public CurrentUser current(String token) {
        if (token == null || token.isBlank()) throw ApiException.badRequest("未登录");
        AuthSession session = sessions.findByTokenAndRevokedFalse(token)
                .orElseThrow(() -> new ApiException(401, "登录已失效，请重新登录"));
        if (session.getExpiresAt() != null && session.getExpiresAt().isBefore(LocalDateTime.now())) {
            session.setRevoked(true);
            sessions.save(session);
            throw new ApiException(401, "登录已过期，请重新登录");
        }
        SysUser user = users.findById(session.getUserId())
                .orElseThrow(() -> new ApiException(401, "账号不存在"));
        if (SysUser.DISABLED.equals(user.getStatus())) throw new ApiException(401, "账号已停用");
        return new CurrentUser(user.getId(), user.getUsername(), user.getDisplayName(), user.getDepartment(),
                rolesOf(user.getId()), permissionsOf(user.getId()));
    }

    public Set<String> rolesOf(Long userId) {
        Set<String> codes = new LinkedHashSet<>();
        for (SysUserRole ur : userRoles.findByUserId(userId)) {
            roles.findById(ur.getRoleId()).ifPresent(r -> codes.add(r.getCode()));
        }
        return codes;
    }

    public Set<String> permissionsOf(Long userId) {
        List<Long> roleIds = new ArrayList<>();
        for (SysUserRole ur : userRoles.findByUserId(userId)) roleIds.add(ur.getRoleId());
        Set<String> codes = new LinkedHashSet<>();
        if (roleIds.isEmpty()) return codes;
        for (SysRolePermission rp : rolePermissions.findByRoleIdIn(roleIds)) {
            codes.add(rp.getPermissionCode());
        }
        return codes;
    }

    public List<Map<String, Object>> activeSessions(Long userId) {
        List<Map<String, Object>> list = new ArrayList<>();
        for (AuthSession s : sessions.findByUserIdAndRevokedFalse(userId)) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("tokenTail", s.getToken().length() > 8 ? "…" + s.getToken().substring(s.getToken().length() - 8) : s.getToken());
            m.put("ip", s.getIp());
            m.put("userAgent", s.getUserAgent());
            m.put("createdAt", s.getCreatedAt() == null ? "" : s.getCreatedAt().toString());
            m.put("expiresAt", s.getExpiresAt() == null ? "" : s.getExpiresAt().toString());
            list.add(m);
        }
        return list;
    }

    public void revoke(String token) {
        sessions.findById(token).ifPresent(s -> {
            s.setRevoked(true);
            sessions.save(s);
        });
    }

    @Transactional
    public void changePassword(Long userId, String oldPassword, String newPassword) {
        if (newPassword == null || newPassword.length() < 8) {
            throw ApiException.badRequest("新密码至少 8 位");
        }
        SysUser user = users.findById(userId).orElseThrow(() -> ApiException.notFound("账号不存在"));
        if (!hasher.matches(oldPassword, user.getPasswordHash())) {
            throw ApiException.badRequest("原密码不正确");
        }
        user.setPasswordHash(hasher.hash(newPassword));
        user.setMustChangePassword(false);
        users.save(user);
        // 改密后所有会话失效，强制重新登录
        for (AuthSession s : sessions.findByUserIdAndRevokedFalse(userId)) {
            s.setRevoked(true);
            sessions.save(s);
        }
    }

    public Map<String, Object> userView(SysUser u) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", u.getId());
        m.put("username", u.getUsername());
        m.put("displayName", u.getDisplayName());
        m.put("email", u.getEmail());
        m.put("phone", u.getPhone());
        m.put("department", u.getDepartment());
        m.put("status", u.getStatus());
        m.put("lastLoginAt", u.getLastLoginAt() == null ? "" : u.getLastLoginAt().toString());
        return m;
    }

    private static String randomSuffix() {
        byte[] b = new byte[4];
        RANDOM.nextBytes(b);
        StringBuilder sb = new StringBuilder();
        for (byte x : b) sb.append(String.format("%02x", x));
        return sb.toString();
    }
}
