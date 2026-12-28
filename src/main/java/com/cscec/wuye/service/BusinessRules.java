package com.cscec.wuye.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.cscec.wuye.util.RecordValues.now;
import static com.cscec.wuye.util.RecordValues.number;
import static com.cscec.wuye.util.RecordValues.str;

/** Cross-module calculations and rules from the property management guide and training. */
final class BusinessRules {
    private BusinessRules() {}

    static void calculate(BusinessService store, String module, Map<String, Object> row) {
        if (Set.of("staffAssessments", "redBlackEntries", "satisfactionSurveys").contains(module)) {
            AssessmentRules.validate(store, module, row);
        }
        if ("purchases".equals(module) && row.get("items") instanceof List<?> items && !items.isEmpty()) {
            calculatePurchaseItems(row, items);
        } else if ("purchases".equals(module)) {
            double quantity = number(row.get("quantity"));
            double price = number(row.get("price"));
            if (!Double.isFinite(quantity * price) || quantity <= 0 || price < 0) {
                throw new IllegalArgumentException("采购数量必须大于 0，价格不能为负数");
            }
            row.put("amount", round(quantity * price));
            row.putIfAbsent("receiptStatus", "未收货");
            row.putIfAbsent("actualQuantity", quantity);
            row.putIfAbsent("actualPrice", price);
            row.putIfAbsent("actualAmount", 0);
            row.putIfAbsent("paidAmount", 0);
        }
        FinanceRules.calculate(store, module, row);
        if (Set.of("revenueNew", "revenueOld").contains(module)) {
            double income = number(row.get("income"));
            long diners = longNumber(row.get("diners"));
            row.put("averageSpend", diners == 0 ? 0 : round(income / diners));
            row.put("mode", "revenueNew".equals(module) ? "新模式" : "老模式");
        }
        if ("stocktakes".equals(module)) {
            double variance = number(row.get("actualQuantity")) - number(row.get("bookQuantity"));
            row.put("variance", round(variance));
            row.put("varianceAmount", round(variance * number(row.get("price"))));
        }
        if ("qualityChecks".equals(module)) {
            row.put("totalScore", round(number(row.get("inspectionScore")) * 0.7
                    + number(row.get("surveyScore")) * 0.3));
        }
        if ("tenders".equals(module) && (row.containsKey("budget") || row.containsKey("bidAmount"))) {
            row.put("estimatedSaving", round(number(row.get("budget")) - number(row.get("bidAmount"))));
        }
        if (BusinessService.PAYMENT_MODULES.contains(module)) validatePayment(store, module, row);
        if ("attendance".equals(module)) validateAttendance(store, row);
    }

    private static final List<String> PURCHASE_ITEM_FIELDS = List.of("category", "materialName", "spec", "unit",
            "quantity", "price", "actualQuantity", "actualPrice");

