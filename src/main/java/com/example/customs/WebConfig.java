package com.example.customs;

import com.example.customs.security.AuthInterceptor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 拦截器装配：
 *  - AuthInterceptor：登录态 + 接口权限（app.security.enabled 控制，部署必开）
 *  - TokenInterceptor：采集/设置类接口的静态令牌（app.api.token，内网分享时用）
 */
@Configuration
public class WebConfig implements WebMvcConfigurer {

    private final TokenInterceptor tokenInterceptor;
    private final AuthInterceptor authInterceptor;

    public WebConfig(TokenInterceptor tokenInterceptor, AuthInterceptor authInterceptor) {
        this.tokenInterceptor = tokenInterceptor;
        this.authInterceptor = authInterceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(authInterceptor)
                .addPathPatterns("/api/**")
                .order(0);

        registry.addInterceptor(tokenInterceptor)
                .addPathPatterns("/api/local/trade/seed/**", "/api/settings/**", "/api/leads/**")
                .order(1);
    }
}
