package com.property.wuye.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.property.wuye.util.RecordValues.now;
import static com.property.wuye.util.RecordValues.str;

/** Rules shared by form entry and imports. Receipts are appended only by the collection action. */
final class PropertyRules {
    private PropertyRules() {}

    static void validate(BusinessService store, String module, Map<String, Object> row, Map<String, Object> previous) {
        switch (module) {
            case "satisfactionSurveys" -> {
                if (!str(row.get("month")).matches("([0-9]{4}-)?(0?[1-9]|1[0-2])")) throw new IllegalArgumentException("请选择调查月份");
                String score = str(row.get("score"));
                if (!score.matches("[0-9]{1,3}([.][0-9]{1,2})?") || Double.parseDouble(score) > 100) throw new IllegalArgumentException("满意度得分应为 0 至 100");
                row.put("score", Double.parseDouble(score));
            }
            case "workers" -> {
                required(row, "name", "入住人");
                String room = required(row, "roomNo", "宿舍号");
                String bed = required(row, "bedNo", "床位号");
                String status = choice(row, "status", "入住状态", "入住", "退宿", "在场", "退场");
                if (Set.of("入住", "在场").contains(status) && store.table(module).stream()
                        .anyMatch(item -> row.get("projectId").equals(item.get("projectId")) && !row.get("id").equals(item.get("id"))
                                && room.equals(item.get("roomNo")) && bed.equals(item.get("bedNo"))
                                && Set.of("入住", "在场").contains(str(item.get("status"))))) {
                    throw new IllegalArgumentException("床位已被占用，请先办理退宿");
                }
            }
            case "rooms" -> {
                String name = required(row, "name", "房号");
                if (store.table(module).stream().anyMatch(item -> !item.get("id").equals(row.get("id"))
                        && item.get("projectId").equals(row.get("projectId")) && name.equalsIgnoreCase(str(item.get("name"))))) {
                    throw new IllegalArgumentException("项目内房号不能重复，请包含楼栋和单元");
                }
                if (!str(row.get("area")).isBlank()) row.put("area", positive(row.get("area"), "面积"));
                choice(row, "status", "使用状态", "自住", "出租", "空置", "自用", "宿舍", "单位");
            }
            case "propertyFees" -> {
                if (previous != null && collected(previous)) throw new IllegalStateException("已收款账单不可修改");
                String roomId = required(row, "roomId", "房号");
                var room = store.mutable("rooms", roomId);
                if (!row.get("projectId").equals(room.get("projectId"))) throw new IllegalArgumentException("房号与项目不匹配");
                String month = required(row, "month", "账期");
                if (!month.matches("[0-9]{4}-(0[1-9]|1[0-2])")) throw new IllegalArgumentException("账期格式应为 YYYY-MM");
                String category = choice(row, "category", "收费项目", "物业费", "停车费", "水费", "电费", "住宿费", "卫生费", "临建费", "其他");
                if (store.table(module).stream().anyMatch(item -> !item.get("id").equals(row.get("id"))
                        && roomId.equals(item.get("roomId")) && month.equals(item.get("month")) && category.equals(item.get("category")))) {
                    throw new IllegalArgumentException("该房号本月已有同类账单");
                }
                row.put("roomName", room.get("name"));
                row.put("amount", positive(row.get("amount"), "应收金额"));
                row.put("receivedAmount", 0);
                row.put("arrears", row.get("amount"));
                row.put("status", "未缴");
            }
            case "workOrders" -> validateOrder(row, previous);
            case "inspections" -> {
                required(row, "location", "巡检点位");
                required(row, "inspector", "巡检人");
                validDate(row, "date", "巡检日期");
                String status = choice(row, "status", "巡检结果", "正常", "待整改", "已整改");
                if (previous != null && "待整改".equals(previous.get("status")) && "正常".equals(status)) {
                    throw new IllegalArgumentException("请填写整改结果并选择已整改");
                }
                if (!"正常".equals(status)) required(row, "issue", "问题描述");
                if ("已整改".equals(status)) required(row, "resolution", "整改结果");
            }
            case "propertyContracts" -> {
                required(row, "contractName", "合同名称");
                validDate(row, "startDate", "合同开始日期");
                validDate(row, "endDate", "合同结束日期");
                if (str(row.get("startDate")).compareTo(str(row.get("endDate"))) > 0) {
                    throw new IllegalArgumentException("合同结束日期不能早于开始日期");
                }
            }
            case "accounts" -> {
                required(row, "accountName", "账户名称");
                if (str(row.get("balance")).matches("0([.]0{1,2})?")) row.put("balance", 0);
                else row.put("balance", positive(row.get("balance"), "账户余额"));
            }
            case "attendanceCorrections", "leaves" -> {
                var employee = store.mutable("employees", required(row, "employeeId", "员工"));
                if (!row.get("projectId").equals(employee.get("projectId"))) throw new IllegalArgumentException("员工与项目不匹配");
            }
            default -> { }
        }
    }

