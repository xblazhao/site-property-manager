package com.ruoyi.framework.web.exception;

import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.framework.web.service.LoginChallengeService;
import java.util.NoSuchElementException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.servlet.NoHandlerFoundException;

/** RuoYi AjaxResult plus the legacy error field and HTTP status used by existing clients. */
@RestControllerAdvice
public class GlobalExceptionHandler {
    private static final Logger LOG = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private ResponseEntity<AjaxResult> error(int status, String message) {
        var result = AjaxResult.error(status, message);
        result.put("error", message);
        return ResponseEntity.status(status).body(result);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<AjaxResult> handle(Exception e) {
        if (e instanceof com.ruoyi.framework.security.RepeatSubmitInterceptor.Repeat) return error(409, "请求已受理，请勿重复提交");
        if (e instanceof LoginChallengeService.Busy) {
            return ResponseEntity.status(429).header("Retry-After", "60").body(error(429, "操作过于频繁，请一分钟后重试").getBody());
        }
        if (e instanceof org.springframework.dao.DataAccessException) return error(503, "数据或缓存服务暂时不可用");
        if (e instanceof BadCredentialsException) return error(401, e.getMessage());
        if (e instanceof AccessDeniedException) return error(403, "没有该模块的访问权限");
        if (e instanceof SecurityException) return error(403, e.getMessage());
        if (e instanceof NoSuchElementException || e instanceof NoHandlerFoundException) return error(404, "记录或接口不存在");
        if (e instanceof HttpRequestMethodNotSupportedException) return error(405, "不支持的操作");
        if (e instanceof HttpMessageNotReadableException || e instanceof MissingServletRequestParameterException
                || e instanceof NumberFormatException) return error(400, "请求参数格式错误");
        if (e instanceof IllegalArgumentException || e instanceof IllegalStateException) return error(400, e.getMessage());
        LOG.error("HTTP 请求处理失败", e);
        return error(500, "服务器处理失败");
    }
}
