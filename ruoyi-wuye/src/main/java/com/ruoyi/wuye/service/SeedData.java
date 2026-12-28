package com.ruoyi.wuye.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static com.ruoyi.wuye.util.RecordValues.now;

/** Fictional records for an isolated demonstration database. */
final class SeedData {
    private SeedData() {}

    static void seed(Map<String, List<Map<String, Object>>> tables) {
        String month = java.time.YearMonth.now().toString();
        add(tables, "organizations", row("id", "C001", "name", "XXX物业服务有限公司", "type", "公司", "status", "启用"));
        add(tables, "organizations", row("id", "B001", "name", "城东分公司", "type", "分公司", "parentId", "C001", "status", "启用"));
        add(tables, "organizations", row("id", "P001", "name", "湖畔花园", "type", "项目", "parentId", "B001", "propertyType", "住宅",
                "longitude", 120.58, "latitude", 30.05, "radius", 500, "status", "启用"));
        add(tables, "organizations", row("id", "P002", "name", "云杉大厦", "type", "项目", "parentId", "C001", "propertyType", "写字楼", "status", "启用"));
        add(tables, "organizations", row("id", "P003", "name", "滨江建设营地", "type", "项目", "parentId", "B001", "propertyType", "工地", "status", "启用"));
        add(tables, "accounts", row("id", "A003", "projectId", "P003", "accountName", "营地运营账户", "balance", 20000, "status", "正常"));
        add(tables, "materialSuppliers", row("id", "S003", "projectId", "P003", "name", "营地食材与百货供应商", "contact", "示例联系人",
                "phone", "000-00000000", "category", "食材百货", "status", "合作中"));
        add(tables, "inventory", row("id", "I001", "projectId", "P003", "category", "小卖部", "materialName", "矿泉水",
                "spec", "500ml", "unit", "瓶", "quantity", 48, "price", 1.2, "updatedAt", now()));
        add(tables, "inventory", row("id", "I002", "projectId", "P003", "category", "工人食堂", "materialName", "大米",
                "spec", "散装", "unit", "公斤", "quantity", 85, "price", 4.8, "updatedAt", now()));
        add(tables, "materialSuppliers", row("id", "S001", "name", "示例机电服务商", "category", "工程维修", "status", "合作中"));
        add(tables, "employees", row("id", "E001", "name", "示例员工", "projectId", "P001", "category", "工程维修", "employmentStatus", "在职"));
        add(tables, "accounts", row("id", "A001", "projectId", "P001", "accountName", "项目运营账户", "balance", 12000, "status", "正常"));
        add(tables, "rooms", row("id", "R101", "projectId", "P001", "name", "1栋1单元101", "area", 90, "status", "自住", "contact", "示例住户"));
        add(tables, "propertyFees", row("projectId", "P001", "roomId", "R101", "roomName", "1栋1单元101", "month", month, "category", "物业费",
                "amount", 270, "receivedAmount", 0, "arrears", 270, "status", "未缴"));
        add(tables, "workOrders", row("projectId", "P001", "title", "公共照明检修", "category", "报修", "location", "1栋门厅", "status", "待派单"));
        add(tables, "inspections", row("projectId", "P002", "date", java.time.LocalDate.now().toString(), "location", "地库出入口",
                "inspector", "示例巡检员", "issue", "标识褪色", "status", "待整改"));
    }

    static void seedRoles(Map<String, List<Map<String, Object>>> tables) {
        add(tables, "roles", row("id", "R001", "roleCode", "ADMIN", "name", "管理员", "description", "全部项目数据、审批、删除及系统管理权限", "status", "启用"));
        add(tables, "roles", row("id", "R002", "roleCode", "USER", "name", "普通用户", "description", "权限由业务角色及任职岗位决定", "status", "启用"));
    }

    static void seedCompanyRoles(Map<String, List<Map<String, Object>>> tables) {
        var staff = List.of("R-SERVICE","R-SITE","R-STOCK","R-CASH");
        role(tables, "SERVICE", "物业客服", "项目", List.of("rooms","workOrders","inspections","satisfactionSurveys","library"), List.of());
        role(tables, "SITE", "工地后勤", "项目", List.of("workers","materialSuppliers","purchases","inventory","stockMovements","library"), List.of());
        role(tables, "STOCK", "仓库管理", "项目", List.of("purchases","inventory","stockMovements","stocktakes"), List.of());
        role(tables, "CASH", "餐饮零售收银", "项目", List.of("cashierRecords","salesSummary"), List.of());
        role(tables, "FINANCE", "财务经办", "项目", List.of("propertyFees","accounts","materialPayments","utilityPayments",
                "wastePayments","miscPayments","revenueNew","salesSummary"), List.of());
        role(tables, "PROJECT", "项目负责人", "项目", List.of("propertyDashboard","projects","workOrders","inspections",
                "satisfactionSurveys","inventory","salesSummary","library"), staff);
        var branch = new ArrayList<>(staff);
        branch.add("R-PROJECT");
        role(tables, "BRANCH", "分公司主管", "分公司", List.of("propertyDashboard","projects","library"), List.copyOf(branch));
        branch.add("R-BRANCH");
        role(tables, "HQ", "机关管理岗", "公司", List.of("propertyDashboard","projects","library"), List.copyOf(branch));
    }

    private static void role(Map<String, List<Map<String, Object>>> tables, String code, String name,
                             String type, List<String> modules, List<String> delegated) {
        add(tables, "roles", row("id", "R-" + code, "roleCode", "PROPERTY_" + code, "name", name,
                "organizationType", type, "status", "启用", "modules", modules, "delegatedRoleIds", delegated));
    }

    static void add(Map<String, List<Map<String, Object>>> tables, String module, Map<String, Object> row) {
        row.putIfAbsent("id", UUID.randomUUID().toString());
        row.putIfAbsent("createdAt", now());
        row.putIfAbsent("status", "草稿");
        tables.computeIfAbsent(module, key -> new ArrayList<>()).add(row);
    }

    private static Map<String, Object> row(Object... values) {
        Map<String, Object> row = new LinkedHashMap<>();
        for (int i = 0; i < values.length; i += 2) row.put(String.valueOf(values[i]), values[i + 1]);
        return row;
    }
}
