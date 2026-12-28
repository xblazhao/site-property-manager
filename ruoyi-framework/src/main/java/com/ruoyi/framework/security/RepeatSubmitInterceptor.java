package com.ruoyi.framework.security;

import com.ruoyi.common.utils.SecurityUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Short-lived per-user request IDs for network retries. Business invariants remain authoritative in MySQL.
 * Concurrent double-clicks on the same operation share an in-flight lock even with different request IDs.
 */
@Component
@ConditionalOnProperty(name="token.store", havingValue="redis")
public class RepeatSubmitInterceptor implements HandlerInterceptor, WebMvcConfigurer {
    public static class Repeat extends RuntimeException {}
    private static final String LOCK = RepeatSubmitInterceptor.class.getName();
    private static final DefaultRedisScript<Long> RELEASE = new DefaultRedisScript<>(
            "if redis.call('get',KEYS[1])==ARGV[1] then return redis.call('del',KEYS[1]) end; return 0",Long.class);
    private final StringRedisTemplate redis;
    public RepeatSubmitInterceptor(StringRedisTemplate redis) { this.redis = redis; }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this).addPathPatterns("/api/wuye/**","/api/records/**","/api/approvals/**","/api/workflow-definitions/**");
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!Set.of("POST","PUT","DELETE").contains(request.getMethod())) return true;
        String requestId = request.getHeader("X-Request-Id");
        if (requestId == null) return true; // Compatible V2 clients have no request identifier.
        if (!requestId.matches("[A-Za-z0-9_-]{16,64}")) throw new IllegalArgumentException("请求标识无效");
        String user = SecurityUtils.getUserId().toString();
        String lock = "wuye:inflight:" + user + ":" + request.getMethod() + ":" + request.getRequestURI();
        if (!Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(lock, requestId, Duration.ofSeconds(60)))) throw new Repeat();
        try {
            if (!Boolean.TRUE.equals(redis.opsForValue().setIfAbsent("wuye:request:" + user + ":" + requestId,
                    "1", Duration.ofMinutes(10)))) throw new Repeat();
            request.setAttribute(LOCK, lock);
            return true;
        } catch (RuntimeException failure) {
            redis.execute(RELEASE, List.of(lock), requestId);
            throw failure;
        }
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        if (request.getAttribute(LOCK) instanceof String lock) {
            redis.execute(RELEASE, List.of(lock), request.getHeader("X-Request-Id"));
        }
    }
}
