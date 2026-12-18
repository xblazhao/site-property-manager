package com.cscec.wuye.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static com.cscec.wuye.util.RecordValues.str;

/** Validation shared by the assessment editors and spreadsheet imports. */
final class AssessmentRules {
    private AssessmentRules() {}

    static void validate(BusinessService store, String module, Map<String, Object> row) {
        String project = str(row.get("projectId"));
        if (store.table("organizations").stream().noneMatch(org ->
                project.equals(org.get("id")) && OrganizationAccess.PROJECT.equals(org.get("type")))) {
            throw new IllegalArgumentException("请选择有效的项目");
        }
        if ("satisfactionSurveys".equals(module)) {
            String month = str(row.get("month")).trim();
            if (!month.matches("0?[1-9]|1[0-2]|\\d{4}-?(0[1-9]|1[0-2])")) {
                throw new IllegalArgumentException("请填写有效的调查月份");
            }
            row.put("score", score(row.get("score"), "满意度得分"));
            return;
        }
        if (!str(row.get("period")).matches("\\d{4}-(0[1-9]|1[0-2])")) {
            throw new IllegalArgumentException("请选择有效的考核月份");
        }
        if ("staffAssessments".equals(module)) {
            validateStaff(store, row, project);
        }
    }

    private static void validateStaff(BusinessService store, Map<String, Object> row, String project) {
        if (row.get("items") == null) return;
        if (!(row.get("items") instanceof List<?> items)) throw new IllegalArgumentException("考核明细格式有误");
        List<Map<String, Object>> details = new ArrayList<>();
        for (Object item : items) {
            if (!(item instanceof Map<?, ?> line)) throw new IllegalArgumentException("考核明细格式有误");
            String id = str(line.get("employeeId"));
            var employee = store.table("employees").stream().filter(person ->
                            id.equals(person.get("id")) && project.equals(person.get("projectId")))
                    .findFirst().orElseThrow(() -> new IllegalArgumentException("请选择本项目的物业人员"));
            Map<String, Object> detail = new LinkedHashMap<>();
            detail.put("employeeId", id);
            detail.put("employeeName", employee.get("name"));
            detail.put("inspector", str(line.get("inspector")).trim());
            String position = str(line.get("position")).trim();
            detail.put("position", position.isEmpty() ? str(employee.get("category")) : position);
            detail.put("score", score(line.get("score"), "工勤人员考核分数"));
            details.add(detail);
        }
        row.put("items", details);
    }

    private static double score(Object value, String label) {
        try {
            double result = Double.parseDouble(str(value).trim());
            if (Double.isFinite(result) && result >= 0 && result <= 100) return result;
        } catch (NumberFormatException ignored) {
            // Blank or non-numeric spreadsheet cells must not silently turn into zeroes.
        }
        throw new IllegalArgumentException(label + "应为 0 至 100 的数字");
    }
}
