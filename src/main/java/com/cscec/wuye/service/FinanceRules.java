package com.cscec.wuye.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import static com.cscec.wuye.service.BusinessRules.money;
import static com.cscec.wuye.service.BusinessRules.round;
import static com.cscec.wuye.util.RecordValues.number;
import static com.cscec.wuye.util.RecordValues.month;
import static com.cscec.wuye.util.RecordValues.str;

/** Recalculate derived values on all write paths, including Excel imports. */
final class FinanceRules {
    static final Map<String, String> FEES = Map.of("temporary", "临建费", "water", "水费", "electricity", "电费",
            "sanitation", "卫生费", "ac", "空调费");
    private static final List<String> OLD_FEES = List.of("management", "temporary", "utilities");
    private static final Set<String> REPORTS = Set.of("revenueNew", "revenueOld", "subcontractFees", "ciSavings", "securityCosts");
    private static final List<String> CASHIER_FIELDS = List.of("canteenIncome", "marketIncome", "canteenCount", "marketCount");
    private static final List<String> PROFIT_INCOME = List.of("canteenIncome", "marketIncome", "cashIncome", "interest");
    private static final List<String> PROFIT_EXPENSE = List.of("canteenExpense", "marketExpense", "laborCost",
            "utilityCost", "wasteCost", "miscCost", "deduction");
    private static final List<String> PROFIT_INVENTORY = List.of("canteenStock", "marketStock");

    private FinanceRules() {}

    // Historical records predate workflow statuses. Only new workflow records need approval.
    static boolean included(String module, Map<String, Object> row) {
        return !BusinessService.WORKFLOW_MODULES.contains(module) || "已审批".equals(row.get("status"))
                || REPORTS.contains(module) && !row.containsKey("approvalStatus") && !row.containsKey("workflowInstanceId");
    }

    /** Adapt legacy detail rows for the new monthly forms without mutating the stored record. */
    static void describe(String module, Map<String, Object> row) {
        switch (module) {
            case "tenders" -> describeTender(row);
            case "cashierRecords" -> {
                if (!hasDetails(row, CASHIER_FIELDS) && row.containsKey("income")) {
                    String type = str(row.get("businessType"));
                    String prefix = type.contains("超市") || type.contains("小卖部") ? "market" : "canteen";
                    row.put(prefix + "Income", row.get("income"));
                    row.put(prefix + "Count", row.get("transactions"));
                    row.put(prefix + "Average", row.get("averageSpend"));
                }
            }
            case "profitDistributions" -> {
                if (!row.containsKey("propertyAmount") && row.containsKey("distributionAmount")) {
                    row.put("propertyAmount", round(number(row.get("profit")) - number(row.get("distributionAmount"))));
                }
            }
            case "revenueNew" -> {
                if (!row.containsKey("canteenIncome") && !row.containsKey("marketIncome")) {
                    String prefix = str(row.get("businessType")).contains("超市") ? "market" : "canteen";
                    row.put(prefix + "Income", row.get("income"));
                    row.put(prefix + "Expense", row.get("expense"));
                }
            }
            case "subcontractFees" -> {
                if (!row.containsKey("plannedAmount")) FEES.forEach((key, name) -> {
                    if (name.equals(row.get("feeType"))) {
                        row.put(key + "Due", row.get("payableAmount"));
                        row.put(key + "Received", row.get("receivedAmount"));
                        row.put(key + "Arrears", row.get("arrears"));
                    }
                });
            }
            case "ciSavings" -> {
                if (!row.containsKey("compareSaving") && !row.containsKey("transferSaving")) {
                    boolean transfer = str(row.get("strategy")).contains("调拨") || str(row.get("savingType")).contains("调拨");
                    row.put(transfer ? "transferSaving" : "compareSaving", row.get("actualSaving"));
                }
            }
            case "securityCosts" -> {
                row.putIfAbsent("compareSaving", row.get("otherSaving"));
                row.putIfAbsent("settledAmount", row.get("cumulativeSettlement"));
                row.putIfAbsent("paidAmount", row.get("cumulativePayment"));
                row.putIfAbsent("actualSaving", sum(row, "otherSaving", "layoutSaving", "managerSaving"));
            }
            default -> { }
        }
    }

