package com.cscec.wuye.service;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PlanRemindersTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 5, 17);

    @Test
    void includesOnlyActiveProjectsOverFifteenDaysOldWithinPlanScope() {
        List<Map<String, Object>> projects = List.of(
                Map.of("id", "overdue", "type", "项目", "entryDate", "2026-05-01"),
                Map.of("id", "boundary", "type", "项目", "entryDate", "2026-05-02"),
                Map.of("id", "legacy", "type", "项目", "entryDate", "未知"),
                Map.of("id", "other", "type", "项目", "entryDate", "2026-04-01"),
                Map.of("id", "closed", "type", "项目", "entryDate", "2026-04-01", "status", "停用"));
        var hierarchy = new OrganizationAccess(projects);
        var result = BusinessService.planReminders(projects, hierarchy,
                Set.of("overdue", "boundary", "legacy", "closed"), List.of(), TODAY);
        assertEquals(List.of(Map.of("projectId", "overdue", "draftId", "")), result);
    }

    @Test
    void resumesDraftUnlessProjectAlreadyHasASubmittedPlan() {
        List<Map<String, Object>> projects = List.of(
                Map.of("id", "one", "type", "项目", "entryDate", "2026-05-01"),
                Map.of("id", "two", "type", "项目", "entryDate", "2026-05-01"),
                Map.of("id", "three", "type", "项目", "entryDate", "2026-05-01"));
        List<Map<String, Object>> plans = List.of(
                Map.of("id", "A", "projectId", "one", "status", "已驳回"),
                Map.of("id", "B", "projectId", "two", "status", "已审批"),
                Map.of("id", "C", "projectId", "two", "status", "草稿"),
                Map.of("id", "D", "projectId", "three", "status", "草稿"),
                Map.of("id", "E", "projectId", "three", "status", "待审批"));
        var result = BusinessService.planReminders(projects, new OrganizationAccess(projects), null, plans, TODAY);
        assertEquals(List.of(Map.of("projectId", "one", "draftId", "A")), result);
    }
}