    /** Multi-line purchase list (物资清单): normalises lines and keeps the legacy single-line fields in sync. */
    static void calculatePurchaseItems(Map<String, Object> row, List<?> items) {
        if (items.size() > 500) throw new IllegalArgumentException("物资清单最多 500 行");
        List<Map<String, Object>> lines = new ArrayList<>();
        List<String> names = new ArrayList<>();
        Set<String> units = new java.util.LinkedHashSet<>();
        double quantityTotal = 0, amountTotal = 0;
        for (Object raw : items) {
            if (!(raw instanceof Map<?, ?> source)) throw new IllegalArgumentException("物资清单格式不正确");
            Map<String, Object> line = new LinkedHashMap<>();
            for (String key : PURCHASE_ITEM_FIELDS) if (source.get(key) != null) line.put(key, source.get(key));
            String name = str(line.get("materialName")).trim();
            double quantity = number(line.get("quantity"));
            double price = number(line.get("price"));
            if (name.isEmpty()) throw new IllegalArgumentException("物资清单第 " + (lines.size() + 1) + " 行请填写物资名称");
            if (!Double.isFinite(quantity * price) || quantity <= 0 || price < 0) {
                throw new IllegalArgumentException("物资清单第 " + (lines.size() + 1) + " 行采购数量必须大于 0，价格不能为负数");
            }
            double actualQuantity = line.containsKey("actualQuantity") && !str(line.get("actualQuantity")).isBlank()
                    ? number(line.get("actualQuantity")) : quantity;
            double actualPrice = line.containsKey("actualPrice") && !str(line.get("actualPrice")).isBlank()
                    ? number(line.get("actualPrice")) : price;
            if (!Double.isFinite(actualQuantity * actualPrice) || actualQuantity < 0 || actualPrice < 0) {
                throw new IllegalArgumentException("物资清单第 " + (lines.size() + 1) + " 行收货数量和价格不能为负数");
            }
            line.put("materialName", name);
            line.put("quantity", quantity);
            line.put("price", price);
            line.put("amount", round(quantity * price));
            line.put("actualQuantity", actualQuantity);
            line.put("actualPrice", actualPrice);
            line.put("actualAmount", round(actualQuantity * actualPrice));
            lines.add(line);
            names.add(name);
            if (!str(line.get("unit")).isBlank()) units.add(str(line.get("unit")));
            quantityTotal += quantity;
            amountTotal += quantity * price;
        }
        String joined = String.join("、", names);
        row.put("items", lines);
        row.put("materialName", joined.length() > 120 ? joined.substring(0, 120) + "…" : joined);
        row.put("quantity", round(quantityTotal));
        row.put("unit", units.size() == 1 ? units.iterator().next() : "批");
        row.put("price", quantityTotal == 0 ? 0 : round(amountTotal / quantityTotal));
        row.put("amount", round(amountTotal));
        row.putIfAbsent("receiptStatus", "未收货");
        row.putIfAbsent("actualQuantity", round(quantityTotal));
        row.putIfAbsent("actualPrice", row.get("price"));
        row.putIfAbsent("actualAmount", 0);
        row.putIfAbsent("paidAmount", 0);
    }

    /** Applies receipt quantities/prices to a multi-line purchase and returns the received total. */
    @SuppressWarnings("unchecked")
    static double receiveItems(Map<String, Object> row, Object received) {
        List<Map<String, Object>> lines = (List<Map<String, Object>>) row.get("items");
        List<Map<String, Object>> validated = new ArrayList<>(lines.size());
        List<?> updates = received instanceof List<?> list ? list : List.of();
        double quantityTotal = 0, total = 0;
        for (int i = 0; i < lines.size(); i++) {
            Map<String, Object> line = new LinkedHashMap<>(lines.get(i));
            if (i < updates.size() && updates.get(i) instanceof Map<?, ?> update) {
                if (update.get("actualQuantity") != null) line.put("actualQuantity", number(update.get("actualQuantity")));
                if (update.get("actualPrice") != null) line.put("actualPrice", number(update.get("actualPrice")));
            }
            double quantity = number(line.get("actualQuantity"));
            double price = number(line.get("actualPrice"));
            if (!Double.isFinite(quantity * price) || quantity < 0 || price < 0) {
                throw new IllegalArgumentException("物资清单第 " + (i + 1) + " 行收货数量和价格必须有效");
            }
            line.put("actualAmount", round(quantity * price));
            validated.add(line);
            quantityTotal += quantity;
            total += quantity * price;
        }
        if (total <= 0) throw new IllegalArgumentException("收货总价必须大于 0");
        row.put("items", validated);
        row.put("actualQuantity", round(quantityTotal));
        row.put("actualPrice", quantityTotal == 0 ? 0 : round(total / quantityTotal));
        row.put("actualAmount", round(total));
        return round(total);
    }

    /** Purchase orders a material payment settles: purchaseIds (结算多张收货单) or the legacy single purchaseId. */
    static List<String> purchaseIds(Map<String, Object> row) {
        List<String> ids = new ArrayList<>();
        if (row.get("purchaseIds") instanceof List<?> list) {
            for (Object id : list) if (!str(id).isBlank() && !ids.contains(str(id))) ids.add(str(id));
        }
        if (ids.isEmpty() && !str(row.get("purchaseId")).isBlank()) ids.add(str(row.get("purchaseId")));
        return ids;
    }

