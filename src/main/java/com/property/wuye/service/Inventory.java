package com.property.wuye.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static com.property.wuye.util.RecordValues.now;
import static com.property.wuye.util.RecordValues.str;

/** Inventory and its source document are committed together by BusinessService. */
final class Inventory {
    static final Set<String> POSTINGS = Set.of("stocktakes", "stockMovements", "cashierRecords");
    private static final Set<String> WAREHOUSES = Set.of("管理人员食堂", "工人食堂", "食堂", "小卖部", "物业仓库");
    private Inventory() {}

    static void validatePurchase(Map<String, Object> row) {
        if (!WAREHOUSES.contains(str(row.get("category"))) && !"超市".equals(row.get("category"))) {
            throw new IllegalArgumentException("请选择入库仓库");
        }
        if (row.get("items") instanceof List<?> lines && !lines.isEmpty()) {
            for (var line : lines) {
                if (!(line instanceof Map<?, ?> item)) throw new IllegalArgumentException("采购明细无效");
                required(item, "unit", "物资单位");
            }
        } else {
            required(row, "materialName", "物资名称");
            required(row, "unit", "物资单位");
        }
    }

    static void receive(List<Map<String, Object>> stock, Map<String, Object> purchase) {
        // Stage the entire receipt before touching live balances.
        List<Map<String, Object>> staged = new java.util.ArrayList<>();
        stock.forEach(item -> staged.add(new LinkedHashMap<>(item)));
        List<?> lines = purchase.get("items") instanceof List<?> items && !items.isEmpty() ? items : List.of(purchase);
        for (Object raw : lines) {
            if (!(raw instanceof Map<?, ?> line)) throw new IllegalArgumentException("无效收货明细");
            BigDecimal quantity = decimal(line.get("actualQuantity"), "收货数量");
            if (quantity.signum() == 0) continue;
            var item = findOrCreate(staged, purchase, line);
            balance(item, decimal(item.get("quantity"), "库存").add(quantity));
            item.put("price", decimal(line.get("actualPrice"), "进价"));
            if (!staged.contains(item)) staged.add(item);
        }
        stock.clear();
        stock.addAll(staged);
    }

    static void post(String module, Map<String, Object> row, List<Map<String, Object>> stock) {
        String date = str(row.get("date"));
        try {
            LocalDate.parse(date);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("请填写有效业务日期");
        }
        row.put("month", date.substring(0, 7));
        row.put("status", "已入账");
        boolean sale = "cashierRecords".equals(module);
        if (sale) {
            String channel = required(row, "businessType", "营业点");
            if (!WAREHOUSES.contains(channel) || "物业仓库".equals(channel)) throw new IllegalArgumentException("请选择食堂或小卖部");
            BigDecimal count = PropertyRules.positive(row.get("transactions"), "消费笔数");
            if (count.stripTrailingZeros().scale() > 0) throw new IllegalArgumentException("消费笔数应为整数");
            if (!"小卖部".equals(channel)) {
                saleTotal(row, PropertyRules.positive(row.get("income"), "食堂实收"));
                row.remove("stockId");
                row.remove("quantity");
                row.remove("price");
                return;
            }
        }
        String id = str(row.get("stockId"));
        boolean count = "stocktakes".equals(module);
        Map<String, Object> item;
        if (count && id.isBlank()) {
            item = findOrCreate(stock, row, row);
            if (stock.contains(item)) throw new IllegalArgumentException("物资已存在，请在库存中选择");
        } else {
            item = stock.stream().filter(value -> id.equals(value.get("id")) && row.get("projectId").equals(value.get("projectId")))
                    .findFirst().orElseThrow(() -> new IllegalArgumentException("请选择本项目库存物资"));
        }
        BigDecimal before = decimal(item.get("quantity"), "库存");
        BigDecimal after;
        if (count) {
            if (!id.isBlank() && (str(row.get("expectedQuantity")).isBlank()
                    || decimal(row.get("expectedQuantity"), "原账面数量").compareTo(before) != 0)) {
                throw new IllegalStateException("库存已变化，请重新打开盘点单核对后提交");
            }
            after = decimal(row.get("actualQuantity"), "实盘数量");
            BigDecimal price = str(row.get("price")).isBlank() ? decimal(item.get("price"), "进价") : decimal(row.get("price"), "进价");
            row.put("price", price);
            row.put("stocktakeDate", date);
            row.put("bookQuantity", before);
            row.put("variance", after.subtract(before));
            row.put("varianceAmount", after.subtract(before).multiply(price).setScale(2, RoundingMode.HALF_UP));
            item.put("price", price);
        } else {
            var quantity = PropertyRules.positive(row.get("quantity"), "数量");
            after = before.subtract(quantity);
            if (sale) {
                if (!"小卖部".equals(item.get("category"))) throw new IllegalArgumentException("零售商品必须来自小卖部");
                var price = PropertyRules.positive(row.get("price"), "销售单价");
                saleTotal(row, quantity.multiply(price).setScale(2, RoundingMode.HALF_UP));
            } else {
                String type = required(row, "movement", "出入库类型");
                if (!Set.of("领用", "报损", "退库").contains(type)) throw new IllegalArgumentException("出入库类型无效");
                if ("退库".equals(type)) after = before.add(quantity);
                required(row, "remark", "用途或原因");
            }
        }
        balance(item, after);
        if (id.isBlank()) stock.add(item);
        row.put("stockId", item.get("id"));
        for (String key : List.of("category", "materialName", "spec", "unit")) row.put(key, item.get(key));
        row.put("remaining", after);
    }

