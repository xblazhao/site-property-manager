package com.cscec.wuye.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;

import static com.cscec.wuye.service.BusinessRules.round;
import static com.cscec.wuye.util.RecordValues.month;
import static com.cscec.wuye.util.RecordValues.number;
import static com.cscec.wuye.util.RecordValues.str;

/** Projects, branches and months share the same record selection and calculations. */
final class DashboardReport {
    private static final List<String> SOURCES = List.of("revenueNew", "revenueOld", "subcontractFees", "plans",
            "ciSavings", "securityCosts", "stocktakes", "profitDistributions", "ciContracts", "securityContracts");
    private final Totals all = new Totals();
    private final Map<String, Totals> projects = new LinkedHashMap<>();
    private final Map<String, Totals> branches = new LinkedHashMap<>();
    private final Map<String, Totals> months = new TreeMap<>();
    private final Map<String, Double> business = new LinkedHashMap<>();
    private final Map<String, Double> collections = new LinkedHashMap<>();

    static Map<String, Object> calculate(Function<String, List<Map<String, Object>>> table, DashboardFilter filter,
                                         Set<String> projectScope) {
        DashboardReport report = new DashboardReport();
        report.selectProjects(table.apply("organizations"), filter, projectScope);
        for (var account : table.apply("accounts")) {
            String id = str(account.get("projectId"));
            if (!report.projects.containsKey(id)) continue;
            // The accounts ledger holds today's balance, not a history for previous months.
            for (Totals group : report.groups(id)) group.add("accountBalance", number(account.get("balance")));
        }
        for (String module : SOURCES) report.read(table.apply(module), filter, module);
        for (String module : BusinessService.PAYMENT_MODULES) report.read(table.apply(module), filter, module);
        return report.result(filter);
    }

    private void selectProjects(List<Map<String, Object>> organizations, DashboardFilter filter, Set<String> scope) {
        OrganizationAccess hierarchy = new OrganizationAccess(organizations);
        for (var org : organizations) {
            if (!OrganizationAccess.PROJECT.equals(org.get("type"))) continue;
            String id = str(org.get("id"));
            if (scope != null && !scope.contains(id)) continue;
            if (!filter.projectId().isEmpty() && !filter.projectId().equals(id)) continue;
            String mode = str(org.get("mode"));
            if (!filter.mode().isEmpty() && !filter.mode().equals(mode)) continue;
            String branch = str(hierarchy.describe(org).get("branch"));
            if (!filter.branch().isEmpty() && !filter.branch().equals(branch)) continue;
            Totals project = new Totals();
            project.labels.put("projectId", id);
            project.labels.put("name", org.get("name"));
            project.labels.put("branch", branch);
            project.labels.put("mode", mode);
            projects.put(id, project);
            Totals parent = branches.computeIfAbsent(branch, key -> new Totals());
            parent.labels.put("name", branch.isEmpty() ? "公司直属" : branch);
            for (Totals group : groups(id)) {
                group.projectCount++;
                group.addField(org, "constructionOutput");
            }
        }
    }

    private List<Totals> groups(String id) {
        Totals project = projects.get(id);
        return List.of(all, project, branches.get(project.labels.get("branch")));
    }

    private void read(List<Map<String, Object>> rows, DashboardFilter filter, String module) {
        for (var row : rows) {
            String id = str(row.get("projectId"));
            if (!projects.containsKey(id)) continue;
            if (!FinanceRules.included(module, row)) continue;
            String period = month(row);
            if (module.endsWith("Contracts")) {
                String signed = str(row.get("signedAt"));
                if (signed.length() >= 7) period = signed.substring(0, 7);
            }
            if (!filter.includes(period)) continue;
            if ("revenueNew".equals(module) || "revenueOld".equals(module)) {
                String mode = "revenueNew".equals(module) ? "新模式" : "老模式";
                if (!filter.mode().isEmpty() && !filter.mode().equals(mode)) continue;
                if (row.containsKey("canteenIncome")) {
                    business.merge("食堂", number(row.get("canteenIncome")), Double::sum);
                    business.merge("超市", number(row.get("marketIncome")), Double::sum);
                    business.merge("现金", number(row.get("cashIncome")), Double::sum);
                } else business.merge(str(row.getOrDefault("businessType", mode)), number(row.get("income")), Double::sum);
            }
            if ("subcontractFees".equals(module)) {
                if (row.containsKey("plannedAmount")) {
                    FinanceRules.FEES.forEach((key, fee) -> collections.merge(fee, number(row.get(key + "Received")), Double::sum));
                } else collections.merge(str(row.get("feeType")), number(row.get("receivedAmount")), Double::sum);
            }
            for (Totals group : groups(id)) group.accept(module, row);
            Totals month = months.computeIfAbsent(period, key -> new Totals());
            month.labels.put("name", period.length() == 4 ? period + "年" : period);
            month.labels.put("month", period);
            month.accept(module, row);
        }
    }