    // List and export use the monthly figures entered on the four tender sheets.
    // This is a projection, so even old saved sheets work without a data migration.
    private static void describeTender(Map<String, Object> row) {
        if (!(row.get("entries") instanceof List<?> entries) || entries.isEmpty()) return;
        Map<String, BigDecimal> amounts = new HashMap<>();
        Set<Double> coefficients = new java.util.HashSet<>();
        for (Object entry : entries) {
            if (!(entry instanceof Map<?, ?> line)) continue;
            for (String key : List.of("income", "laborCost", "otherCost", "net", "profit")) {
                if (str(line.get(key)).isBlank()) continue;
                double amount = number(line.get(key));
                if (Double.isFinite(amount)) amounts.merge(key, BigDecimal.valueOf(amount), BigDecimal::add);
            }
            if (!str(line.get("coefficient")).isBlank()) coefficients.add(number(line.get("coefficient")));
        }
        row.remove("estimatedSaving"); // older versions wrote a zero from the unused budget fields
        amounts.forEach((key, amount) -> row.put("net".equals(key) ? "estimatedSaving" : key,
                amount.setScale(2, RoundingMode.HALF_UP).doubleValue()));
        if (coefficients.size() == 1) row.put("coefficient", coefficients.iterator().next());
        else row.remove("coefficient"); // no single coefficient applies to the whole project
    }

    static void calculate(BusinessService store, String module, Map<String, Object> row) {
        if (REPORTS.contains(module) && Boolean.TRUE.equals(row.get("annual"))) {
            String year = month(row);
            if (year.isEmpty()) throw new IllegalArgumentException("年度记录需选择有效的四位年份");
            row.put("year", year);
            row.put("month", year);
        }
        switch (module) {
            case "cashierRecords" -> cashier(row);
            case "profitDistributions" -> distributeProfit(row);
            case "revenueNew" -> {
                if (row.containsKey("canteenIncome") || row.containsKey("marketIncome") || row.containsKey("cashIncome")) revenue(row);
            }
            case "revenueOld" -> {
                if (row.containsKey("managementSaving") || OLD_FEES.stream().anyMatch(k -> row.containsKey(k + "Due"))) oldRevenue(row);
            }
            case "subcontractFees" -> subcontract(row);
            case "ciSavings", "securityCosts" -> {
                if (row.containsKey("compareSaving") || row.containsKey("unitName")) {
                    String contracts = "ciSavings".equals(module) ? "ciContracts" : "securityContracts";
                    double target = store.table(contracts).stream()
                            .filter(c -> str(row.get("projectId")).equals(str(c.get("projectId"))))
                            .filter(c -> str(row.get("unitName")).equals(str(c.get("supplierName"))))
                            .mapToDouble(c -> number(c.get("targetWithoutTax"))).sum();
                    saving(row, "ciSavings".equals(module), target);
                }
            }
            case "propertyContracts", "ciContracts", "securityContracts" -> contract(row);
            default -> { }
        }
    }

    private static boolean hasDetails(Map<String, Object> row, List<String> fields) {
        return fields.stream().anyMatch(field -> !str(row.get(field)).isBlank());
    }

    private static void cashier(Map<String, Object> row) {
        if (hasDetails(row, CASHIER_FIELDS)) {
            long count = 0;
            BigDecimal receipts = BigDecimal.ZERO;
            for (String prefix : List.of("canteen", "market")) {
                long transactions = Math.round(number(row.get(prefix + "Count")));
                var income = money(row.get(prefix + "Income"));
                row.put(prefix + "Average", transactions == 0 ? 0.0
                        : income.divide(BigDecimal.valueOf(transactions), 2, RoundingMode.HALF_UP).doubleValue());
                count += transactions;
                receipts = receipts.add(income);
            }
            row.put("income", receipts.doubleValue());
            row.put("transactions", count);
        }
        long count = Math.round(number(row.get("transactions")));
        row.put("averageSpend", count == 0 ? 0 : round(number(row.get("income")) / count));
    }

