package com.example.customs.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.io.IOException;

/**
 * 登录 + 接口权限拦截。
 * app.security.enabled=false 时整条链路放行（本地开发免登录），部署前必须置 true。
 */
@Component
public class AuthInterceptor implements HandlerInterceptor {

    private final AuthService authService;
    private final PermissionService permissionService;

    @Value("${app.security.enabled:false}")
    private boolean enabled;

    public AuthInterceptor(AuthService authService, PermissionService permissionService) {
        this.authService = authService;
        this.permissionService = permissionService;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws IOException {
        if (!enabled) return true;
        String path = request.getRequestURI();
        String method = request.getMethod();

        if (isPublic(path)) return true;

        String token = resolveToken(request);
        if (token == null || token.isBlank()) {
            return deny(response, 401, "未登录或登录已失效");
        }
        CurrentUser user;
        try {
            user = authService.current(token);
        } catch (Exception e) {
            return deny(response, 401, e.getMessage() == null ? "登录已失效" : e.getMessage());
        }
        if (!permissionService.allowed(user, method, path)) {
            return deny(response, 403, "没有该操作权限：" + method + " " + path);
        }
        UserContext.set(user);
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        UserContext.clear();
    }

    private boolean isPublic(String path) {
        return path.startsWith("/api/auth/login")
                || path.startsWith("/api/public/")
                || path.startsWith("/h2-console")
                || path.equals("/")
                || path.startsWith("/index.html")
                || path.startsWith("/assets/")
                || path.startsWith("/css/")
                || path.startsWith("/js/")
                || path.equals("/favicon.ico");
    }

    private String resolveToken(HttpServletRequest request) {
        String auth = request.getHeader("Authorization");
        if (auth != null && auth.startsWith("Bearer ")) return auth.substring(7).trim();
        String header = request.getHeader("X-Auth-Token");
        if (header != null && !header.isBlank()) return header.trim();
        return request.getParameter("token");
    }

    private boolean deny(HttpServletResponse response, int status, String message) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write("{\"status\":" + status + ",\"message\":\"" + message.replace("\"", "'") + "\"}");
        return false;
    }
}