    private Map<String, Object> result(DashboardFilter filter) {
        var result = all.summary();
        result.put("projects", projects.values().stream().map(Totals::summary)
                .sorted(Comparator.comparingDouble(row -> -number(row.get("profit")))).toList());
        result.put("branches", branches.values().stream().map(Totals::summary).toList());
        result.put("months", months.values().stream().map(Totals::summary).toList());
        result.put("business", namedValues(business));
        result.put("subcontractCollections", namedValues(collections));

        // Retain the original annual trend series for existing API clients.
        List<Map<String, Object>> trend = new ArrayList<>();
        String year = filter.fromMonth().substring(0, 4);
        for (int i = 1; i <= 12; i++) {
            Totals point = months.getOrDefault(String.format("%s-%02d", year, i), new Totals());
            double income = point.value("income"), cost = point.value("cost");
            trend.add(Map.of("month", i + "月", "income", round(income), "cost", round(cost), "profit", round(income - cost)));
        }
        result.put("trend", trend);
        return result;
    }

    private static List<Map<String, Object>> namedValues(Map<String, Double> values) {
        return values.entrySet().stream().map(x -> Map.<String, Object>of("name", x.getKey(), "value", round(x.getValue()))).toList();
    }

    private static final class Totals {
        final Map<String, Object> labels = new LinkedHashMap<>();
        final Map<String, Double> sums = new LinkedHashMap<>();
        final Map<String, Map<String, Object>> security = new HashMap<>();
        final Map<String, Map<String, Object>> stock = new HashMap<>();
        final Map<String, Map<String, Object>> monthlyStock = new HashMap<>();
        final Set<String> statements = new HashSet<>();
        final Map<String, Double> ciTargets = new HashMap<>(), securityTargets = new HashMap<>();
        final Map<String, Totals> suppliers = new LinkedHashMap<>();
        int projectCount;

        private void add(String name, double value) {
            sums.merge(name, value, Double::sum);
        }

        private void addField(Map<String, Object> row, String name) {
            if (!str(row.get(name)).isBlank()) add(name, number(row.get(name)));
        }

        private double value(String key) {
            return sums.getOrDefault(key, 0.0);
        }