    private static BigDecimal total(Map<String, Object> row, List<String> fields) {
        return fields.stream().map(key -> money(row.get(key))).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static void distributeProfit(Map<String, Object> row) {
        if (hasDetails(row, PROFIT_INCOME) || hasDetails(row, PROFIT_EXPENSE) || hasDetails(row, PROFIT_INVENTORY)) {
            BigDecimal income = total(row, PROFIT_INCOME);
            BigDecimal cost = total(row, PROFIT_EXPENSE);
            row.put("income", income.doubleValue());
            row.put("cost", cost.doubleValue());
            row.put("profit", income.subtract(cost).add(total(row, PROFIT_INVENTORY)).doubleValue());
        }
        BigDecimal profit = money(row.get("profit"));
        BigDecimal ratio = BigDecimal.valueOf(number(row.get("companyRatio")));
        BigDecimal share = profit.multiply(ratio).movePointLeft(2).setScale(2, RoundingMode.HALF_UP);
        row.put("distributionAmount", share.doubleValue());
        row.put("propertyAmount", profit.subtract(share).doubleValue());
    }

    private static void revenue(Map<String, Object> row) {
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

    private static void oldRevenue(Map<String, Object> row) {
        double totalDue = 0, totalReceived = 0;
        for (String key : OLD_FEES) {
            double due = number(row.get(key + "Due")), received = number(row.get(key + "Fee"));
            checkPayment(due, received);
            row.put(key + "Arrears", round(due - received));
            totalDue += due;
            totalReceived += received;
        }
        row.put("subtotalDue", round(totalDue));
        row.put("subtotalFee", round(totalReceived));
        row.put("subtotalArrears", round(totalDue - totalReceived));
        row.put("income", round(totalReceived + number(row.get("managementSaving"))));
    }

    private static void checkPayment(double due, double received) {
        if (due < 0 || received < 0 || received > due) throw new IllegalArgumentException("实收金额应在 0 与应收金额之间");
    }

    private static void subcontract(Map<String, Object> row) {
        if (FEES.keySet().stream().anyMatch(key -> row.containsKey(key + "Due") || row.containsKey(key + "Received"))) {
            double planned = 0, payable = 0, received = 0;
            for (String key : FEES.keySet()) {
                double due = number(row.get(key + "Due")), paid = number(row.get(key + "Received"));
                checkPayment(due, paid);
                row.put(key + "Arrears", round(due - paid));
                planned += number(row.get(key + "Planned"));
                payable += due;
                received += paid;
            }
            row.put("plannedAmount", round(planned));
            row.put("payableAmount", round(payable));
            row.put("receivedAmount", round(received));
        }
        double due = number(row.get("payableAmount")), received = number(row.get("receivedAmount"));
        checkPayment(due, received);
        row.put("arrears", round(due - received));
        row.put("collectionStatus", received == 0 ? "未缴纳" : received == due ? "已缴清" : "部分缴纳");
    }

    static void saving(Map<String, Object> row, boolean ci, double target) {
        double total = sum(row, "compareSaving", "layoutSaving", ci ? "transferSaving" : "managerSaving");
        row.put("targetWithoutTax", round(target));
        row.put("actualSaving", total);
        row.put("savingRate", target == 0 ? 0 : round(total * 100 / target));
        if (!ci) row.put("otherSaving", number(row.get("compareSaving")));
    }

    private static void contract(Map<String, Object> row) {
        if (str(row.get("estimatedProfit")).isBlank()) {
            row.put("estimatedProfit", round(number(row.get("contractAmount")) * number(row.get("profitRatio")) / 100));
        }
        String start = str(row.get("startDate")), end = str(row.get("endDate"));
        if (start.isBlank() || end.isBlank()) return;
        try {
            long days = ChronoUnit.DAYS.between(LocalDate.parse(start), LocalDate.parse(end)) + 1;
            if (days <= 0) throw new IllegalArgumentException("竣工日期不能早于开工日期");
            row.put("days", days);
            row.put("allocatedContract", round(number(row.get("contractAmount")) / days));
            row.put("allocatedLabor", round(number(row.get("laborCost")) / days));
            row.put("allocatedProfit", round(number(row.get("estimatedProfit")) / days));
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("合同日期格式无效");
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
        double market = 0;
        for (String id : BusinessRules.purchaseIds(row)) {
            var receipt = purchases.get(id);
            if (receipt == null) continue;
            double total = number(receipt.get("actualAmount"));
            double applied = Math.min(remaining, Math.max(0, total - (current ? number(receipt.get("paidAmount")) : 0)));
            if (applied == 0) continue;
            if (receipt.get("items") instanceof List<?> lines && !lines.isEmpty()) {
                double marketLines = 0;
                for (Object item : lines) {
                    if (item instanceof Map<?, ?> line) {
                        String category = str(line.get("category"));
                        if (category.isBlank()) category = str(receipt.get("category"));
                        if (category.contains("超市")) marketLines += number(line.get("actualAmount"));
                    }
                }
                market += Math.min(applied, applied * marketLines / total);
            } else if (str(receipt.get("category")).contains("超市")) market += applied;
            remaining = round(remaining - applied);
            if (remaining <= 0) break;
        }
        return Map.of("market", round(market), "canteen", round(number(row.get("amount")) - round(market)));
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
                    String key = str(item.get("businessType")).contains("超市") ? "market" : "canteen";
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
                throw new IllegalArgumentException("超过当月支付上限。本月" + (market ? "超市" : "食堂")
                        + "支付上限 " + limit + " 元，已申请 " + committed + " 元");
            }
            cap += limit;
        }
        row.put("categoryAmounts", allocation);
        row.put("paymentCap", round(cap));
    }
}