    static void applyProjectLocation(BusinessService store, String module, Map<String, Object> row) {
        if (!"projectLocations".equals(module)) return;
        Map<String, Object> project = store.mutable("organizations", str(row.get("projectId")));
        project.put("longitude", number(row.get("longitude")));
        project.put("latitude", number(row.get("latitude")));
        project.put("radius", number(row.get("radius")));
        project.put("updatedAt", now());
    }

    private static void validatePayment(BusinessService store, String module, Map<String, Object> row) {
        double amount = money(row.get("amount")).doubleValue();
        if (!Double.isFinite(amount) || amount <= 0) throw new IllegalArgumentException("付款金额必须大于 0");
        row.put("amount", amount);
        String accountId = str(row.get("accountId"));
        if (!accountId.isEmpty()) requireSameProject(row, store.find("accounts", accountId), "共管账户");
        if ("materialPayments".equals(module)) {
            List<String> ids = purchaseIds(row);
            if (ids.isEmpty()) throw new IllegalArgumentException("物资付款必须关联采购订单和收货单");
            Map<String, Object> purchase = null;
            double available = 0, receiptTotal = 0;
            List<String> orderNos = new ArrayList<>(), receiptNos = new ArrayList<>(), dates = new ArrayList<>();
            for (String id : ids) {
                Map<String, Object> current = store.find("purchases", id);
                requireSameProject(row, current, "采购订单");
                if (!"已收货".equals(str(current.get("receiptStatus")))) {
                    throw new IllegalArgumentException("关联采购订单 " + str(current.get("orderNo")) + " 尚未收货，禁止提交付款");
                }
                if (purchase != null && !str(purchase.get("supplierId")).equals(str(current.get("supplierId")))) {
                    throw new IllegalArgumentException("同一付款单只能结算同一供应商的收货单");
                }
                if (purchase == null) purchase = current;
                available += number(current.get("actualAmount")) - number(current.get("paidAmount"));
                receiptTotal += number(current.get("actualAmount"));
                orderNos.add(str(current.get("orderNo")));
                if (!str(current.get("receiptNo")).isBlank()) receiptNos.add(str(current.get("receiptNo")));
                String date = str(current.get("purchaseDate")).isBlank() ? str(current.get("receivedAt")) : str(current.get("purchaseDate"));
                if (date.length() >= 10) dates.add(date.substring(0, 10));
            }
            if (amount > available + 0.001) {
                throw new IllegalArgumentException("付款金额超过订单未付余额，当前最多可付 " + round(available) + " 元");
            }
            dates.sort(String::compareTo);
            row.put("purchaseId", ids.get(0));
            if (ids.size() > 1) row.put("purchaseIds", ids); else row.remove("purchaseIds");
            row.put("orderNo", String.join("、", orderNos));
            row.put("receiptNo", String.join("、", receiptNos));
            row.put("supplierId", purchase.get("supplierId"));
            row.put("receiptTotal", round(receiptTotal));
            if (str(row.get("receiptStart")).isBlank() && !dates.isEmpty()) row.put("receiptStart", dates.get(0));
            if (str(row.get("receiptEnd")).isBlank() && !dates.isEmpty()) row.put("receiptEnd", dates.get(dates.size() - 1));
            String month = str(row.getOrDefault("month", YearMonth.now().toString()));
            FinanceRules.validateCap(store, row, month);
        }
        if ("salaryPayments".equals(module)) {
            validateSalaries(store, row);
        }
    }

