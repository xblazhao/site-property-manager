package com.cscec.wuye.service;

import com.cscec.wuye.config.AppConfig;
import com.cscec.wuye.dao.BusinessRecordDao;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.cscec.wuye.util.RecordValues.number;
import static com.cscec.wuye.util.RecordValues.str;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Explicit integration suite for MySQL 8. Run with -Dtest=BusinessServiceMySqlIT test,
 * APP_INITIALIZE_DEMO=true and DB_URL/DB_USERNAME/DB_PASSWORD pointing to a fresh, disposable
 * 127.0.0.1 schema named wuye_test_*. A non-empty schema is rejected. Checks Flyway startup, project
 * isolation, workflow revision history, settlement and file persistence. The runner owns schema cleanup.
 */
class BusinessServiceMySqlIT {
    private static BusinessRecordDao database;
    private static BusinessService service;
    private static Map<String, Object> admin;
    private static Map<String, Object> user;

    @BeforeAll
    static void start(@TempDir Path directory) throws Exception {
        var config = new AppConfig();
        String url = config.get("db.url");
        assertTrue(url.matches("jdbc:mysql://127\\.0\\.0\\.1:\\d+/wuye_test_[a-zA-Z0-9_]+(?:\\?.*)?"));
        assertTrue(config.getBoolean("app.initializeDemo"));
        try (var connection = DriverManager.getConnection(url, config.get("db.username"), config.get("db.password"));
             var stmt = connection.createStatement();
             var result = stmt.executeQuery("SHOW TABLES")) {
            assertFalse(result.next(), "Use an empty test schema");
        }
        database = new BusinessRecordDao(config);
        service = new BusinessService(directory, config, database);
        admin = service.user("manager");
        user = service.user("user");
    }

    @AfterAll
    static void stop() {
        if (database != null) database.close();
    }

    @Test
    void newRevenueReachesTheMonthlyReportOnlyAfterApprovalAndLegacyEditsRequireReview() throws Exception {
        var filter = new DashboardFilter("2027", "P001", "", "新模式", "project", "2027-02", "2027-02");
        var draft = service.create("revenueNew", Map.of("projectId", "P001", "month", "2027-02",
                "canteenIncome", 550, "marketIncome", 250.25, "cashIncome", 50, "status", "已审批"), user);
        assertEquals("草稿", draft.get("status"));
        assertEquals(0.0, service.dashboard(admin, filter).get("income"));
        String instance = str(service.submit("revenueNew", str(draft.get("id")), user).get("workflowInstanceId"));
        assertEquals(0.0, service.dashboard(admin, filter).get("income"));
        service.approve(instance, "pass", "通过", admin);
        var report = service.dashboard(admin, filter);
        assertEquals(850.25, report.get("income"));
        var monthly = (List<?>) report.get("months");
        assertEquals(1, monthly.size());
        assertEquals(850.25, ((Map<?, ?>) monthly.get(0)).get("income"));
        var legacy = new DashboardFilter("2026", "P001", "", "新模式", "project", "2026-01", "2026-01");
        double previous = number(service.dashboard(admin, legacy).get("income"));
        double oldIncome = number(service.find("revenueNew", "RN11").get("income"));
        var edited = service.update("revenueNew", "RN11", Map.of("canteenIncome", 550, "marketIncome", 200), user);
        assertEquals("草稿", edited.get("status"));
        assertEquals(previous - oldIncome, service.dashboard(admin, legacy).get("income"));
    }