        private void accept(String module, Map<String, Object> row) {
            String project = str(row.get("projectId"));
            switch (module) {
                case "revenueNew", "revenueOld" -> {
                    String category = str(row.get("businessType")).contains("超市") ? "market" : "canteen";
                    add("income", number(row.get("income")));
                    if (row.containsKey("canteenIncome") || row.containsKey("marketIncome")) {
                        for (String key : List.of("canteenIncome", "marketIncome", "canteenExpense", "marketExpense")) addField(row, key);
                        statements.add(project + "/" + month(row));
                        add("monthlyIncome", number(row.get("income")));
                        add("monthlyDistribution", number(row.get("distributionAmount")));
                        add("distribution", number(row.get("distributionAmount")));
                        monthlyStock.merge(project, row, Totals::latest);
                    } else if (row.containsKey("subtotalFee")) {
                        statements.add(project + "/" + month(row));
                        add("monthlyIncome", number(row.get("income")));
                        add("monthlyDistribution", number(row.get("subtotalFee")));
                    } else {
                        add(category + "Income", number(row.get("income")));
                        if (!str(row.get("expense")).isBlank()) add(category + "Expense", number(row.get("expense")));
                    }
                    if ("canteen".equals(category) && !str(row.get("seatRate")).isBlank()) {
                        add("seats", number(row.get("seatRate")));
                        add("seatsCount", 1);
                    }
                    for (String key : List.of("managementFee", "utilitiesFee", "temporaryFee", "managementSaving")) addField(row, key);
                }
                case "profitDistributions" -> {
                    if (!statements.contains(project + "/" + month(row))) add("distribution", number(row.get("distributionAmount")));
                }
                case "plans" -> {
                    addField(row, "targetProfit");
                    addField(row, "valueCreation");
                    addField(row, "otherSaving");
                    addField(row, "managementSaving");
                }
                case "subcontractFees" -> {
                    String supplier = str(row.get("subcontractor"));
                    Totals detail = suppliers.computeIfAbsent(project + "/" + supplier, key -> new Totals());
                    detail.labels.put("supplier", supplier);
                    detail.labels.put("supplierType", str(row.get("subcontractType")));
                    String fee = str(row.get("feeType"));
                    for (Totals group : List.of(this, detail)) {
                        if (row.containsKey("plannedAmount")) {
                            FinanceRules.FEES.forEach((prefix, label) -> {
                                group.add(label + "payableAmount", number(row.get(prefix + "Planned")));
                                group.add(label + "receivedAmount", number(row.get(prefix + "Received")));
                                group.add(label + "arrears", number(row.get(prefix + "Arrears")));
                            });
                            group.add("payableAmount", number(row.get("plannedAmount")));
                            group.add("receivedAmount", number(row.get("receivedAmount")));
                            group.add("arrears", number(row.get("arrears")));
                            continue;
                        }
                        for (String key : List.of("payableAmount", "receivedAmount", "arrears")) {
                            group.add(fee + key, number(row.get(key)));
                            group.add(key, number(row.get(key)));
                        }
                    }
                }
                case "ciSavings" -> {
                    double amount = number(row.get("actualSaving"));
                    add("ciSaving", amount);
                    if (row.containsKey("unitName")) {
                        add("ciTransfer", number(row.get("transferSaving")));
                        add("ciLayout", number(row.get("layoutSaving")));
                        add("ciCompare", number(row.get("compareSaving")));
                        add("ciSettled", number(row.get("settledAmount")));
                        add("ciUnsettled", number(row.get("unsettledAmount")));
                        add("ciPaid", number(row.get("paidAmount")));
                        ciTargets.put(project + "/" + row.get("unitName"), number(row.get("targetWithoutTax")));
                        break;
                    }
                    addField(row, "targetSaving");
                    String type = str(row.get("savingType"));
                    if (type.contains("调拨") || str(row.get("strategy")).contains("调拨")) add("ciTransfer", amount);
                    else if (type.contains("布设")) add("ciLayout", amount);
                    for (String key : List.of("ciTarget", "ciSettled", "ciUnsettled", "ciPaid", "ciCompare")) addField(row, key);
                }
                case "securityCosts" -> {
                    for (String key : List.of("layoutSaving", "managerSaving", "securityTarget")) addField(row, key);
                    add("securityCompare", number(row.get("otherSaving")));
                    if (row.containsKey("unitName")) {
                        add("cumulativeSettlement", number(row.get("settledAmount")));
                        add("cumulativePayment", number(row.get("paidAmount")));
                        add("securityUnsettled", number(row.get("unsettledAmount")));
                        securityTargets.put(project + "/" + row.get("unitName"), number(row.get("targetWithoutTax")));
                    } else security.merge(project, row, Totals::latest);
                }
                case "ciContracts", "securityContracts" -> {
                    String prefix = "ciContracts".equals(module) ? "ci" : "security";
                    add(prefix + "Contract", number(row.get("contractAmount")));
                    if (row.containsKey("targetCost")) add(prefix + "Target", number(row.get("targetCost")));
                    if (row.containsKey("contractWithoutTax")) add(prefix + "ContractNet", number(row.get("contractWithoutTax")));
                    if (row.containsKey("targetWithoutTax")) add(prefix + "TargetNet", number(row.get("targetWithoutTax")));
                }
                case "stocktakes" -> stock.merge(project + "/" + row.get("category") + "/" + row.get("materialName"),
                        row, Totals::latest);
                default -> {
                    double payment = number(row.get("amount"));
                    add("cost", payment);
                    // A statement's allocated profit is already net of that month's expenses.
                    if (!statements.contains(project + "/" + month(row))) add("legacyCost", payment);
                    add(switch (module) {
                        case "materialPayments" -> "materialPaid";
                        case "salaryPayments" -> "salaryPaid";
                        default -> "otherPaid";
                    }, payment);
                }
            }
        }