    private static void validateSalaries(BusinessService store, Map<String, Object> row) {
        if (!str(row.get("paymentCap")).isBlank() && money(row.get("amount")).compareTo(money(row.get("paymentCap"))) > 0) {
            throw new IllegalArgumentException("工资付款金额超过付款上限");
        }
        if (row.get("items") != null && !(row.get("items") instanceof List<?>)) throw new IllegalArgumentException("工资明细格式不正确");
        if (!(row.get("items") instanceof List<?> items) || items.isEmpty()) {
            if (str(row.get("employeeId")).isEmpty()) throw new IllegalArgumentException("工资付款必须关联工勤人员");
            requireSameProject(row, store.find("employees", str(row.get("employeeId"))), "工勤人员");
            return;
        }
        BigDecimal total = BigDecimal.ZERO;
        List<Map<String, Object>> lines = new ArrayList<>();
        Set<String> employees = new java.util.HashSet<>();
        for (Object raw : items) {
            if (!(raw instanceof Map<?, ?> item)) throw new IllegalArgumentException("工资明细格式不正确");
            String id = str(item.get("employeeId"));
            if (id.isBlank()) throw new IllegalArgumentException("请选择工勤人员");
            if (!employees.add(id)) throw new IllegalArgumentException("工资明细中的人员不能重复");
            var employee = store.find("employees", id);
            requireSameProject(row, employee, "工勤人员");
            if (str(item.get("actualSalary")).isBlank()) throw new IllegalArgumentException("请填写实发工资");
            var actual = money(item.get("actualSalary"));
            if (actual.signum() < 0) throw new IllegalArgumentException("实发工资不能为负数");
            total = total.add(actual);
            var line = new LinkedHashMap<String, Object>();
            line.put("employeeId", id);
            line.put("employeeName", employee.get("name"));
            line.put("position", employee.get("category"));
            line.put("actualSalary", actual.doubleValue());
            line.put("remark", str(item.get("remark")));
            for (String key : List.of("attendanceDays", "grossSalary")) {
                if (str(item.get(key)).isBlank()) continue;
                var amount = money(item.get(key));
                if (amount.signum() < 0) throw new IllegalArgumentException("出勤天数和应发工资不能为负数");
                line.put(key, amount.doubleValue());
            }
            lines.add(line);
        }
        if (total.compareTo(money(row.get("amount"))) != 0) throw new IllegalArgumentException("实发工资合计必须与付款金额一致");
        row.put("items", lines);
        if (lines.size() == 1) row.put("employeeId", lines.get(0).get("employeeId"));
        else row.remove("employeeId");
    }

    static void onPaymentApproved(BusinessService store, String module, Map<String, Object> row) {
        String accountId = str(row.get("accountId"));
        Map<String, Object> account = accountId.isEmpty() ? null : store.mutable("accounts", accountId);
        List<String> ids = "materialPayments".equals(module) ? purchaseIds(row) : List.of();
        if (ids.size() <= 1) {
            Map<String, Object> purchase = ids.isEmpty() ? null : store.mutable("purchases", ids.get(0));
            settlePayment(row, account, purchase);
            return;
        }
        // 结算多张收货单：按收货单顺序分摊付款金额，先全部校验再写入。
        BigDecimal remaining = money(row.get("amount"));
        List<Map<String, Object>> purchases = new ArrayList<>();
        List<BigDecimal> allocations = new ArrayList<>();
        for (String id : ids) {
            Map<String, Object> purchase = store.mutable("purchases", id);
            requireSameProject(row, purchase, "采购订单");
            if (!"已收货".equals(str(purchase.get("receiptStatus")))) throw new IllegalStateException("关联采购订单尚未收货");
            BigDecimal open = money(purchase.get("actualAmount")).subtract(money(purchase.get("paidAmount"))).max(BigDecimal.ZERO);
            BigDecimal take = open.min(remaining);
            purchases.add(purchase);
            allocations.add(take);
            remaining = remaining.subtract(take);
        }
        if (remaining.signum() > 0) throw new IllegalStateException("订单未付余额已变化，当前付款不能完成");
        settlePayment(row, account, null);
        for (int i = 0; i < purchases.size(); i++) {
            Map<String, Object> purchase = purchases.get(i);
            purchase.put("paidAmount", money(purchase.get("paidAmount")).add(allocations.get(i)).doubleValue());
        }
    }

    static void settlePayment(Map<String, Object> payment, Map<String, Object> account, Map<String, Object> purchase) {
        BigDecimal amount = money(payment.get("amount"));
        if (amount.signum() <= 0) throw new IllegalStateException("付款金额必须大于 0");
        BigDecimal remainingBalance = null;
        BigDecimal paidAmount = null;
        if (account != null) {
            requireSameProject(payment, account, "共管账户");
            remainingBalance = money(account.get("balance")).subtract(amount);
            if (remainingBalance.signum() < 0) throw new IllegalStateException("共管账户余额不足，不能完成支付");
        }
        if (purchase != null) {
            requireSameProject(payment, purchase, "采购订单");
            if (!"已收货".equals(str(purchase.get("receiptStatus")))) throw new IllegalStateException("关联采购订单尚未收货");
            paidAmount = money(purchase.get("paidAmount")).add(amount);
            if (paidAmount.compareTo(money(purchase.get("actualAmount"))) > 0) {
                throw new IllegalStateException("订单未付余额已变化，当前付款不能完成");
            }
        }
        String time = now();
        if (account != null) {
            account.put("balance", remainingBalance.doubleValue());
            account.put("lastTransactionAt", time);
        }
        if (purchase != null) purchase.put("paidAmount", paidAmount.doubleValue());
        payment.put("paidAt", time);
    }