    @Test
    void documentsRequireBothLibraryPermissionAndAnAllowedRoleOnTheSelectedProject() throws Exception {
        String permission = str(service.create("roles", Map.of("roleCode", "DOC_ACCESS", "organizationType", "项目",
                "name", "资料访问", "status", "启用"), admin).get("id"));
        String confidential = str(service.create("roles", Map.of("roleCode", "DOC_REVIEW", "organizationType", "项目",
                "name", "资料复核", "status", "启用"), admin).get("id"));
        service.update("permissionSettings", permission, Map.of("modules", List.of("library")), admin);
        var reader = service.create("users", Map.of("username", "documentreviewer", "password", "demo-test",
                "organizationId", "C001", "name", "资料复核员", "status", "启用"), admin);
        var restricted = service.create("library", Map.of("projectId", "P001", "title", "受限资料", "allowedRoles",
                List.of(confidential), "fileName", "文档.pdf", "fileContent", "AQID"), admin);
        String id = str(restricted.get("id"));
        service.create("positions", Map.of("userId", reader.get("id"), "organizationId", "P002",
                "roleId", confidential, "status", "启用"), admin);
        assertThrows(SecurityException.class, () -> service.list("library", reader, RecordFilter.NONE));
        service.create("positions", Map.of("userId", reader.get("id"), "organizationId", "P001",
                "roleId", permission, "status", "启用"), admin);
        var filter = new RecordFilter("", "", "", "", Map.of("eq_id", id));
        assertTrue(service.list("library", reader, filter).isEmpty());
        assertThrows(SecurityException.class, () -> service.file(id, reader));
        assertThrows(SecurityException.class, () -> service.workflowDetail("library", id, "", reader));
        assertThrows(SecurityException.class, () -> service.update("library", id, Map.of("allowedRoles", List.of()), reader));
        assertThrows(SecurityException.class, () -> service.file(id, user));
        assertThrows(IllegalArgumentException.class, () -> service.update("library", id, Map.of("allowedRoles", "invalid"), admin));
        service.create("positions", Map.of("userId", reader.get("id"), "organizationId", "P001",
                "roleId", confidential, "status", "启用"), admin);
        assertEquals(1, service.list("library", reader, filter).size());
        assertEquals("文档.pdf", service.file(id, reader).get("fileName"));
        service.update("library", id, Map.of("allowedRoles", List.of("R002")), admin);
        assertEquals("文档.pdf", service.file(id, user).get("fileName"));
        assertTrue(service.list("library", reader, filter).isEmpty());
        service.update("library", id, Map.of("allowedRoles", List.of()), admin);
        assertEquals("文档.pdf", service.file(id, reader).get("fileName"));
        assertEquals(1, service.list("library", user, new RecordFilter("", "", "", "", Map.of("eq_id", "LIB01"))).size());
        service.update("library", id, Map.of("projectId", "P002", "allowedRoles", List.of(confidential)), admin);
        assertThrows(SecurityException.class, () -> service.file(id, reader));
        assertTrue(service.list("library", reader, filter).isEmpty());
    }

    @Test
    void newResponsibilityWorkflowPreservesSignedRecordsAndPlansNeedNoFile() throws Exception {
        assertEquals("已定标", service.find("tenders", "TD01").get("status"));
        assertEquals("已签订", service.find("responsibilities", "RT01").get("status"));
        assertThrows(IllegalStateException.class, () -> service.submit("responsibilities", "RT01", admin));
        assertThrows(IllegalArgumentException.class, () -> service.submit("tenders", "TD01", admin));
        for (String module : List.of("responsibilities", "plans")) {
            var record = service.create(module, Map.of("projectId", "P001", "title", "无附件流程测试", "status", "已审批"), user);
            assertEquals("草稿", record.get("status"));
            String id = str(record.get("id"));
            String approval = str(service.submit(module, id, user).get("workflowInstanceId"));
            assertEquals("待审批", service.find(module, id).get("status"));
            int steps = "plans".equals(module) ? 6 : 1;
            for (int i = 0; i < steps; i++) service.approve(approval, "pass", "通过", admin);
            assertEquals("已审批", service.find(module, id).get("status"));
            assertThrows(IllegalStateException.class, () -> service.update(module, id, Map.of("title", "不可修改"), admin));
        }
    }

    @Test
    void allLedgersReadAndNewModulesAppearInRolePermissions() throws Exception {
        var bootstrap = service.bootstrap(admin);
        var modules = (Set<?>) bootstrap.get("allowedModules");
        var grantable = (Set<?>) bootstrap.get("grantableModules");
        assertTrue(grantable.containsAll(Set.of("satisfactionSurveys", "staffAssessments", "redBlackEntries")));
        assertFalse(grantable.contains("users"));
        for (Object key : modules) {
            if (Set.of("todo", "approvalRecords", "workflowFlow", "companyDashboard", "branchDashboard", "projectDashboard").contains(key)) continue;
            assertNotNull(service.list(str(key), admin, RecordFilter.NONE), str(key));
        }
        assertThrows(SecurityException.class, () -> service.list("users", user, RecordFilter.NONE));
        assertThrows(SecurityException.class, () -> service.workflowDefinitions(user));
        assertThrows(SecurityException.class, () -> service.workflowPreview("users", user));
        assertThrows(SecurityException.class, () -> service.create("redBlackList", Map.of(), admin));
    }

