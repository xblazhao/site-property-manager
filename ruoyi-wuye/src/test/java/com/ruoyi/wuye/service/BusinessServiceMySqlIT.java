package com.ruoyi.wuye.service;

import com.ruoyi.wuye.config.AppConfig;
import com.ruoyi.wuye.dao.BusinessRecordDao;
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

import static com.ruoyi.wuye.util.RecordValues.number;
import static com.ruoyi.wuye.util.RecordValues.str;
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
        user = service.create("users", Map.of("username","user","name","经办员","organizationId","P001",
                "password","temporary-fixture-password","status","启用"),admin);
        var role = service.create("roles",Map.of("roleCode","STAFF","name","经办","organizationType","项目","status","启用"),admin);
        service.update("permissionSettings", str(role.get("id")), Map.of("modules",List.of("purchases","salaryPayments","materialPayments",
                "utilityPayments","leaves","revenueNew","library","propertyFees","cashierRecords","salesSummary","stockMovements",
                "inventory","stocktakes","rooms","workOrders","inspections","propertyDashboard")),admin);
        service.create("positions",Map.of("organizationId","P001","userId",user.get("id"),"roleId",role.get("id"),"status","启用"),admin);
    }

    @AfterAll
    static void stop() {
        if (database != null) database.close();
    }

    @Test
    void newRevenueReachesTheMonthlyReportOnlyAfterApproval() throws Exception {
        var filter = new DashboardFilter("2027", "P001", "", "住宅", "project", "2027-02", "2027-02");
        var draft = service.create("revenueNew", Map.of("projectId", "P001", "month", "2027-02",
                "canteenIncome", 550, "marketIncome", 250.25, "cashIncome", 50, "status", "已审批"), user);
        assertEquals("草稿", draft.get("status"));
        assertEquals(0.0, number(service.dashboard(admin, filter).get("income")));
        String instance = str(service.submit("revenueNew", str(draft.get("id")), user).get("workflowInstanceId"));
        assertEquals(0.0, number(service.dashboard(admin, filter).get("income")));
        service.approve(instance, "pass", "通过", admin);
        var report = service.dashboard(admin, filter);
        assertEquals(850.25, number(report.get("income")));
    }

    @Test
    void documentsRequireBothLibraryPermissionAndAnAllowedRoleOnTheSelectedProject() throws Exception {
        String permission = str(service.create("roles", Map.of("roleCode", "DOC_ACCESS", "organizationType", "项目",
                "name", "资料访问", "status", "启用"), admin).get("id"));
        String confidential = str(service.create("roles", Map.of("roleCode", "DOC_REVIEW", "organizationType", "项目",
                "name", "资料复核", "status", "启用"), admin).get("id"));
        service.update("permissionSettings", permission, Map.of("modules", List.of("library")), admin);
        var reader = service.create("users", Map.of("username", "documentreviewer", "password", "temporary-fixture-password",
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
        assertThrows(IllegalArgumentException.class, () -> service.workflowDetail("library", id, "", reader));
        assertThrows(SecurityException.class, () -> service.update("library", id, Map.of("allowedRoles", List.of()), reader));
        assertThrows(SecurityException.class, () -> service.file(id, user));
        assertThrows(IllegalArgumentException.class, () -> service.update("library", id, Map.of("allowedRoles", "invalid"), admin));
        service.create("positions", Map.of("userId", reader.get("id"), "organizationId", "P001",
                "roleId", confidential, "status", "启用"), admin);
        assertEquals(1, service.list("library", reader, filter).size());
        assertEquals("文档.pdf", service.file(id, reader).get("fileName"));
        service.update("library", id, Map.of("allowedRoles", List.of(service.table("roles").stream().filter(r -> "STAFF".equals(r.get("roleCode"))).findFirst().orElseThrow().get("id"))), admin);
        assertEquals("文档.pdf", service.file(id, user).get("fileName"));
        assertTrue(service.list("library", reader, filter).isEmpty());
        service.update("library", id, Map.of("allowedRoles", List.of()), admin);
        assertEquals("文档.pdf", service.file(id, reader).get("fileName"));
        assertThrows(IllegalArgumentException.class, () -> service.update("library", id, Map.of("projectId", "P002"), admin));
    }

    @Test
    void scopedRoleCanOnlyReadAndWriteItsOwnProject() throws Exception {
        var role = service.create("roles", Map.of("roleCode", "SURVEY", "organizationType", "项目",
                "name", "满意度填报员", "status", "启用"), admin);
        var account = service.create("users", Map.of("username", "survey", "password", "temporary-fixture-password",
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
        assertThrows(SecurityException.class, () -> service.list("rooms", operator, RecordFilter.NONE));
        assertThrows(SecurityException.class, () -> service.workflowPreview("staffAssessments", operator));
        assertTrue(service.workflowPreview("satisfactionSurveys", operator).isEmpty());
        assertThrows(SecurityException.class, () -> service.update("satisfactionSurveys", str(other.get("id")), Map.of("score", 71), operator));
        assertThrows(SecurityException.class, () -> service.update("satisfactionSurveys", str(own.get("id")), Map.of("projectId", "P002"), operator));
        assertThrows(SecurityException.class, () -> service.delete("satisfactionSurveys", str(own.get("id")), operator));
        service.delete("satisfactionSurveys", str(own.get("id")), admin);
        assertTrue(service.list("satisfactionSurveys", operator, RecordFilter.NONE).isEmpty());
    }

    @Test
    void multiLineReceiptAndApprovalSettleOnceAndKeepVoucherSeparate() throws Exception {
        var purchase = service.create("purchases", Map.of("projectId", "P001", "category", "工人食堂",
                "supplierId", "S001", "purchaseDate", "2026-11-20", "items", List.of(
                        Map.of("materialName", "大米", "unit", "公斤", "quantity", 10, "price", 2.25),
                        Map.of("materialName", "鸡蛋", "unit", "盒", "quantity", 5, "price", 10))), user);
        String orderId = str(purchase.get("id"));
        assertThrows(IllegalStateException.class, () -> service.receive(orderId, Map.of(), admin));
        String orderApproval = str(service.submit("purchases", orderId, user).get("workflowInstanceId"));
        service.approve(orderApproval, "pass", "同意", admin);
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
        assertThrows(SecurityException.class, () -> service.approve(approval, "pass", "", user));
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
        String before = str(service.create(module, Map.of("projectId", "P001", "employeeId", "E001"), user).get("id"));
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
        var reviewer = service.create("users", Map.of("username", "reviewer", "password", "temporary-fixture-password",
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
        String after = str(service.create(module, Map.of("projectId", "P001", "employeeId", "E001"), user).get("id"));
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
        for (String id : List.of("E002","E003","E005")) service.table("employees").add(new java.util.LinkedHashMap<>(
                Map.of("id", id, "name", "员工" + id, "projectId", "E005".equals(id) ? "P002" : "P001")));
        var lines = List.of(Map.of("employeeId", "E001", "actualSalary", 10.05),
                Map.of("employeeId", "E002", "actualSalary", 20.15));
        var payroll = service.create("salaryPayments", Map.of("projectId", "P001", "accountId","A001", "month", "2026-11",
                "amount", 30.20, "items", lines), user);
        assertEquals(2, ((List<?>) payroll.get("items")).size());
        String id = str(payroll.get("id"));
        assertThrows(IllegalArgumentException.class, () -> service.update("salaryPayments", id, Map.of("paymentCap", 30.19), user));
        assertThrows(IllegalArgumentException.class, () -> service.update("salaryPayments", id, Map.of("amount", 30.21), user));
        assertThrows(IllegalArgumentException.class, () -> service.update("salaryPayments", id, Map.of("amount", 20.1,
                "items", List.of(lines.get(0), lines.get(0))), user));
        assertThrows(IllegalArgumentException.class, () -> service.update("salaryPayments", id,
                Map.of("items", List.of(Map.of("employeeId", "E005", "actualSalary", 30.2))), user));
        var salary = service.create("salaryPayments", Map.of("projectId", "P001", "accountId","A001", "month", "2026-11",
                "amount", 200, "employeeId", "E003"), user);
        assertFalse(str(salary.get("employeeName")).isBlank());
        String bill = str(salary.get("billNo"));
        service.delete("salaryPayments", id, admin);
        var utility = service.create("utilityPayments", Map.of("projectId", "P001", "accountId","A001", "month","2026-11","amount", 50), user);
        assertNotEquals(bill, utility.get("billNo"));
        assertNotEquals(bill, service.nextBill("salaryPayments"));
    }

    @Test
    void closedModulesAreExcludedEvenForAdministratorsAndUnassignedUsersStartEmpty() throws Exception {
        var bootstrap = service.bootstrap(admin);
        var enabled = (Set<?>) bootstrap.get("allowedModules");
        var grants = (Set<?>) bootstrap.get("grantableModules");
        for (String key : List.of("ciSavings","ciContracts","ciStrategies","plans","tenders","profitDistributions")) {
            assertFalse(enabled.contains(key));
            assertFalse(grants.contains(key));
            assertThrows(java.util.NoSuchElementException.class, () -> service.list(key, admin, RecordFilter.NONE));
        }
        for (Object key : grants) {
            if (!key.equals("propertyDashboard")) assertNotNull(service.list(str(key), admin, RecordFilter.NONE));
        }
        var account = service.create("users", Map.of("username","newuser","name","新员工","organizationId","C001",
                "status","启用","password","temporary-fixture-password"), admin);
        var info = service.bootstrap(account);
        assertEquals(Set.of("todo"), info.get("allowedModules"));
        for (String key : List.of("projects","accounts","purchases","inventory","employees","rooms")) {
            assertTrue(((List<?>) info.get(key)).isEmpty());
        }
        var identity = service.authenticate("newuser","temporary-fixture-password");
        assertEquals(account.get("id"), service.sessionUser(identity).get("id"));
        service.changePassword(account,"temporary-fixture-password","new-temporary-fixture-password");
        assertThrows(SecurityException.class, () -> service.sessionUser(identity));
        var updated = service.authenticate("newuser","new-temporary-fixture-password");
        service.update("users", str(account.get("id")), Map.of("password","another-fixture-password"),admin);
        assertThrows(SecurityException.class, () -> service.sessionUser(updated));
    }

    @Test
    void propertyFeesPreventDuplicateBillingOvercollectionAndEditingPaidBills() throws Exception {
        var values = Map.<String,Object>of("projectId","P001","roomId","R101","month","2028-10","category","物业费",
                "amount","150.15","receivedAmount",150,"status","已缴清");
        var bill = service.create("propertyFees", values, user);
        assertEquals("未缴", bill.get("status"));
        assertThrows(IllegalArgumentException.class, () -> service.create("propertyFees", values, user));
        String id = str(bill.get("id"));
        var first = Map.<String,Object>of("amount","100.05","reference","TX1");
        assertEquals(50.1, number(service.collect(id, first, user).get("arrears")));
        assertThrows(IllegalArgumentException.class, () -> service.collect(id, Map.of("amount",1,"reference","TX1"),user));
        assertThrows(IllegalArgumentException.class, () -> service.collect(id, Map.of("amount","50.11","reference","TX2"),user));
        assertThrows(IllegalStateException.class, () -> service.update("propertyFees", id, Map.of("amount",200),admin));
        assertThrows(IllegalStateException.class, () -> service.delete("propertyFees", id,admin));
        var paid = service.collect(id, Map.of("amount","50.10","reference","TX2"), user);
        assertEquals("已缴清", paid.get("status"));
        assertEquals(2, ((List<?>) paid.get("receipts")).size());
        var report = service.dashboard(user, new DashboardFilter("2028", "P001", "", "", "property"));
        assertEquals(150.15, number(report.get("collected")));
        assertEquals(0, number(report.get("arrears")));
        assertThrows(IllegalArgumentException.class, () -> service.create("propertyFees",
                Map.of("projectId","P002","roomId","R101","month","2028-10","category","物业费","amount",300),admin));
    }

    @Test
    void propertyWorkOrdersAndInspectionsRequireResolution() throws Exception {
        String id = str(service.create("workOrders", Map.of("title","漏水","location","一楼","category","报修","status","待派单"),user).get("id"));
        assertThrows(IllegalArgumentException.class, () -> service.update("workOrders",id,Map.of("status","已关闭"),user));
        service.update("workOrders",id,Map.of("status","处理中","assignee","维修员"),user);
        assertThrows(IllegalArgumentException.class, () -> service.update("workOrders",id,Map.of("status","已完成"),user));
        service.update("workOrders",id,Map.of("status","已完成","resolution","更换角阀"),user);
        service.update("workOrders",id,Map.of("status","已关闭","feedback","已确认"),user);
        assertThrows(IllegalStateException.class, () -> service.delete("workOrders",id,admin));
        var inspection = service.create("inspections", Map.of("location","配电室","date","2026-12-01","inspector","值班员",
                "status","待整改","issue","清理通道"),user);
        String checkId = str(inspection.get("id"));
        assertThrows(IllegalArgumentException.class, () -> service.update("inspections",checkId,Map.of("status","已整改"),user));
        service.update("inspections",checkId,Map.of("status","已整改","resolution","已清理"), user);
    }

    @Test
    void salesAndInventoryStayInSyncAndCashiersCannotCrossProjects() throws Exception {
        var purchase = service.create("purchases",Map.of("category","小卖部","supplierId","S001","purchaseDate","2027-04-10",
                "items", List.of(Map.of("materialName","汽水","unit","罐","quantity",7,"price",1.5),
                        Map.of("materialName","汽水","unit","罐","quantity",5,"price",1.5))), user);
        String order = str(purchase.get("id"));
        String first = str(service.submit("purchases",order,user).get("workflowInstanceId"));
        service.approve(first,"reject","核对价格",admin);
        String second = str(service.submit("purchases",order,user).get("workflowInstanceId"));
        assertNotEquals(first, second);
        service.approve(second,"pass","已核对",admin);
        service.receive(order,Map.of(),user);
        var items = service.list("inventory",user,new RecordFilter("","","","汽水",Map.of()));
        assertEquals(1,items.size());
        String stock = str(items.get(0).get("id"));
        assertEquals(12, number(items.get(0).get("quantity")));
        var sale = Map.<String,Object>of("reference","S-1","date","2027-04-11","businessType","小卖部","stockId",stock,
                "quantity",3,"price","2.50","transactions",1,"income",100);
        var result = service.create("cashierRecords", sale, user);
        assertEquals(7.5, number(result.get("income")));
        assertThrows(IllegalArgumentException.class, () -> service.create("cashierRecords",sale,user));
        assertThrows(IllegalStateException.class, () -> service.delete("cashierRecords",str(result.get("id")),admin));
        assertThrows(IllegalArgumentException.class, () -> service.create("stockMovements", Map.of("movement","领用",
                "stockId",stock,"quantity",10,"remark","会议","date","2027-04-11"),user));
        assertThrows(IllegalArgumentException.class, () -> service.create("stockMovements", Map.of("movement","领用",
                "stockId","I001","quantity",1,"remark","外项目","date","2027-04-11"),user));
        assertEquals(9, number(service.find("inventory",stock).get("quantity")));
        assertThrows(IllegalStateException.class, () -> service.create("stocktakes", Map.of("stockId",stock,
                "expectedQuantity",12,"actualQuantity",11,"date","2027-04-11"),user));
        service.create("stocktakes",Map.of("stockId",stock,"expectedQuantity",9,"actualQuantity",8,"date","2027-04-11"),user);
        assertEquals(8, number(service.find("inventory",stock).get("quantity")));
        service.create("cashierRecords",Map.of("businessType","工人食堂","reference","D-1","income","200.00",
                "transactions",20,"date","2027-04-11"),user);
        var report = service.list("salesSummary",user,new RecordFilter("","","2027-04","",Map.of()));
        assertEquals(2,report.size());
        assertEquals(207.5,report.stream().mapToDouble(r -> number(r.get("income"))).sum());
        assertTrue(service.list("inventory",user,new RecordFilter("P003","","","",Map.of())).isEmpty());
    }

    @Test
    void constructionSiteBedsAndWarehouseMovementsAreScopedToTheSite() throws Exception {
        var bed = Map.<String,Object>of("projectId","P003","name","示例职工","roomNo","1-01","bedNo","02","status","入住");
        var resident = service.create("workers",bed,admin);
        assertThrows(IllegalArgumentException.class, () -> service.create("workers",bed,admin));
        service.update("workers", str(resident.get("id")), Map.of("status","退宿"),admin);
        assertNotNull(service.create("workers",bed,admin));
        for (String movement : List.of("领用","退库","报损")) {
            service.create("stockMovements",Map.of("date","2027-01-01","movement",movement,"projectId","P003",
                    "stockId","I002","quantity",2.5,"remark","库存单据"),admin);
        }
        assertEquals(82.5, number(service.find("inventory","I002").get("quantity")));
        var filtered = service.dashboard(user,new DashboardFilter("2027","P003","","工地","property"));
        assertEquals(List.of(),filtered.get("projects"));
    }

    @Test
    void storeLimitsAreOptionalAndDoNotConsumeBuildingMaintenanceFunds() throws Exception {
        var project = service.create("projects", Map.of("parentId","C001","name","限额测试","propertyType","工地","capPolicy","营收比例"),admin);
        String id = str(project.get("id"));
        var account = service.create("accounts",Map.of("projectId",id,"accountName","测试账户","balance",200),admin);
        service.table("revenueNew").add(new java.util.LinkedHashMap<>(Map.of("id","statement","projectId",id,"month","2027-02",
                "marketIncome",100,"canteenIncome",40,"status","已审批")));
        for (String category : List.of("物业仓库","工人食堂","小卖部")) {
            String order = "receipt-" + category;
            service.table("purchases").add(new java.util.LinkedHashMap<>(Map.of("id",order,"projectId",id,"category",category,
                    "status","已审批","receiptNo","SH-" + category,"receiptStatus","已收货","actualAmount",200,"supplierId","S001","items",List.of(Map.of("category","其他","actualAmount",200)))));
            Map<String,Object> form = new java.util.LinkedHashMap<>(Map.of("projectId",id,"month","2027-02","accountId",account.get("id"),
                    "purchaseId",order,"amount",120));
            if (!"物业仓库".equals(category)) {
                assertThrows(IllegalArgumentException.class,() -> service.create("materialPayments",form,admin));
                form.put("amount", "小卖部".equals(category) ? 80 : 30);
            }
            assertNotNull(service.create("materialPayments",form,admin));
        }
    }

    @Test
    void headquartersBranchAndProjectDelegateOnlyDownTheirOwnChain() throws Exception {
        var hq = managedUser(admin, "head", "C001","R-HQ");
        var branch = managedUser(hq, "branch", "B001","R-BRANCH");
        var lead = managedUser(branch, "onsite", "P001","R-PROJECT");
        var staff = managedUser(lead, "frontdesk", "P001","R-SERVICE");
        var peer = managedUser(branch, "peer", "P001","R-PROJECT");
        assertEquals("机关管理岗", ((Map<?, ?>) service.bootstrap(hq).get("user")).get("accountLevel"));
        assertEquals("分公司管理岗", ((Map<?, ?>) service.bootstrap(branch).get("user")).get("accountLevel"));
        assertEquals("项目管理岗", ((Map<?, ?>) service.bootstrap(lead).get("user")).get("accountLevel"));
        assertEquals("业务岗", ((Map<?, ?>) service.bootstrap(staff).get("user")).get("accountLevel"));
        assertEquals(Set.of("todo","rooms","workOrders","inspections","satisfactionSurveys","library"),
                service.bootstrap(staff).get("allowedModules"));
        assertTrue(((Set<?>)service.bootstrap(branch).get("allowedModules")).containsAll(Set.of("users","positions")));
        assertThrows(SecurityException.class, () -> service.list("users",staff,RecordFilter.NONE));
        assertThrows(SecurityException.class, () -> service.list("permissionSettings",hq,RecordFilter.NONE));
        assertThrows(SecurityException.class, () -> service.list("roles",lead,RecordFilter.NONE));
        assertThrows(SecurityException.class, () -> service.create("users",accountValues("wrong-org","P002"),branch));
        assertThrows(SecurityException.class, () -> service.create("users",accountValues("wrong-site","P003"),lead));
        for (var target : List.of(admin,hq,branch,lead,peer)) {
            assertThrows(SecurityException.class, () -> service.update("users",str(target.get("id")),Map.of("status","停用"),lead));
        }
        assertThrows(SecurityException.class, () -> service.update("users",str(staff.get("id")),Map.of("organizationId","P003"),branch));
        assertThrows(SecurityException.class, () -> service.create("positions",post(staff,"P001","R-PROJECT"),lead));
        assertThrows(SecurityException.class, () -> service.create("positions",post(staff,"P001","R-FINANCE"),lead));
        var subordinate = service.list("users",lead,RecordFilter.NONE);
        assertTrue(subordinate.stream().anyMatch(row -> staff.get("id").equals(row.get("id"))));
        assertTrue(subordinate.stream().noneMatch(row -> peer.get("id").equals(row.get("id"))));
        var active = service.authenticate("frontdesk","temporary-fixture-password");
        service.update("users",str(staff.get("id")),Map.of("status","停用"),lead);
        assertThrows(SecurityException.class, () -> service.sessionUser(active));
        service.update("users",str(staff.get("id")),Map.of("status","启用"),lead);
        service.create("positions",post(staff,"P001","R-FINANCE"),admin);
        assertTrue(service.list("users",lead,RecordFilter.NONE).stream().noneMatch(row -> staff.get("id").equals(row.get("id"))));
        assertThrows(SecurityException.class, () -> service.update("users",str(staff.get("id")),Map.of("password","replacement-fixture-password"),lead));
        var managerPost = service.list("positions",branch,RecordFilter.NONE).stream()
                .filter(row -> lead.get("id").equals(row.get("userId"))).findFirst().orElseThrow();
        service.update("positions",str(managerPost.get("id")),Map.of("status","停用"),branch);
        assertThrows(SecurityException.class, () -> service.list("users",lead,RecordFilter.NONE));
        assertEquals(Set.of("todo"),service.bootstrap(lead).get("allowedModules"));
    }

    @Test
    void administratorsCannotCreateCircularOrUpwardManagementGrants() {
        assertThrows(IllegalArgumentException.class, () -> service.update("roles","R-PROJECT",Map.of("delegatedRoleIds",List.of("R-BRANCH")),admin));
        assertThrows(IllegalArgumentException.class, () -> service.update("roles","R-PROJECT",Map.of("delegatedRoleIds",List.of("R-PROJECT")),admin));
        assertThrows(IllegalArgumentException.class, () -> service.update("roles","R-SERVICE",Map.of("delegatedRoleIds",List.of("R-CASH")),admin));
    }

    private static Map<String,Object> accountValues(String name, String scope) {
        return Map.of("username",name,"name",name,"organizationId",scope,"status","启用","password","temporary-fixture-password");
    }

    private static Map<String,Object> post(Map<String,Object> account, String scope, String role) {
        return Map.of("userId",account.get("id"),"roleId",role,"organizationId",scope,"status","启用");
    }

    private static Map<String,Object> managedUser(Map<String,Object> manager, String name, String scope, String role) throws Exception {
        var account = service.create("users",accountValues(name,scope),manager);
        service.create("positions",post(account,scope,role),manager);
        return service.user(name);
    }

    @Test
    void ruoyiPermissionButtonsRemainScopedWhenAnEmployeeHoldsTwoJobs() throws Exception {
        var agent = service.create("users", accountValues("twoJobs","C001"),admin);
        var limited = service.create("roles", Map.of("roleCode","CLERK_READ","name","只读",
                "organizationType","项目","status","启用"),admin);
        String id = str(limited.get("id"));
        service.update("permissionSettings", id, Map.of("modules",List.of("purchases"),
                "deniedActions",List.of("wuye:purchases:receive","wuye:purchases:export")),admin);
        service.create("positions",post(agent,"P001",id),admin);
        service.create("positions",post(agent,"P003","R-SITE"),admin);
        service.requireAction(agent,"purchases","receive",null,"P003");
        assertThrows(SecurityException.class,()->service.requireAction(agent,"purchases","receive",null,"P001"));
        assertThrows(SecurityException.class,()->service.requireExport(agent,"purchases",""));
        service.requireExport(agent,"purchases","P003");
        var scopes = (Map<?,?>)service.bootstrap(agent).get("actionProjects");
        assertEquals(Set.of("P003"),scopes.get("purchases:receive"));
        try(var connection=database.dataSource().getConnection();
            var query=connection.prepareStatement("""
                SELECT m.perms FROM sys_role_menu rm JOIN sys_role r ON r.role_id=rm.role_id JOIN sys_menu m ON m.menu_id=rm.menu_id
                WHERE r.business_id=?
                """)) {
            query.setString(1,id);
            var codes = new java.util.HashSet<String>();
            try(var rows=query.executeQuery()){while(rows.next()) codes.add(rows.getString(1));}
            assertTrue(codes.containsAll(List.of("wuye:purchases:list","wuye:purchases:submit")));
            assertFalse(codes.contains("wuye:purchases:receive"));
            assertFalse(codes.contains("wuye:purchases:export"));
        }
    }

    @Test
    void failedCommitRollsBackDirectoryBusinessAndOutboxTogether() throws Exception {
        var original = database.load();
        int users = original.get("users").size();
        int orders = original.get("workOrders").size();
        original.get("users").add(new java.util.LinkedHashMap<>(Map.of("id","rollback","username","rollback","name","test")));
        original.get("workOrders").add(new java.util.LinkedHashMap<>(Map.of("id","missing-source","title","test")));
        assertThrows(java.io.IOException.class,()->database.persist(original, connection -> {
            try(var statement=connection.createStatement()) {
                statement.executeUpdate("INSERT INTO wuye_event_outbox(event_id,module,record_id,project_id,bill_no,action_name) VALUES ('rollback','purchases','x','x','x','x')");
                throw new java.sql.SQLException("Injected transaction failure");
            }
        }));
        var reloaded=database.load();
        assertEquals(users,reloaded.get("users").size());
        assertEquals(orders,reloaded.get("workOrders").size());
        try(var connection=database.dataSource().getConnection(); var statement=connection.createStatement();
            var result=statement.executeQuery("SELECT COUNT(*) FROM wuye_event_outbox WHERE event_id='rollback'")){
            result.next();
            assertEquals(0,result.getInt(1));
        }
    }

    private void assertAttachment(String module, String id, String kind, String encoded) throws Exception {
        var result = service.file(module, id, kind, user);
        assertArrayEquals(Base64.getDecoder().decode(encoded), Files.readAllBytes(service.uploadedFile(str(result.get("filePath")))));
    }
}
