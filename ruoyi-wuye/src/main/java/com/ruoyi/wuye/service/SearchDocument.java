package com.ruoyi.wuye.service;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.ruoyi.wuye.util.RecordValues.month;
import static com.ruoyi.wuye.util.RecordValues.str;

/** Positive field list. Excludes people, credentials, attachments, contacts, amounts, bank data and free-form notes. */
public record SearchDocument(String module, String id, String projectId, String title, String code,
                             String category, String status, String period) {
    private static final Map<String,List<String>> FIELDS = Map.ofEntries(
            Map.entry("workOrders", List.of("title")),
            Map.entry("inspections", List.of("location")),
            Map.entry("propertyContracts", List.of("contractName")),
            Map.entry("propertyFees", List.of("roomName","category")),
            Map.entry("materialSuppliers", List.of("name")),
            Map.entry("purchases", List.of("materialName")),
            Map.entry("materialPayments", List.of("billNo")),
            Map.entry("inventory", List.of("materialName","spec")),
            Map.entry("stockMovements", List.of("materialName","movement")),
            Map.entry("stocktakes", List.of("materialName")),
            Map.entry("cashierRecords", List.of("businessType","materialName")),
            Map.entry("library", List.of("title"))
    );
    public static Set<String> modules() { return FIELDS.keySet(); }

    static SearchDocument of(String module, Map<String,Object> row) {
        var names = FIELDS.get(module);
        if (names == null) throw new IllegalArgumentException("不支持搜索此模块");
        return new SearchDocument(module, str(row.get("id")), str(row.get("projectId")), combine(row,names),
                combine(row,List.of("contractNo","billNo","orderNo","receiptNo","reference")),
                redact(str(row.get("category"))), redact(str(row.get("status"))), month(row));
    }

    private static String combine(Map<String,Object> row, List<String> fields) {
        return fields.stream().map(key -> redact(str(row.get(key)))).filter(value -> !value.isBlank())
                .distinct().collect(java.util.stream.Collectors.joining(" · "));
    }

    private static String redact(String value) {
        return value.replaceAll("(?<![A-Za-z0-9])[0-9]{7,19}[xX]?(?![A-Za-z0-9])", "***");
    }

    public boolean matches(String keyword) {
        String text = String.join(" ",title,code,category).toLowerCase(java.util.Locale.ROOT);
        for (String word : keyword.toLowerCase(java.util.Locale.ROOT).split("\\s+")) {
            if (!text.contains(word)) return false;
        }
        return true;
    }
}