    @Test
    void scopedRoleCanOnlyReadAndWriteItsOwnProject() throws Exception {
        var role = service.create("roles", Map.of("roleCode", "SURVEY", "organizationType", "项目",
                "name", "满意度填报员", "status", "启用"), admin);
        var account = service.create("users", Map.of("username", "survey", "password", "demo-test",
                "organizationId", "C001", "name", "测试填报员", "status", "启用"), admin);
        service.update("permissionSettings", str(role.get("id")), Map.of("modules", List.of("satisfactionSurveys")), admin);
        service.create("positions", Map.of("organizationId", "P001", "roleId", role.get("id"),
                "userId", account.get("id"), "status", "启用"), admin);
        var operator = service.user("survey");
        var own = service.create("satisfactionSurveys", Map.of("month", 2, "score", "90.5"), operator);
        var other = service.create("satisfactionSurveys", Map.of("projectId", "P002", "month", 2, "score", 70), admin);
        var filter = new RecordFilter("", "", "2", "", Map.of("in_projectId", "P001,P002", "from_score", "80"));
        assertEquals("P001", own.get("projectId"));
        assertEquals("测试填报员", own.get("name"));
        assertEquals(List.of(own), service.list("satisfactionSurveys", operator, filter));
        assertEquals(1, service.list("satisfactionSurveys", operator, RecordFilter.NONE).size());
        assertThrows(SecurityException.class, () -> service.list("redBlackEntries", operator, RecordFilter.NONE));
        assertThrows(SecurityException.class, () -> service.workflowPreview("staffAssessments", operator));
        assertTrue(service.workflowPreview("satisfactionSurveys", operator).isEmpty());
        assertThrows(SecurityException.class, () -> service.update("satisfactionSurveys", str(other.get("id")), Map.of("score", 71), operator));
        assertThrows(SecurityException.class, () -> service.update("satisfactionSurveys", str(own.get("id")), Map.of("projectId", "P002"), operator));
        assertThrows(SecurityException.class, () -> service.delete("satisfactionSurveys", str(own.get("id")), operator));
        service.delete("satisfactionSurveys", str(own.get("id")), admin);
        assertTrue(service.list("satisfactionSurveys", operator, RecordFilter.NONE).isEmpty());
    }

    @Test
    void staffApprovalCanBeRejectedAndResubmittedWithoutOverwritingHistory() throws Exception {
        var form = service.create("staffAssessments", Map.of("projectId", "P001", "period", "2026-11",
                "status", "已审批", "approvalStatus", "审批通过"), user);
        String id = str(form.get("id"));
        assertEquals("草稿", form.get("status"));
        assertThrows(IllegalStateException.class, () -> service.submit("staffAssessments", id, user));
        assertThrows(IllegalArgumentException.class, () -> service.update("staffAssessments", id,
                Map.of("items", List.of(Map.of("employeeId", "E005", "score", 88))), user));
        service.update("staffAssessments", id, Map.of("items", List.of(
                Map.of("inspector", "检查员", "employeeId", "E001", "score", 94))), user);
        String first = str(service.submit("staffAssessments", id, user).get("workflowInstanceId"));
        assertThrows(IllegalStateException.class, () -> service.update("staffAssessments", id, Map.of(), user));
        service.approve(first, "reject", "核对明细", admin);
        String second = str(service.submit("staffAssessments", id, user).get("workflowInstanceId"));
        assertNotEquals(first, second);
        service.approve(second, "pass", "通过", admin);
        assertEquals("已审批", service.find("staffAssessments", id).get("status"));
        assertEquals("已驳回", ((Map<?, ?>) service.workflowDetail("staffAssessments", id, first, admin).get("instance")).get("status"));
        assertEquals("已通过", ((Map<?, ?>) service.workflowDetail("staffAssessments", id, second, admin).get("instance")).get("status"));
        assertThrows(IllegalStateException.class, () -> service.approve(second, "pass", "", admin));
    }

