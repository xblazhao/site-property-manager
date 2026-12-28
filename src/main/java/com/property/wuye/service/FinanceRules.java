package com.property.wuye.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import static com.property.wuye.service.BusinessRules.money;
import static com.property.wuye.service.BusinessRules.round;
import static com.property.wuye.util.RecordValues.number;
import static com.property.wuye.util.RecordValues.month;
import static com.property.wuye.util.RecordValues.str;

/** Recalculate derived values on all write paths, including Excel imports. */
final class FinanceRules {
    private FinanceRules() {}

    // Historical records predate workflow statuses. Only new workflow records need approval.
    static boolean included(String module, Map<String, Object> row) {
        return "已审批".equals(row.get("status"))
                || Set.of("revenueNew", "revenueOld").contains(module) && !row.containsKey("approvalStatus") && !row.containsKey("workflowInstanceId");
    }

    /** Adapt legacy detail rows for the new monthly forms without mutating the stored record. */
    static void describe(String module, Map<String, Object> row) {
        switch (module) {
            case "cashierRecords" -> {
                if (str(row.get("businessType")).isBlank()) row.put("businessType", "历史汇总");
            }
            case "revenueNew" -> {
                if (!row.containsKey("canteenIncome") && !row.containsKey("marketIncome")) {
                    String prefix = market(str(row.get("businessType"))) ? "market" : "canteen";
                    row.put(prefix + "Income", row.get("income"));
                    row.put(prefix + "Expense", row.get("expense"));
                }
            }
            default -> { }
        }
    }

    private static boolean market(String category) {
        return category.contains("超市") || category.contains("小卖部");
    }

    static List<Map<String, Object>> summary(List<Map<String, Object>> sales, Set<String> scope) {
        record Key(String project, String period, String channel) {}
        Map<Key, Map<String, Object>> totals = new java.util.LinkedHashMap<>();
        for (var sale : sales) {
            String project = str(sale.get("projectId"));
            if (scope != null && !scope.contains(project)) continue;
            for (String type : List.of("canteen", "market")) {
                boolean split = sale.containsKey("canteenIncome") || sale.containsKey("marketIncome");
                String channel = str(sale.get("businessType"));
                if (!split && market(channel) != "market".equals(type)) continue;
                if (split) channel = "market".equals(type) ? "小卖部" : "食堂";
                BigDecimal income = money(sale.get(split ? type + "Income" : "income"));
                long count = Math.round(number(sale.get(split ? type + "Count" : "transactions")));
                if (income.signum() == 0 && count == 0) continue;
                Key key = new Key(project, month(sale), "超市".equals(channel) ? "小卖部" : channel);
                var item = totals.computeIfAbsent(key, k -> new HashMap<>(Map.of(
                        "projectId", project, "month", k.period(), "businessType", k.channel(), "id", k.toString())));
                item.put("income", money(item.get("income")).add(income));
                item.put("transactions", count + (long) number(item.get("transactions")));
                long transactions = (long) item.get("transactions");
                item.put("averageSpend", transactions == 0 ? 0 :
                        money(item.get("income")).divide(BigDecimal.valueOf(transactions), 2, RoundingMode.HALF_UP));
            }
        }
        return List.copyOf(totals.values());
    }

    static void revenue(BusinessService store, Map<String, Object> row) {
        String month = str(row.get("month"));
        if (!month.matches("[0-9]{4}-(0[1-9]|1[0-2])")) throw new IllegalArgumentException("请选择报表月份");
        if (store.table("revenueNew").stream().anyMatch(item -> row.get("projectId").equals(item.get("projectId"))
                && month.equals(month(item)) && !item.get("id").equals(row.get("id")) && item.containsKey("approvalStatus"))) {
            throw new IllegalArgumentException("项目每月只能提交一张经营月报，请编辑原单");
        }
        for (String field : List.of("canteenIncome","marketIncome","cashIncome","canteenExpense","marketExpense",
                "laborCost","utilityCost","wasteCost","drainageCost","miscCost","cashierCost",
                "canteenOpening","marketOpening","canteenStock","marketStock")) {
            String value = str(row.get(field));
            if (!value.isBlank() && !value.matches("[0-9]{1,10}([.][0-9]{1,2})?")) {
                throw new IllegalArgumentException("月报金额应为非负数，最多十位整数和两位小数");
            }
        }
        calculateRevenue(row);
    }