        // Settlement, payment and inventory are snapshots, not monthly increments.
        private static Map<String, Object> latest(Map<String, Object> a, Map<String, Object> b) {
            return month(a).compareTo(month(b)) > 0 ? a : b;
        }

        private Map<String, Object> summary() {
            var result = new LinkedHashMap<>(labels);
            sums.forEach((key, amount) -> result.put(key, round(amount)));
            result.put("projectCount", projectCount);
            result.put("supplierCount", suppliers.size());
            result.put("suppliers", suppliers.values().stream().map(s -> {
                var values = new LinkedHashMap<>(s.labels);
                s.sums.forEach((key, amount) -> values.put(key, round(amount)));
                return values;
            }).toList());
            if (!security.isEmpty()) {
                for (String key : List.of("cumulativeSettlement", "cumulativePayment", "contractAmount")) {
                    result.put(key, round(value(key) + security.values().stream().mapToDouble(row -> number(row.get(key))).sum()));
                }
                result.putIfAbsent("securityContract", result.get("contractAmount"));
                result.put("securityUnsettled", round(value("securityUnsettled") + number(result.get("contractAmount"))
                        - number(result.get("cumulativeSettlement")) + value("cumulativeSettlement")));
            }
            if (!stock.isEmpty() || !monthlyStock.isEmpty()) result.put("inventory", round(stock.values().stream()
                    .filter(row -> !monthlyStock.containsKey(str(row.get("projectId"))))
                    .mapToDouble(row -> number(row.get("price")) * number(row.get("actualQuantity"))).sum()
                    + monthlyStock.values().stream().mapToDouble(row -> number(row.get("canteenStock")) + number(row.get("marketStock"))).sum()));
            for (String key : List.of("income", "cost", "managementSaving", "accountBalance", "ciSaving")) result.putIfAbsent(key, 0.0);
            double profit = value("income") - value("cost");
            double securitySaving = value("layoutSaving") + value("managerSaving") + value("securityCompare");
            double property = value("income") - value("monthlyIncome") - value("legacyCost")
                    + value("monthlyDistribution") + value("managementSaving");
            double total = property + value("receivedAmount") + value("ciSaving") + securitySaving + value("otherSaving");
            result.put("profit", round(profit));
            result.put("profitRate", percentage(profit, value("income")));
            result.put("propertySaving", round(property));
            result.put("securitySaving", round(securitySaving));
            result.put("subcontractCollected", round(value("receivedAmount")));
            result.put("receivable", round(value("arrears")));
            result.put("total", round(total));
            if (value("constructionOutput") > 0) result.put("outputRate", percentage(total, value("constructionOutput")));
            if (value("seatsCount") > 0) result.put("seatRate", round(value("seats") / value("seatsCount")));
            for (String category : List.of("market", "canteen")) {
                double income = value(category + "Income");
                if (income > 0 && sums.containsKey(category + "Expense")) {
                    result.put(category + "Margin", percentage(income - value(category + "Expense"), income));
                }
            }
            if (!ciTargets.isEmpty()) result.putIfAbsent("ciTargetNet", round(ciTargets.values().stream().mapToDouble(Double::doubleValue).sum()));
            if (!securityTargets.isEmpty()) result.putIfAbsent("securityTargetNet", round(securityTargets.values().stream().mapToDouble(Double::doubleValue).sum()));
            if (number(result.get("ciTargetNet")) > 0) result.put("ciRate", percentage(value("ciSaving"), number(result.get("ciTargetNet"))));
            if (number(result.get("securityTargetNet")) > 0) result.put("securityRate", percentage(securitySaving, number(result.get("securityTargetNet"))));
            // A current account balance cannot be used as a historical closing balance.
            if (labels.containsKey("month")) result.remove("accountBalance");
            return result;
        }

        private static double percentage(double numerator, double denominator) {
            return denominator == 0 ? 0 : round(numerator * 100 / denominator);
        }
    }
}