    @Test
    void multiLineReceiptAndApprovalSettleOnceAndKeepVoucherSeparate() throws Exception {
        var purchase = service.create("purchases", Map.of("projectId", "P001", "category", "工人食堂",
                "supplierId", "S001", "purchaseDate", "2026-11-20", "items", List.of(
                        Map.of("materialName", "大米", "quantity", 10, "price", 2.25),
                        Map.of("materialName", "鸡蛋", "quantity", 5, "price", 10))), user);
        String orderId = str(purchase.get("id"));
        assertThrows(IllegalStateException.class, () -> service.receive(orderId, Map.of(), admin));
        String orderApproval = str(service.submit("purchases", orderId, user).get("workflowInstanceId"));
        for (int i = 0; i < 3; i++) service.approve(orderApproval, "pass", "同意", admin);
        var received = service.receive(orderId, Map.of("items", List.of(Map.of("actualQuantity", 8))), user);
        assertEquals(68.0, received.get("actualAmount"));
        assertThrows(IllegalStateException.class, () -> service.receive(orderId, Map.of(), user));
        var payment = service.create("materialPayments", Map.of("projectId", "P001", "month", "2026-11",
                "accountId", "A001", "purchaseId", orderId, "amount", 60.25, "fileName", "付款单.pdf", "fileContent", "AQID"), user);
        String id = str(payment.get("id"));
        var file = Map.<String, Object>of("fileName", "凭证.pdf", "fileContent", "BAUG", "amount", 1);
        assertThrows(IllegalStateException.class, () -> service.uploadVoucher("materialPayments", id, file, user));
        double balance = number(service.find("accounts", "A001").get("balance"));
        String approval = str(service.submit("materialPayments", id, user).get("workflowInstanceId"));
        for (int i = 0; i < 3; i++) service.approve(approval, "pass", "同意", admin);
        assertEquals(balance, number(service.find("accounts", "A001").get("balance")));
        service.approve(approval, "pass", "通过", admin);
        assertThrows(IllegalStateException.class, () -> service.approve(approval, "pass", "", admin));
        assertEquals(balance - 60.25, number(service.find("accounts", "A001").get("balance")));
        assertEquals(60.25, service.find("purchases", orderId).get("paidAmount"));
        var paid = service.uploadVoucher("materialPayments", id, file, user);
        assertEquals(60.25, paid.get("amount"));
        assertEquals("凭证.pdf", paid.get("voucherName"));
        assertFalse(paid.containsKey("voucherPath"));
        assertAttachment("materialPayments", id, "file", "AQID");
        assertAttachment("materialPayments", id, "voucher", "BAUG");
    }

    @Test
    void aPublishedRevisionAffectsOnlyNewInstancesAndUsesTheConfiguredProjectRole() throws Exception {
        String module = "leaves";
        String before = str(service.create(module, Map.of("projectId", "P001"), user).get("id"));
        String first = str(service.submit(module, before, user).get("workflowInstanceId"));
        var values = Map.<String, Object>of("module", module, "version", 2, "flowName", "请假流程新版",
                "flowCode", "FLOW_LEAVES", "copyFrom", "FD-leaves", "page", "leave-list");
        assertThrows(SecurityException.class, () -> service.saveWorkflow(values, user));
        var draft = service.saveWorkflow(values, admin);
        String flowId = str(draft.get("id"));
        assertEquals(1, service.workflowPreview(module, user).size());
        assertEquals("FD-leaves", service.workflowPreview(module, user).get(0).get("id"));
        assertEquals("0", str(draft.get("enabled")));
        assertThrows(IllegalArgumentException.class, () -> service.saveWorkflow(values, admin));
        assertThrows(SecurityException.class, () -> service.publishWorkflow(flowId, user));
        var edited = service.saveWorkflow(Map.of("id", flowId, "module", module, "version", 2,
                "flowCode", "FLOW_LEAVES", "flowName", "请假双人审批"), admin);
        var nodes = (List<?>) edited.get("nodes");
        assertEquals(1, nodes.size());
        String nodeId = str(((Map<?, ?>) nodes.get(0)).get("id"));
        var role = service.create("roles", Map.of("roleCode", "LEAVE", "organizationType", "项目",
                "name", "请假专员", "status", "启用"), admin);
        String roleId = str(role.get("id"));
        service.update("permissionSettings", roleId, Map.of("modules", List.of(module)), admin);
        var reviewer = service.create("users", Map.of("username", "reviewer", "password", "demo-test",
                "organizationId", "P001", "name", "审核专员", "status", "启用"), admin);
        service.create("positions", Map.of("userId", reviewer.get("id"), "organizationId", "P001",
                "roleId", roleId, "status", "启用"), admin);
        var node = service.create("workflowNodes", Map.of("flowId", flowId, "roleId", roleId,
                "nodeName", "专员审批", "previousId", nodeId), admin);
        assertEquals(nodeId, node.get("previousId"));
        assertEquals(2, node.get("nodeOrder"));
        var configured = service.update("workflowNodes", str(node.get("id")),
                Map.of("nodeName", "专员终审", "condition", "核实申请理由"), admin);
        assertEquals("核实申请理由", configured.get("condition"));
        assertEquals("1", str(service.publishWorkflow(flowId, admin).get("enabled")));
        var preview = service.workflowPreview(module, user);
        assertEquals(1, preview.size());
        assertEquals(flowId, preview.get(0).get("id"));
        assertEquals("leaves", preview.get(0).get("module"));
        assertEquals(2, ((List<?>) preview.get(0).get("nodes")).size());
        assertThrows(IllegalStateException.class, () -> service.deleteWorkflow(flowId, admin));
        assertThrows(IllegalStateException.class, () -> service.delete("workflowNodes", nodeId, admin));
        assertThrows(IllegalStateException.class, () -> service.update("workflowNodes", nodeId, Map.of("nodeName", "越权变更"), admin));
        assertThrows(IllegalStateException.class, () -> service.publishWorkflow("FD-leaves", admin));
        service.approve(first, "pass", "仍按原流程", admin);
        var original = service.workflowDetail(module, before, first, admin);
        assertEquals(1, original.get("version"));
        assertEquals(1, ((List<?>) original.get("nodes")).size());
        String after = str(service.create(module, Map.of("projectId", "P001"), user).get("id"));
        String second = str(service.submit(module, after, user).get("workflowInstanceId"));
        var detail = service.workflowDetail(module, after, second, admin);
        assertEquals(2, detail.get("version"));
        assertEquals(2, ((List<?>) detail.get("nodes")).size());
        assertEquals("请假双人审批", detail.get("flowName"));
        service.approve(second, "pass", "同意", admin);
        assertThrows(IllegalArgumentException.class, () -> service.update("permissionSettings", roleId, Map.of("modules", List.of()), admin));
        assertThrows(SecurityException.class, () -> service.approve(second, "pass", "不得代替业务角色", admin));
        service.approve(second, "pass", "审核通过", reviewer);
        assertEquals("已审批", service.find(module, after).get("status"));
        assertEquals(2, service.todos(user, "history").stream().filter(row -> second.equals(row.get("id")))
                .findFirst().orElseThrow().get("version"));
    }

