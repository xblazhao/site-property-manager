package com.property.wuye.service;

import com.property.wuye.config.AppConfig;
import com.property.wuye.dao.BusinessRecordDao;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.DriverManager;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static com.property.wuye.util.RecordValues.str;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Run with -Dtest=ProductionInitializationMySqlIT test on an empty disposable 127.0.0.1 MySQL 8
 * schema named wuye_test_*. Set DB_URL, DB_USERNAME, DB_PASSWORD, APP_INITIALIZE_DEMO=false and a
 * temporary APP_BOOTSTRAP_ADMIN_PASSWORD. The runner owns schema cleanup. No demo IDs are assumed.
 */
class ProductionInitializationMySqlIT {
    @Test
    void initializesCleanCompanyProjectsPayrollAndRestartsWithoutLosingWorkflowHistory(@TempDir Path dir) throws Exception {
        var config = new AppConfig();
        String url = config.get("db.url");
        assertTrue(url.matches("jdbc:mysql://127\\.0\\.0\\.1:\\d+/wuye_test_[a-zA-Z0-9_]+(?:\\?.*)?"));
        assertFalse(config.getBoolean("app.initializeDemo"));
        try (var connection = DriverManager.getConnection(url, config.get("db.username"), config.get("db.password"));
             var statement = connection.createStatement();
             var tables = statement.executeQuery("SHOW TABLES")) {
            assertFalse(tables.next(), "Use an empty test schema");
        }
        String projectId, salaryId, instanceId;
        try (var database = new BusinessRecordDao(config)) {
            if (config.get("app.bootstrapAdminPassword").length() < 15) {
                assertThrows(IllegalStateException.class, () -> new BusinessService(dir, config, database));
                assertFalse(database.hasInitializationMarker());
                return;
            }
            var service = new BusinessService(dir, config, database);
            var admin = service.login("manager", config.get("app.bootstrapAdminPassword"));
            assertFalse(admin.containsKey("passwordHash"));
            assertThrows(SecurityException.class, () -> service.user("supplier"));
            assertTrue(service.list("projects", admin, RecordFilter.NONE).isEmpty());
            var company = service.create("organizations", Map.of("type", "公司", "name", "测试总公司"), admin);
            var branch = service.create("organizations", Map.of("type", "分公司", "name", "一分公司", "parentId", company.get("id")), admin);
            var values = new LinkedHashMap<String, Object>();
            values.putAll(Map.of("name", "一号项目", "parentId", branch.get("id"), "contractName", "服务合同",
                    "location", "上海", "projectCode", "001", "propertyType", "住宅"));
            values.putAll(Map.of("buildingArea", "20000",
                    "contractAmount", 123456.78, "entryDate", "2026-01-01", "startDate", "2026-01-02", "endDate", "2026-04-11",
                    "longitude", 121.477, "latitude", 31.225, "remark", "现场资料"));
            var project = service.create("projects", values, admin);
            projectId = str(project.get("id"));
            assertEquals("启用", project.get("status"));
            assertEquals("一分公司", project.get("branch"));
            assertEquals(branch.get("id"), project.get("branchId"));
            assertThrows(IllegalArgumentException.class, () -> service.update("projects", projectId, Map.of("endDate", "2025-12-31"), admin));
            assertThrows(IllegalArgumentException.class, () -> service.update("projects", projectId, Map.of("buildingArea", -10), admin));
            assertThrows(IllegalArgumentException.class, () -> service.update("projects", projectId, Map.of("latitude", 100), admin));
            var employee = service.create("employees", Map.of("projectId", projectId, "name", "测试员工", "category", "保洁",
                    "employmentStatus", "在职", "entryDate", "2026-01-02", "salary", 5000), admin);
            var bank = service.create("accounts", Map.of("projectId", projectId, "accountName", "临时账户", "balance", 6000), admin);
            var form = Map.<String, Object>of("projectId", projectId, "accountId", bank.get("id"), "month", "2026-01",
                    "amount", 4900, "paymentCap", 5000, "items", List.of(Map.of("employeeId", employee.get("id"),
                            "attendanceDays", 22, "grossSalary", 5000, "actualSalary", 4900, "remark", "测试")));
            var operator = service.create("users", Map.of("name", "工资经办", "username", "clerk", "organizationId", projectId,
                    "status", "启用", "password", "temporary-fixture-password"), admin);
            var role = service.create("roles", Map.of("roleCode", "PAYROLL", "organizationType", "项目",
                    "name", "工资经办", "status", "启用"), admin);
            service.update("permissionSettings", str(role.get("id")), Map.of("modules", List.of("salaryPayments")), admin);
            service.create("positions", Map.of("organizationId", projectId, "userId", operator.get("id"),
                    "roleId", role.get("id"), "status", "启用"), admin);
            salaryId = str(service.create("salaryPayments", form, operator).get("id"));
            instanceId = str(service.submit("salaryPayments", salaryId, operator).get("workflowInstanceId"));
            String approval = instanceId;
            assertThrows(SecurityException.class, () -> service.approve(approval, "pass", "", operator));
            service.approve(instanceId, "pass", "审核通过", admin);
            assertEquals(1100.0, service.find("accounts", str(bank.get("id"))).get("balance"));
            service.uploadVoucher("salaryPayments", salaryId, Map.of("fileName", "工资凭证.pdf", "fileContent", "AAE="), admin);
            var draft = service.saveWorkflow(Map.of("module", "salaryPayments", "version", 2,
                    "flowName", "工资审批新版", "flowCode", "FLOW_SALARYPAYMENTS"), admin);
            service.publishWorkflow(str(draft.get("id")), admin);
        }
        try (var database = new BusinessRecordDao(config)) {
            var restarted = new BusinessService(dir, config, database);
            var admin = restarted.user("manager");
            assertEquals(1, restarted.list("projects", admin, RecordFilter.NONE).size());
            var project = restarted.list("projects", admin, new RecordFilter(projectId, "", "", "", Map.of())).get(0);
            assertEquals("001", project.get("projectCode"));
            assertEquals("2026-01-02", project.get("startDate"));
            assertEquals(123456.78, project.get("contractAmount"));
            var history = restarted.workflowDetail("salaryPayments", salaryId, instanceId, admin);
            assertEquals(1, history.get("version"));
            var active = restarted.workflowDefinitions(admin).stream().filter(flow -> "salaryPayments".equals(flow.get("module"))
                    && "1".equals(str(flow.get("enabled")))).toList();
            assertEquals(1, active.size());
            assertEquals(2, active.get(0).get("version"));
            assertEquals(1, ((List<?>) history.get("nodes")).size());
            var payroll = (Map<?, ?>) history.get("record");
            assertEquals("已审批", payroll.get("status"));
            assertEquals("工资凭证.pdf", payroll.get("voucherName"));
            assertFalse(payroll.containsKey("voucherPath"));
            var line = (Map<?, ?>) ((List<?>) payroll.get("items")).get(0);
            assertEquals("测试员工", line.get("employeeName"));
            assertEquals(4900.0, ((Number) line.get("actualSalary")).doubleValue());
        }
    }
}
