package com.example.customs.security;

import com.example.customs.ApiException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 登录、登出、当前用户、会话管理（登录设备） */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;
    private final PermissionService permissionService;

    public AuthController(AuthService authService, PermissionService permissionService) {
        this.authService = authService;
        this.permissionService = permissionService;
    }

    @PostMapping("/login")
    public Map<String, Object> login(@RequestBody Map<String, String> body, HttpServletRequest request) {
        String ip = clientIp(request);
        String ua = request.getHeader("User-Agent");
        return authService.login(body.get("username"), body.get("password"), ip, ua);
    }

    @PostMapping("/logout")
    public Map<String, Object> logout(HttpServletRequest request) {
        authService.logout(resolve(request));
        return Map.of("ok", true);
    }

    @GetMapping("/me")
    public Map<String, Object> me() {
        CurrentUser user = UserContext.require();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", user.id());
        m.put("username", user.username());
        m.put("displayName", user.displayName());
        m.put("department", user.department());
        m.put("roles", user.roles());
        m.put("permissions", user.permissions());
        m.put("menus", permissionService.visibleMenus(user));
        return m;
    }

    @PostMapping("/change-password")
    public Map<String, Object> changePassword(@RequestBody Map<String, String> body) {
        CurrentUser user = UserContext.require();
        authService.changePassword(user.id(), body.get("oldPassword"), body.get("newPassword"));
        return Map.of("ok", true, "message", "密码已修改，请重新登录");
    }

    @GetMapping("/sessions")
    public List<Map<String, Object>> sessions() {
        return authService.activeSessions(UserContext.require().id());
    }

    @DeleteMapping("/sessions/{token}")
    public Map<String, Object> revoke(@PathVariable String token) {
        authService.revoke(token);
        return Map.of("ok", true);
    }

    private String resolve(HttpServletRequest request) {
        String auth = request.getHeader("Authorization");
        if (auth != null && auth.startsWith("Bearer ")) return auth.substring(7).trim();
        String header = request.getHeader("X-Auth-Token");
        if (header != null && !header.isBlank()) return header.trim();
        String param = request.getParameter("token");
        if (param == null) throw ApiException.badRequest("缺少登录令牌");
        return param;
    }

    static String clientIp(HttpServletRequest request) {
        String[] headers = {"X-Forwarded-For", "X-Real-IP", "Proxy-Client-IP"};
        for (String h : headers) {
            String v = request.getHeader(h);
            if (v != null && !v.isBlank() && !"unknown".equalsIgnoreCase(v)) {
                return v.split(",")[0].trim();
            }
        }
        return request.getRemoteAddr();
    }
}
