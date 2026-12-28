package com.property.wuye.util;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.StreamReadConstraints;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.Map;

/** Bound nesting and numeric inputs while accepting the upload size allowed by HttpSupport. */
public final class Json {
    private static final ObjectMapper JSON = new ObjectMapper(JsonFactory.builder()
            .streamReadConstraints(StreamReadConstraints.builder().maxNestingDepth(32).maxNumberLength(64).build())
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build())
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS);

    private Json() {}

    public static String stringify(Object value) {
        try {
            return JSON.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("无法生成响应数据", e);
        }
    }

    public static Map<String, Object> parseObject(String text) {
        try {
            Map<String, Object> value = JSON.readValue(text, new TypeReference<>() {});
            if (value == null) throw new IllegalArgumentException("请求必须是 JSON 对象");
            return value;
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("请求 JSON 格式或长度不正确");
        }
    }
}