    static void validateOrder(Map<String, Object> row, Map<String, Object> previous) {
        required(row, "title", "工单标题");
        required(row, "location", "服务地点");
        choice(row, "category", "工单类型", "报修", "投诉", "咨询", "其他");
        String status = choice(row, "status", "工单状态", "待派单", "处理中", "已完成", "已关闭");
        String before = previous == null ? "待派单" : str(previous.get("status"));
        if (!before.equals(status) && !switch (before) {
            case "待派单" -> "处理中".equals(status);
            case "处理中" -> "已完成".equals(status);
            case "已完成" -> Set.of("处理中", "已关闭").contains(status);
            default -> false;
        }) throw new IllegalArgumentException("工单需依次派单、处理、完成、回访关闭，未解决可从已完成退回处理中");
        if (!"待派单".equals(status)) required(row, "assignee", "处理人");
        if (Set.of("已完成", "已关闭").contains(status)) required(row, "resolution", "处理结果");
        if ("已关闭".equals(status)) required(row, "feedback", "回访意见");
    }

    static boolean collected(Map<String, Object> row) {
        return row.get("receipts") instanceof List<?> receipts && !receipts.isEmpty();
    }

    static void collect(Map<String, Object> bill, Map<String, Object> values, String operator) {
        BigDecimal payment = positive(values.get("amount"), "收款金额");
        String reference = required(new java.util.HashMap<>(values), "reference", "收款凭证号");
        List<Object> receipts = new ArrayList<>();
        if (bill.get("receipts") instanceof List<?> old) receipts.addAll(old);
        for (var receipt : receipts) {
            if (receipt instanceof Map<?, ?> item && reference.equals(item.get("reference"))) {
                throw new IllegalArgumentException("此账单已登记过该凭证号");
            }
        }
        BigDecimal total = BusinessRules.money(bill.get("receivedAmount")).add(payment);
        BigDecimal unpaid = BusinessRules.money(bill.get("amount")).subtract(total);
        if (unpaid.signum() < 0) throw new IllegalArgumentException("收款金额不能超过剩余欠费");
        receipts.add(Map.of("reference", reference, "amount", payment, "operator", operator, "time", now()));
        bill.put("receipts", receipts);
        bill.put("receivedAmount", total);
        bill.put("arrears", unpaid);
        bill.put("status", unpaid.signum() == 0 ? "已缴清" : "部分缴纳");
        bill.put("updatedAt", now());
    }

    static BigDecimal positive(Object value, String label) {
        String text = str(value).trim();
        if (!text.matches("[0-9]{1,10}(\\.[0-9]{1,2})?") || new BigDecimal(text).signum() <= 0) {
            throw new IllegalArgumentException(label + "必须大于零，最多十位整数和两位小数");
        }
        return new BigDecimal(text);
    }

    private static void validDate(Map<String, Object> row, String key, String label) {
        try {
            LocalDate.parse(required(row, key, label));
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException(label + "格式无效");
        }
    }

    private static String choice(Map<String, Object> row, String key, String label, String... choices) {
        String value = required(row, key, label);
        if (!List.of(choices).contains(value)) throw new IllegalArgumentException("请选择有效的" + label);
        return value;
    }

    private static String required(Map<String, Object> row, String key, String label) {
        String value = row.get(key) instanceof String text ? text.trim() : "";
        if (value.isEmpty() || value.length() > 500) throw new IllegalArgumentException(label + "不能为空或超过 500 字");
        row.put(key, value);
        return value;
    }
}
