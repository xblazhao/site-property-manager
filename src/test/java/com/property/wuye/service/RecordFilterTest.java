package com.property.wuye.service;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RecordFilterTest {
    @Test
    void filtersAndSortsImportedNumbersByValue() {
        var filter = new RecordFilter("", "", "", "",
                Map.of("from_amount", "-3.50", "to_amount", "100", "sort", "amount:asc"));
        var rows = filter.apply(List.of(Map.of("amount", "100.00"), Map.of("amount", 9.3),
                Map.of("amount", -3.5), Map.of("amount", -10), Map.of("amount", "100.01"),
                Map.of("amount", "待定"), Map.of()));
        assertEquals(List.of(-3.5, 9.3, "100.00"), rows.stream().map(r -> r.get("amount")).toList());
    }

    @Test
    void dateAndMonthBoundsIncludeTheWholeLastDayOrMonth() {
        var filter = new RecordFilter("", "", "", "", Map.of("from_createdAt", "2026-11-01",
                "to_createdAt", "2026-11-30", "from_period", "2026-10", "to_period", "2026-11"));
        Map<String, Object> last = Map.of("createdAt", "2026-11-30 23:59:59", "period", "2026-11-29");
        Map<String, Object> first = Map.of("createdAt", "2026-11-01T00:00:00", "period", "2026-10");
        assertEquals(List.of(last, first), filter.apply(List.of(first, last,
                Map.of("createdAt", "2026-12-01", "period", "2026-10"),
                Map.of("createdAt", "2026-11-30", "period", "2026-12"), Map.of())));
    }

    @Test
    void filtersMatchProjectsAndBranchesByTheirCurrentDirectoryNames() {
        var project = Map.<String, Object>of("type", "项目", "id", "p1", "name", "东区项目", "parentName", "一分公司");
        var directory = new OrganizationAccess(List.of(
                Map.of("id", "b1", "name", "一分公司", "type", "分公司"), project));
        var record = new LinkedHashMap<String, Object>(Map.of("projectId", "p1", "branch", "旧名"));
        directory.describeProject(record);
        var filter = new RecordFilter("p1", "", "", "东区", Map.of("branchId", "b1", "eq_branch", "一分公司",
                "in_projectId", "p2, p1,p1", "like_projectName", "东区"));
        assertEquals(2, filter.apply(List.of(record, directory.describe(project))).size());
        assertTrue(RecordFilter.fieldMatches(Map.of(), "in_status", "草稿,未提交,"));
        assertFalse(RecordFilter.fieldMatches(record, "eq_branch", "旧名"));
    }

    @Test
    void handlesCalendarMonthsAndNumericSurveyMonthsWithoutConfusingOneWithTen() {
        var rows = List.<Map<String, Object>>of(Map.of("month", 1), Map.of("month", "01"), Map.of("month", 10),
                Map.of("purchaseDate", "2026-01-09", "createdAt", "2026-12-18"), Map.of("period", "2026-01"),
                Map.of("month", "202601"));
        assertEquals(5, new RecordFilter("", "", "1", "", Map.of()).apply(rows).size());
        assertEquals(3, new RecordFilter("", "", "2026-01", "", Map.of()).apply(rows).size());
        assertEquals(1, new RecordFilter("", "", "10", "", Map.of()).apply(rows).size());
    }
}
