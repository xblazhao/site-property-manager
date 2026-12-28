package com.ruoyi.config;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.StreamReadConstraints;
import com.fasterxml.jackson.databind.DeserializationFeature;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Type;
import org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.RequestBodyAdviceAdapter;

@ControllerAdvice
public class RequestConfiguration extends RequestBodyAdviceAdapter {
    private static final int LIMIT = 14 * 1024 * 1024;

    @Bean
    Jackson2ObjectMapperBuilderCustomizer inputLimits() {
        return builder -> builder.featuresToEnable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS,
                        DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS, JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
                .postConfigurer(mapper -> mapper.getFactory().setStreamReadConstraints(
                        StreamReadConstraints.builder().maxNestingDepth(32).maxNumberLength(64).build()));
    }

    @Override
    public boolean supports(MethodParameter parameter, Type type, Class<? extends HttpMessageConverter<?>> converter) {
        return true;
    }

    @Override
    public HttpInputMessage beforeBodyRead(HttpInputMessage input, MethodParameter parameter, Type type,
                                            Class<? extends HttpMessageConverter<?>> converter) throws IOException {
        if (input.getHeaders().getContentLength() > LIMIT) throw new IllegalArgumentException("请求内容过大");
        byte[] bytes = input.getBody().readNBytes(LIMIT + 1);
        if (bytes.length > LIMIT) throw new IllegalArgumentException("请求内容过大");
        return new HttpInputMessage() {
            final InputStream body = new ByteArrayInputStream(bytes);
            @Override public InputStream getBody() { return body; }
            @Override public HttpHeaders getHeaders() { return input.getHeaders(); }
        };
    }
}