    @Test
    void aDraftWithoutApprovalNodesCannotBePublished() throws Exception {
        var draft = service.saveWorkflow(Map.of("module", "attendanceCorrections", "version", 2,
                "flowName", "补卡审批", "flowCode", "FIX_ATTENDANCE"), admin);
        String id = str(draft.get("id"));
        String nodeId = str(((Map<?, ?>) ((List<?>) draft.get("nodes")).get(0)).get("id"));
        service.delete("workflowNodes", nodeId, admin);
        assertThrows(IllegalArgumentException.class, () -> service.publishWorkflow(id, admin));
        service.deleteWorkflow(id, admin);
        assertTrue(service.workflowDefinitions(admin).stream().noneMatch(row -> id.equals(row.get("id"))));
    }

    @Test
    void bulkSalariesCheckAmountsProjectsAndDuplicateEmployeesAndKeepSinglePaymentSupport() throws Exception {
        var lines = List.of(Map.of("employeeId", "E001", "actualSalary", 10.05),
                Map.of("employeeId", "E002", "actualSalary", 20.15));
        var payroll = service.create("salaryPayments", Map.of("projectId", "P001", "month", "2026-11",
                "amount", 30.20, "items", lines), user);
        assertEquals(2, ((List<?>) payroll.get("items")).size());
        String id = str(payroll.get("id"));
        assertThrows(IllegalArgumentException.class, () -> service.update("salaryPayments", id, Map.of("paymentCap", 30.19), user));
        assertThrows(IllegalArgumentException.class, () -> service.update("salaryPayments", id, Map.of("amount", 30.21), user));
        assertThrows(IllegalArgumentException.class, () -> service.update("salaryPayments", id, Map.of("amount", 20.1,
                "items", List.of(lines.get(0), lines.get(0))), user));
        assertThrows(IllegalArgumentException.class, () -> service.update("salaryPayments", id,
                Map.of("items", List.of(Map.of("employeeId", "E005", "actualSalary", 30.2))), user));
        var salary = service.create("salaryPayments", Map.of("projectId", "P001", "month", "2026-11",
                "amount", 200, "employeeId", "E003"), user);
        assertFalse(str(salary.get("employeeName")).isBlank());
        String bill = str(salary.get("billNo"));
        service.delete("salaryPayments", id, admin);
        var utility = service.create("utilityPayments", Map.of("projectId", "P001", "amount", 50), user);
        assertNotEquals(bill, utility.get("billNo"));
        assertNotEquals(bill, service.nextBill("salaryPayments"));
    }