    private static void saleTotal(Map<String, Object> row, BigDecimal income) {
        if (income.signum() <= 0) throw new IllegalArgumentException("实收金额必须大于零");
        row.put("income", income);
        row.put("averageSpend", income.divide(new BigDecimal(str(row.get("transactions"))), 2, RoundingMode.HALF_UP));
    }

    private static Map<String, Object> findOrCreate(List<Map<String, Object>> stock, Map<String, Object> source, Map<?, ?> line) {
        Map<String, Object> item = new LinkedHashMap<>();
        String category = required(source, "category", "入库仓库");
        if ("超市".equals(category)) category = "小卖部";
        if (!WAREHOUSES.contains(category)) throw new IllegalArgumentException("请选择有效仓库");
        item.put("category", category);
        item.put("projectId", source.get("projectId"));
        item.put("materialName", required(line, "materialName", "物资名称"));
        item.put("unit", required(line, "unit", "单位"));
        item.put("spec", str(line.get("spec")).trim());
        item.put("id", UUID.randomUUID().toString());
        item.put("quantity", 0);
        item.put("price", 0);
        item.put("createdAt", now());
        return stock.stream().filter(existing -> same(existing, item)).findFirst().orElse(item);
    }

    private static boolean same(Map<String, Object> a, Map<String, Object> b) {
        return List.of("projectId", "category", "materialName", "spec", "unit").stream()
                .allMatch(key -> str(a.get(key)).equals(str(b.get(key))));
    }

    private static void balance(Map<String, Object> item, BigDecimal quantity) {
        if (quantity.signum() < 0) throw new IllegalArgumentException("库存不足，请先核对收货和出库记录");
        item.put("quantity", quantity);
        item.put("updatedAt", now());
    }

    private static BigDecimal decimal(Object value, String label) {
        String input = str(value);
        if (!input.matches("[0-9]{1,12}(\\.[0-9]{1,3})?")) throw new IllegalArgumentException(label + "应为非负数，最多三位小数");
        return new BigDecimal(input);
    }

    private static String required(Map<?, ?> row, String key, String label) {
        String value = str(row.get(key)).trim();
        if (value.isEmpty() || value.length() > 200) throw new IllegalArgumentException("请填写" + label + "（最多200字）");
        return value;
    }
}
