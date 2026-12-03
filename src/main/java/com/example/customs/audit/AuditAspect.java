package com.example.customs.audit;

import com.example.customs.security.CurrentUser;
import com.example.customs.security.UserContext;
import jakarta.servlet.http.HttpServletRequest;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.LocalDateTime;
import java.util.Arrays;

/**
 * 审计切面：记录"谁、什么时候、对什么、做了什么、结果如何"。
 * 审计失败绝不影响业务，所以整段包在 try/catch 里。
 */
@Aspect
@Component
public class AuditAspect {

    private static final Logger log = LoggerFactory.getLogger(AuditAspect.class);
    private static final int MAX_DETAIL = 1500;

    private final AuditLogRepository repository;

    public AuditAspect(AuditLogRepository repository) {
        this.repository = repository;
    }

    @Around("@annotation(audited)")
    public Object around(ProceedingJoinPoint pjp, Audited audited) throws Throwable {
        AuditLog entry = new AuditLog();
        entry.setAction(audited.action());
        entry.setTargetType(audited.targetType());
        entry.setCreatedAt(LocalDateTime.now());
        CurrentUser user = UserContext.get();
        if (user != null) {
            entry.setUserId(user.id());
            entry.setUsername(user.username());
        }
        HttpServletRequest request = currentRequest();
        if (request != null) entry.setIp(clientIp(request));
        entry.setDetail(summarize(pjp.getArgs()));

        try {
            Object result = pjp.proceed();
            entry.setResult("OK");
            return result;
        } catch (Throwable t) {
            entry.setResult("FAIL");
            entry.setError(truncate(t.getMessage(), 280));
            throw t;
        } finally {
            try {
                repository.save(entry);
            } catch (Exception e) {
                log.warn("审计日志写入失败 action={} err={}", audited.action(), e.getMessage());
            }
        }
    }

    private static String summarize(Object[] args) {
        if (args == null || args.length == 0) return "";
        String s = Arrays.stream(args)
                .filter(a -> !(a instanceof HttpServletRequest))
                .map(String::valueOf)
                .reduce((a, b) -> a + " | " + b)
                .orElse("");
        return truncate(s, MAX_DETAIL);
    }

    private static String truncate(String s, int max) {
        if (s == null) return null;
        return s.length() <= max ? s : s.substring(0, max) + "…";
    }

    private static HttpServletRequest currentRequest() {
        var attrs = RequestContextHolder.getRequestAttributes();
        return attrs instanceof ServletRequestAttributes sra ? sra.getRequest() : null;
    }

    private static String clientIp(HttpServletRequest request) {
        String xff = request.getHeader("X-Forwarded-For");
        if (xff != null && !xff.isBlank()) return xff.split(",")[0].trim();
        return request.getRemoteAddr();
    }
}
