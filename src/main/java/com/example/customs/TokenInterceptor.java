package com.example.customs;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.io.IOException;

/**
 * 采集/设置/线索接口的令牌校验。
 * app.api.token 留空时放行（本地开发方便），一旦配置，必须带 X-Api-Token 或 ?token=。
 */
@Component
public class TokenInterceptor implements HandlerInterceptor {

    private final SettingsService settings;

    public TokenInterceptor(SettingsService settings) {
        this.settings = settings;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws IOException {
        String expected = settings.apiToken();
        if (expected == null || expected.isBlank()) {
            return true;
        }
        String actual = request.getHeader("X-Api-Token");
        if (actual == null || actual.isBlank()) {
            actual = request.getParameter("token");
        }
        if (expected.equals(actual)) {
            return true;
        }
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write("{\"status\":401,\"message\":\"缺少或错误的 X-Api-Token\"}");
        return false;
    }
}