    @Test
    void pendingBonusRequestUsesOriginalRoleEvenAfterRebindingTheLiveVersion() throws Exception {
        String module = "bonusRequests";
        var role = service.create("roles", Map.of("roleCode", "BONUS", "organizationType", "项目",
                "name", "奖金专员", "status", "启用"), admin);
        String roleId = str(role.get("id"));
        service.update("permissionSettings", roleId, Map.of("modules", List.of(module)), admin);
        var reviewer = service.create("users", Map.of("username", "bonusreviewer", "password", "demo-test",
                "organizationId", "P001", "name", "奖金专员", "status", "启用"), admin);
        service.create("positions", Map.of("userId", reviewer.get("id"), "organizationId", "P001",
                "roleId", roleId, "status", "启用"), admin);
        String nodeId = "FN-bonusRequests-1";
        service.update("workflowNodes", nodeId, Map.of("roleId", roleId), admin);
        var request = service.create(module, Map.of("amount", 100, "projectId", "P001"), user);
        String instance = str(service.submit(module, str(request.get("id")), user).get("workflowInstanceId"));
        service.update("workflowNodes", nodeId, Map.of("roleId", ""), admin);
        assertThrows(IllegalArgumentException.class, () -> service.update("permissionSettings", roleId, Map.of("modules", List.of()), admin));
        assertThrows(SecurityException.class, () -> service.approve(instance, "pass", "", admin));
        service.approve(instance, "pass", "通过", reviewer);
        service.update("permissionSettings", roleId, Map.of("modules", List.of()), admin);
    }

    @Test
    void redBlackScoresAndRankAreManualAndBlankValuesRemainBlank() throws Exception {
        var manual = service.create("redBlackEntries", Map.of("projectId", "P001", "period", "2027-04",
                "managerQuality", 95, "workerQuality", 87, "totalScore", 66.25, "rank", 9), user);
        String id = str(manual.get("id"));
        assertEquals(66.25, manual.get("totalScore"));
        assertEquals(9, manual.get("rank"));
        service.update("redBlackEntries", id, Map.of("workerQuality", 0, "adjustedScore", 98.5), user);
        var listed = service.list("redBlackEntries", admin, new RecordFilter("", "", "", "", Map.of("eq_id", id))).get(0);
        assertEquals(66.25, listed.get("totalScore"));
        assertEquals(9, listed.get("rank"));
        assertFalse(listed.containsKey("managerSurvey"));
        var blank = service.create("redBlackEntries", Map.of("projectId", "P001", "period", "2027-04"), user);
        var result = service.list("redBlackEntries", user, new RecordFilter("", "", "", "",
                Map.of("eq_id", str(blank.get("id"))))).get(0);
        assertFalse(result.containsKey("totalScore"));
        assertFalse(result.containsKey("rank"));
    }

    @Test
    void redBlackEntriesPersistWithIndependentAttachmentsAndDerivedBranch() throws Exception {
        var row = service.create("redBlackEntries", Map.of("projectId", "P001", "period", "2026-10",
                "managerQuality", 90, "workerQuality", 80, "noticeName", "整改.txt", "noticeContent", "AQID",
                "photoName", "照片.png", "photoContent", "BAUG"), user);
        assertFalse(row.containsKey("noticePath"));
        String id = str(row.get("id"));
        assertAttachment("redBlackEntries", id, "notice", "AQID");
        assertAttachment("redBlackEntries", id, "photo", "BAUG");
        var filter = new RecordFilter("", "", "", "", Map.of("eq_branchId", "B001", "eq_period", "2026-10"));
        assertEquals(1, service.list("redBlackEntries", admin, filter).size());
        var stored = database.load().get("redBlackEntries").stream().filter(r -> id.equals(r.get("id"))).findFirst().orElseThrow();
        assertFalse(stored.containsKey("totalScore"));
        assertFalse(stored.containsKey("rank"));
    }

    private void assertAttachment(String module, String id, String kind, String encoded) throws Exception {
        var result = service.file(module, id, kind, user);
        assertArrayEquals(Base64.getDecoder().decode(encoded), Files.readAllBytes(service.uploadedFile(str(result.get("filePath")))));
    }
}
