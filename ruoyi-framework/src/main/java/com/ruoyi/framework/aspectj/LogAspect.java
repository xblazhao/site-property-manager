package com.ruoyi.framework.aspectj;

import com.ruoyi.common.annotation.Log;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.system.mapper.SysOperLogMapper;
import jakarta.servlet.http.HttpServletRequest;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** RuoYi @Log with request/response body capture intentionally disabled for customer and finance data. */
@Aspect
@Component
public class LogAspect {
    private final SysOperLogMapper mapper;
    private final HttpServletRequest request;

    public LogAspect(SysOperLogMapper mapper, HttpServletRequest request) {
        this.mapper = mapper;
        this.request = request;
    }

    @Around("@annotation(log)")
    public Object around(ProceedingJoinPoint point, Log log) throws Throwable {
        long start = System.nanoTime();
        int status = 1;
        try {
            Object result = point.proceed();
            status = 0;
            return result;
        } finally {
            try {
                LoginUser login = SecurityUtils.getLoginUser();
                String uri = request.getRequestURI();
                mapper.insertOperlog(log.title(), log.businessType().ordinal(), point.getSignature().toShortString(),
                        request.getMethod(), login.getUsername(), uri.substring(0, Math.min(255, uri.length())),
                        request.getRemoteAddr(), status, (System.nanoTime() - start) / 1_000_000);
            } catch (Exception e) {
                LoggerFactory.getLogger(LogAspect.class).error("若依审计写入失败，请核对业务操作日志", e);
            }
        }
    }
}