    static BigDecimal money(Object value) {
        return new BigDecimal(str(value).isBlank() ? "0" : str(value)).setScale(2, RoundingMode.HALF_UP);
    }

    private static void requireSameProject(Map<String, Object> row, Map<String, Object> related, String label) {
        if (!str(row.get("projectId")).equals(str(related.get("projectId")))) {
            throw new IllegalArgumentException(label + "与当前业务所属项目不一致");
        }
    }

    private static void validateAttendance(BusinessService store, Map<String, Object> row) {
        String projectId = str(row.get("projectId"));
        Map<String, Object> project = store.find("organizations", projectId);
        requireSameProject(row, store.find("employees", str(row.get("employeeId"))), "考勤人员");
        double longitude = number(row.get("longitude"));
        double latitude = number(row.get("latitude"));
        if (longitude < -180 || longitude > 180 || latitude < -90 || latitude > 90 || longitude == 0 || latitude == 0) {
            throw new IllegalArgumentException("请填写有效的打卡经纬度");
        }
        double distance = distance(latitude, longitude, number(project.get("latitude")), number(project.get("longitude")));
        double radius = number(project.getOrDefault("radius", 500));
        row.put("distance", round(distance));
        if (distance > radius) throw new IllegalArgumentException("打卡位置超出项目考勤范围（约 " + Math.round(distance) + " 米）");
        row.putIfAbsent("status", "正常");
    }

    static void validateSubmit(String module, Map<String, Object> row) {
        if ("staffAssessments".equals(module) && (!(row.get("items") instanceof List<?> list) || list.isEmpty())) {
            throw new IllegalStateException("请至少添加一条工勤人员考核明细");
        }
        if ("qualityChecks".equals(module) && str(row.get("filePath")).isEmpty()) {
            throw new IllegalStateException("请上传检查得分扫描件后再提交");
        }
        if (Set.of("propertyAssessments", "securityAssessments", "unitAssessments").contains(module)) {
            String period = str(row.get("period"));
            String scoreDate = str(row.get("scoreDate"));
            if (!period.isEmpty() && !scoreDate.startsWith(period)) {
                throw new IllegalStateException("评分时间必须与月度考核周期一致，禁止跨期突击补录");
            }
        }
        if ("ciAssessments".equals(module)) {
            String period = str(row.get("period"));
            String scoreDate = str(row.get("scoreDate"));
            if (!period.isEmpty() && !scoreDate.isEmpty() && !quarter(scoreDate).equals(period)) {
                throw new IllegalStateException("CI 单位评分时间必须与季度考核周期一致");
            }
        }
    }

    private static String quarter(String date) {
        try {
            LocalDate value = LocalDate.parse(date.substring(0, 10));
            return value.getYear() + "-Q" + ((value.getMonthValue() - 1) / 3 + 1);
        } catch (Exception e) {
            return "";
        }
    }

    static String month(Map<String, Object> row) {
        return com.cscec.wuye.util.RecordValues.month(row);
    }

    private static long longNumber(Object value) {
        return Math.round(number(value));
    }

    static double round(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    private static double distance(double lat1, double lon1, double lat2, double lon2) {
        double rad = Math.PI / 180;
        double a = Math.sin((lat2 - lat1) * rad / 2) * Math.sin((lat2 - lat1) * rad / 2)
                + Math.cos(lat1 * rad) * Math.cos(lat2 * rad) * Math.sin((lon2 - lon1) * rad / 2)
                * Math.sin((lon2 - lon1) * rad / 2);
        return 6371000 * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }
}
