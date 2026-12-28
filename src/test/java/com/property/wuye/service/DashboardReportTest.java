package com.property.wuye.service;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static com.property.wuye.util.RecordValues.number;

class DashboardReportTest {
    @Test
    void filtersByScopeTypeAndPeriodAndSeparatesSalesFromStatements() {
        var projects = List.of(Map.<String,Object>of("id","A","type","项目","name","住宅区","propertyType","住宅"),
                Map.<String,Object>of("id","B","type","项目","name","工地","propertyType","工地"));
        var selected = new DashboardFilter("2026","","","工地","property","2026-10","2026-12");
        var report = DashboardReport.calculate(key -> switch (key) {
            case "cashierRecords" -> List.of(Map.of("projectId","B","date","2026-10-02","income",100),
                    Map.of("projectId","B","date","2026-09-30","income",100));
            case "revenueNew" -> List.of(Map.of("projectId","B","month","2026-11","income",800,"status","已审批"),
                    Map.of("projectId","B","month","2026-12","income",200,"approvalStatus","未提交"));
            case "salaryPayments" -> List.of(Map.of("projectId","B","month","2026-11","amount",78,"status","已审批"),
                    Map.of("projectId","B","month","2026-10","amount",42,"status","待审批"));
            default -> List.of();
        }, projects, selected, null);
        assertEquals(1, ((List<?>) report.get("projects")).size());
        assertEquals(100, number(report.get("sales")));
        assertEquals(800, number(report.get("income")));
        assertEquals(78, number(report.get("expenses")));
        assertEquals(List.of(), DashboardReport.calculate(k -> List.of(), projects, selected, Set.of("A")).get("projects"));
    }

    @Test
    void rejectsInvalidAndReversedRanges() {
        assertThrows(IllegalArgumentException.class, () -> new DashboardFilter("2025","","","","","2025-12","2025-10"));
        assertThrows(IllegalArgumentException.class, () -> new DashboardFilter("2025","","","","","2025-15",""));
    }
}
