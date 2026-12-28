package com.ruoyi.config;

import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.core.page.TableDataInfo;
import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;

/** The RuoYi UI uses AjaxResult and TableDataInfo. V2 API aliases retain the old payload shape. */
@RestControllerAdvice(basePackages = "com.ruoyi.web.controller.wuye")
public class RuoYiResponseAdvice implements ResponseBodyAdvice<Object> {
    @Override
    public boolean supports(MethodParameter type, Class<? extends HttpMessageConverter<?>> converter) {
        return true;
    }

    @Override
    public Object beforeBodyWrite(Object body, MethodParameter type, MediaType content,
            Class<? extends HttpMessageConverter<?>> converter, ServerHttpRequest request, ServerHttpResponse response) {
        if (!request.getURI().getPath().startsWith("/api/wuye/") || body instanceof TableDataInfo
                || body instanceof AjaxResult || !MediaType.APPLICATION_JSON.isCompatibleWith(content)) return body;
        return AjaxResult.success(body);
    }
}
