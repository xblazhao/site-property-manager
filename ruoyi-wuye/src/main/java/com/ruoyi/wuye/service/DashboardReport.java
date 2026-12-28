package com.ruoyi.wuye.service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import static com.ruoyi.wuye.util.RecordValues.month;
import static com.ruoyi.wuye.util.RecordValues.str;

final class DashboardReport {
    private DashboardReport() {}

    static Map<String, Object> calculate(Function<String, List<Map<String, Object>>> source,
                                          List<Map<String, Object>> organizations, DashboardFilter filter, Set<String> scope) {
        Map<String, Map<String, Object>> byProject = new LinkedHashMap<>();
        for (var org : organizations) {
            String id = str(org.get("id"));
            if (!"项目".equals(org.get("type")) || scope != null && !scope.contains(id)) continue;
            if (!filter.projectId().isEmpty() && !filter.projectId().equals(id)) continue;
            if (!filter.branch().isEmpty() && !filter.branch().equals(org.get("branch"))) continue;
            if (!filter.mode().isEmpty() && !filter.mode().equals(org.get("propertyType"))) continue;
            byProject.put(id, new LinkedHashMap<>(Map.of("id", id, "project", org.get("name"),
                    "type", str(org.get("propertyType")), "branch", str(org.get("branch")))));
        }
        Map<String, Object> total = new LinkedHashMap<>();
        Map<String, Map<String,Object>> history = new java.util.TreeMap<>();
        var from = java.time.YearMonth.parse(filter.fromMonth());
        var to = java.time.YearMonth.parse(filter.toMonth());
        // Single-month reports also show the previous five months, scoped to the same projects.
        var trendStart = from.equals(to) ? from.minusMonths(5) : from;
        for (var period = trendStart; !period.isAfter(to) && history.size() < 120; period = period.plusMonths(1)) {
            history.put(period.toString(), new LinkedHashMap<>(Map.of("month",period.toString())));
        }
        List<String> modules = new ArrayList<>(BusinessService.PAYMENT_MODULES);
        modules.addAll(List.of("propertyFees", "workOrders", "inspections", "cashierRecords", "revenueNew", "revenueOld"));
        for (String module : modules) {
            for (var row : source.apply(module)) {
                var group = byProject.get(str(row.get("projectId")));
                if (group == null) continue;
                String period = month(row);
                var targets = new ArrayList<Map<String,Object>>(3);
                if (filter.includes(period)) {
                    targets.add(group);
                    targets.add(total);
                }
                if (history.containsKey(period)) targets.add(history.get(period));
                for (var target : targets) {
                    switch (module) {
                        case "propertyFees" -> {
                            add(target, "due", row.get("amount"));
                            add(target, "collected", row.get("receivedAmount"));
                            add(target, "arrears", row.get("arrears"));
                        }
                        case "workOrders" -> {
                            add(target, "orders", 1);
                            if (!"已关闭".equals(row.get("status"))) add(target, "openOrders", 1);
                        }
                        case "inspections" -> {
                            if ("待整改".equals(row.get("status"))) add(target, "issues", 1);
                        }
                        case "cashierRecords" -> add(target, "sales", row.get("income"));
                        case "revenueNew", "revenueOld" -> {
                            if (FinanceRules.included(module, row)) {
                                add(target, "income", row.get("income"));
                                add(target, "profit", row.get("profit"));
                            }
                        }
                        default -> {
                            if ("已审批".equals(row.get("status"))) add(target, "expenses", row.get("amount"));
                        }
                    }
                }
            }
        }
        total.put("trend", new ArrayList<>(history.values()));
        total.put("projects", new ArrayList<>(byProject.values()));
        return total;
    }

    private static void add(Map<String, Object> target, String key, Object amount) {
        target.put(key, ((BigDecimal) target.getOrDefault(key, BigDecimal.ZERO)).add(BusinessRules.money(amount)));
    }
}