    static void calculateRevenue(Map<String, Object> row) {
        double income = sum(row, "canteenIncome", "marketIncome", "cashIncome");
        double expense = sum(row, "canteenExpense", "marketExpense", "laborCost", "utilityCost", "wasteCost",
                "drainageCost", "miscCost", "cashierCost");
        double profit = round(income - expense + sum(row, "canteenStock", "marketStock") - sum(row, "canteenOpening", "marketOpening"));
        double share = number(row.get("companyRatio"));
        if (share < 0 || share > 100) throw new IllegalArgumentException("我方分配比例应在 0 至 100 之间");
        row.put("income", income);
        row.put("expense", expense);
        row.put("profit", profit);
        row.put("distributionAmount", round(profit * share / 100));
        for (String key : List.of("canteen", "market")) {
            double sales = number(row.get(key + "Income"));
            row.put(key + "Margin", sales == 0 ? 0 : round((sales - number(row.get(key + "Expense"))) / sales * 100));
        }
    }

    private static double sum(Map<String, Object> row, String... fields) {
        double total = 0;
        for (String field : fields) total += number(row.get(field));
        return round(total);
    }

    // Settle receipts in the same order as onPaymentApproved. A mixed receipt is split
    // using the actual line amounts, so supermarket spend does not consume a canteen limit.
    static Map<String, Double> splitPayment(Map<String, Object> row, Map<String, Map<String, Object>> purchases, boolean current) {
        double remaining = number(row.get("amount"));
        double market = 0, property = 0;
        for (String id : BusinessRules.purchaseIds(row)) {
            var receipt = purchases.get(id);
            if (receipt == null) continue;
            double total = number(receipt.get("actualAmount"));
            double applied = Math.min(remaining, Math.max(0, total - (current ? number(receipt.get("paidAmount")) : 0)));
            if (applied == 0) continue;
            if ("物业仓库".equals(receipt.get("category"))) {
                property += applied;
            } else if (market(str(receipt.get("category")))) {
                market += applied;
            } else if (receipt.get("items") instanceof List<?> lines && !lines.isEmpty()) {
                double marketLines = 0;
                for (Object item : lines) {
                    if (item instanceof Map<?, ?> line) {
                        String category = str(line.get("category"));
                        if (!market(category) && !category.contains("食堂")) category = str(receipt.get("category"));
                        if (market(category)) marketLines += number(line.get("actualAmount"));
                    }
                }
                market += Math.min(applied, applied * marketLines / total);
            }
            remaining = round(remaining - applied);
            if (remaining <= 0) break;
        }
        return Map.of("market", round(market), "canteen", round(number(row.get("amount")) - round(market) - round(property)));
    }

    static void validateCap(BusinessService store, Map<String, Object> row, String period) {
        if (!period.matches("[0-9]{4}-(0[1-9]|1[0-2])")) throw new IllegalArgumentException("付款必须选择有效月份");
        String project = str(row.get("projectId"));
        Map<String, Map<String, Object>> purchases = new HashMap<>();
        for (var receipt : store.table("purchases")) {
            if (project.equals(receipt.get("projectId"))) purchases.put(str(receipt.get("id")), receipt);
        }
        Map<String, Double> allocation = splitPayment(row, purchases, true);
        Map<String, Double> revenue = new HashMap<>(), used = new HashMap<>();
        for (String source : List.of("revenueNew", "revenueOld")) {
            for (var item : store.table(source)) {
                if (Boolean.TRUE.equals(item.get("annual")) || !period.equals(month(item))
                        || !project.equals(item.get("projectId")) || !included(source, item)) continue;
                if (item.containsKey("canteenIncome") || item.containsKey("marketIncome")) {
                    revenue.merge("canteen", number(item.get("canteenIncome")), Double::sum);
                    revenue.merge("market", number(item.get("marketIncome")), Double::sum);
                } else if (!str(item.get("businessType")).isBlank()) {
                    String key = market(str(item.get("businessType"))) ? "market" : "canteen";
                    revenue.merge(key, number(item.get("income")), Double::sum);
                }
            }
        }
        for (var item : store.table("materialPayments")) {
            if (str(row.get("id")).equals(item.get("id")) || "已驳回".equals(item.get("status"))
                    || !period.equals(month(item)) || !project.equals(item.get("projectId"))) continue;
            Map<?, ?> portions = item.get("categoryAmounts") instanceof Map<?, ?> saved ? saved : splitPayment(item, purchases, false);
            allocation.keySet().forEach(key -> used.merge(key, number(portions.get(key)), Double::sum));
        }
        double cap = 0;
        for (var entry : allocation.entrySet()) {
            if (entry.getValue() <= 0) continue;
            String key = entry.getKey();
            boolean market = "market".equals(key);
            double limit = round(revenue.getOrDefault(key, 0.0) * (market ? 0.80 : 0.75));
            double committed = round(used.getOrDefault(key, 0.0));
            if (round(entry.getValue() + committed) > limit) {
                throw new IllegalArgumentException("超过当月支付上限。本月" + (market ? "小卖部" : "食堂")
                        + "支付上限 " + limit + " 元，已申请 " + committed + " 元");
            }
            cap += limit;
        }
        row.put("categoryAmounts", allocation);
        row.put("paymentCap", round(cap));
    }
}
