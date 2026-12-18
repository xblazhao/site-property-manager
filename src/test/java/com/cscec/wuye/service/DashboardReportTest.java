package com.cscec.wuye.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class DashboardReportTest {
    private final Map<String, List<Map<String, Object>>> tables = new HashMap<>();

    @BeforeEach
    void seed() {
        SeedData.seed(tables);
    }

    private Map<String, Object> report(DashboardFilter filter, Set<String> scope) {
        return DashboardReport.calculate(key -> tables.getOrDefault(key, List.of()), filter, scope);
    }

    @Test
    void groupsSelectedPeriodAndIncludesOnlyApprovedPayments() {
        tables.get("materialPayments").add(Map.of("projectId", "P001", "month", "2026-10",
                "amount", 999, "status", "待审批"));
        var data = report(new DashboardFilter("2026", "", "华东经理部", "新模式", "company",
                "2026-10", "2026-10"), null);
        assertEquals(1, data.get("projectCount"));
        assertEquals(117000.0, data.get("income"));
        assertEquals(16800.0, data.get("cost"));
        assertEquals(100200.0, data.get("profit"));
        assertEquals(286500.0, data.get("accountBalance"));
        assertEquals(4025.0, data.get("inventory"));
        assertEquals(2, data.get("supplierCount"));
        assertEquals(13500.0, data.get("ciSaving"));
        assertEquals(7300.0, data.get("securitySaving"));
        for (String key : List.of("months", "projects", "branches")) {
            var groups = (List<?>) data.get(key);
            assertEquals(1, groups.size());
            assertEquals(data.get("total"), ((Map<?, ?>) groups.get(0)).get("total"));
        }
    }

    @Test
    void scopesApplyToAccountBalancesAndEveryBreakdown() {
        var data = report(new DashboardFilter("2026", "", "", "", "company"), Set.of("P002"));
        assertEquals(198200.0, data.get("accountBalance"));
        assertEquals(0.0, data.get("total"));
        assertEquals(1, data.get("projectCount"));
        assertEquals(1, ((List<?>) data.get("branches")).size());
        assertEquals(List.of(), data.get("months"));
        var outside = report(new DashboardFilter("2026", "P001", "", "", "project"), Set.of("P002"));
        assertEquals(0.0, outside.get("accountBalance"));
        assertEquals(0, outside.get("projectCount"));
    }

    @Test
    void filtersModesEvenWhenTheLedgerHasNoModeField() {
        var data = report(new DashboardFilter("2026", "", "", "老模式", "branch"), null);
        assertEquals(42000.0, data.get("income"));
        assertEquals(0.0, data.get("cost"));
        assertEquals(0.0, data.get("accountBalance"));
        assertEquals(1, data.get("projectCount"));
    }

    @Test
    void spansYearsWithoutAddingPriorCumulativePaymentsAgain() {
        tables.get("securityCosts").add(Map.of("projectId", "P001", "month", "2027-01",
                "cumulativePayment", 204000, "cumulativeSettlement", 250000, "contractAmount", 360000));
        var data = report(new DashboardFilter("2026", "P001", "", "", "project",
                "2026-10", "2027-01"), null);
        assertEquals(204000.0, data.get("cumulativePayment"));
        assertEquals(110000.0, data.get("securityUnsettled"));
        assertEquals(195000.0, data.get("income"));
        assertEquals(3, ((List<?>) data.get("months")).size());
    }

    @Test
    void annualRecordsAreCountedOnceOnlyForCompleteYearsAndNeverAsMonthlyRevenue() {
        var row = new HashMap<String, Object>(Map.of("projectId", "P001", "year", "2029", "annual", true,
                "createdAt", "2028-11-15", "status", "已审批", "canteenIncome", 800));
        FinanceRules.calculate(null, "revenueNew", row);
        tables.get("revenueNew").add(row);
        assertEquals("2029", BusinessRules.month(row));
        assertTrue(RecordFilter.fieldMatches(row, "from_month", "2029-01"));
        assertFalse(RecordFilter.fieldMatches(row, "to_month", "2029-11"));
        var full = report(new DashboardFilter("2029", "P001", "", "", "project"), null);
        assertEquals(800.0, full.get("income"));
        assertEquals(1, ((List<?>) full.get("months")).size());
        for (var point : (List<?>) full.get("trend")) assertEquals(0.0, ((Map<?, ?>) point).get("income"));
        for (String period : List.of("2028-11", "2029-01", "2029-11", "2029-12")) {
            assertEquals(0.0, report(new DashboardFilter("2029", "P001", "", "", "project", period, period), null).get("income"));
        }
        assertEquals(0.0, report(new DashboardFilter("2029", "P001", "", "", "project", "2029-02", "2030-01"), null).get("income"));
        assertEquals(800.0, report(new DashboardFilter("2029", "P001", "", "", "project", "2028-02", "2030-01"), null).get("income"));
    }

    @Test
    void rejectsInvalidAndReversedRanges() {
        assertThrows(IllegalArgumentException.class, () -> new DashboardFilter("2026", "", "", "", "company", "2026-13", "2027-01"));
        assertThrows(IllegalArgumentException.class, () -> new DashboardFilter("2026", "", "", "", "company", "2027-01", "2026-12"));
    }
}
