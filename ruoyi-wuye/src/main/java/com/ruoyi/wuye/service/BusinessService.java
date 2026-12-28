package com.ruoyi.wuye.service;

import com.ruoyi.wuye.config.AppConfig;
import com.ruoyi.wuye.dao.BusinessRecordDao;
import com.ruoyi.wuye.dao.WorkflowDao;
import com.ruoyi.wuye.dao.WorkflowDao.ApprovalTask;
import com.ruoyi.wuye.dao.WorkflowDao.Node;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static com.ruoyi.wuye.util.RecordValues.now;
import static com.ruoyi.wuye.util.RecordValues.number;
import static com.ruoyi.wuye.util.RecordValues.str;

/** Business operations and transaction boundaries for property records. */
public final class BusinessService {
    static final Set<String> SYSTEM_MODULES = Set.of("users", "roles", "positions", "permissionSettings",
            "workflowNodes", "logs", "organizations", "workflowApprovals");
    static final Set<String> READONLY_MODULES = Set.of("logs", "workflowApprovals", "inventory", "revenueOld", "salesSummary");
    static final Set<String> WORKFLOW_MODULES = Set.of("purchases", "revenueNew", "materialPayments", "salaryPayments",
            "utilityPayments", "wastePayments", "miscPayments", "attendanceCorrections", "leaves");
    static final Set<String> PAYMENT_MODULES = Set.of("materialPayments", "salaryPayments", "utilityPayments",
            "wastePayments", "miscPayments");
    private static final Set<String> BUSINESS_MODULES = Set.of("projects", "rooms", "workOrders", "inspections",
            "propertyFees", "satisfactionSurveys", "materialSuppliers", "employees", "attendance", "attendanceCorrections", "leaves",
            "accounts", "purchases", "stocktakes", "inventory", "stockMovements", "cashierRecords",
            "salesSummary", "revenueNew", "revenueOld", "workers", "materialPayments", "salaryPayments", "utilityPayments",
            "wastePayments", "miscPayments", "propertyContracts", "library");
    private static final Set<String> DASHBOARDS = Set.of("propertyDashboard");
    private static final Set<String> GRANTABLE_MODULES = grantableModules();
    private static final Set<String> METADATA_FIELDS = Set.of("_module", "id", "createdAt", "updatedAt", "managedAccess",
            "createdBy", "createdName", "billNo", "passwordHash", "filePath", "fileSize", "photoPath", "photoSize",
            "voucherName", "voucherContent", "voucherPath", "voucherSize", "voucherUploadedAt", "voucherUploadedBy",
            "sessionVersion", "receipts", "receiptPhotoPath", "receiptPhotoSize", "deliveryPath", "deliverySize", "noticePath", "noticeSize", "estimatePath", "estimateSize");
    private static final List<String> ATTACHMENTS = List.of("file", "photo", "notice", "estimate", "delivery", "receiptPhoto");
    private static final Set<String> WORKFLOW_FIELDS = Set.of("status", "approvalStatus", "currentNode",
            "workflowInstanceId", "submittedAt", "approvedAt", "approver", "approverName", "currentApprover",
            "approvalComment", "paidAt", "orderNo", "receiptNo");
    private static final Set<String> PURCHASE_RECEIPT_FIELDS = Set.of("receiptStatus", "receivedAt", "receiverName",
            "receiptRemark", "deliveryContent", "deliveryName", "receiptPhotoName", "receiptPhotoContent", "actualQuantity", "actualPrice", "actualAmount", "paidAmount");
    private final Path uploadDir;
    private final BusinessRecordDao database;
    private final WorkflowService workflow;
    private final WorkflowCatalog catalog;
    private final AccessAdministration access = new AccessAdministration(this);
    private Map<String, List<Map<String, Object>>> tables;

    public BusinessService(Path directory, AppConfig config, BusinessRecordDao database) throws IOException {
        uploadDir = directory.toAbsolutePath().normalize().resolve("uploads");
        Files.createDirectories(uploadDir);
        this.database = database;
        WorkflowDao workflowDao = new WorkflowDao(database);
        workflow = new WorkflowService(workflowDao, access);
        catalog = new WorkflowCatalog(this, workflow, workflowDao);
        tables = DataInitializer.load(database, config, directory);
        workflow.initialize(this);
    }

    List<Map<String, Object>> table(String module) {
        checkModule(module);
        if (tables == null) {
            try {
                tables = database.load();
            } catch (IOException e) {
                throw new UncheckedIOException("业务数据暂不可用", e);
            }
        }
        return tables.computeIfAbsent(module, key -> new ArrayList<>());
    }

    Map<String, Object> mutable(String module, String id) {
        return table(module).stream().filter(row -> id.equals(str(row.get("id")))).findFirst()
                .orElseThrow(() -> new NoSuchElementException("记录不存在或已被删除"));
    }

    Map<String, Object> find(String module, String id) {
        return sanitize(mutable(module, id), module);
    }

    public synchronized Map<String, Object> login(String username, String password) throws IOException {
        if (username.isBlank() || username.length() > 128 || password.length() > 128 || "123456".equals(password)) throw new SecurityException("用户名或密码错误，或账户已停用");
        Map<String, Object> account = table("users").stream().filter(row -> isEnabledUser(row)
                        && (username.equals(str(row.get("username"))) || username.equals(str(row.get("phone"))))
                        && PasswordHasher.matches(password, str(row.get("passwordHash"))))
                .findFirst().orElseThrow(() -> new SecurityException("用户名或密码错误，或账户已停用"));
        if (PasswordHasher.isLegacy(str(account.get("passwordHash")))) {
            account.put("passwordHash", PasswordHasher.hash(password));
            account.put("updatedAt", now());
            persist();
        }
        return sanitize(account, "users");
    }

    public record Identity(String id, String version) {}

    public synchronized Identity authenticate(String username, String password) throws IOException {
        var user = login(username, password);
        String id = str(user.get("id"));
        return new Identity(id, str(mutable("users", id).get("sessionVersion")));
    }

    public synchronized Map<String, Object> sessionUser(Identity identity) {
        return table("users").stream().filter(row -> identity.id().equals(row.get("id"))
                && identity.version().equals(str(row.get("sessionVersion"))) && isEnabledUser(row))
                .findFirst().map(row -> sanitize(row, "users"))
                .orElseThrow(() -> new SecurityException("账户已变更，请重新登录"));
    }

    public synchronized Map<String, Object> user(String username) {
        return table("users").stream().filter(row -> isEnabledUser(row) && username.equals(str(row.get("username"))))
                .findFirst().map(row -> sanitize(row, "users"))
                .orElseThrow(() -> new SecurityException("账户不存在或已停用，请重新登录"));
    }

    public synchronized void changePassword(Map<String, Object> user, String oldPassword, String newPassword) throws IOException {
        Map<String, Object> row = mutable("users", str(user.get("id")));
        if (!PasswordHasher.matches(oldPassword, str(row.get("passwordHash")))) throw new IllegalArgumentException("当前密码不正确");
        PasswordHasher.validate(newPassword);
        if (newPassword.equals(oldPassword)) throw new IllegalArgumentException("新密码不能与当前密码相同");
        row.put("passwordHash", PasswordHasher.hash(newPassword));
        row.put("sessionVersion", UUID.randomUUID().toString());
        row.put("updatedAt", now());
        log("users", row, user, "修改密码", "用户自助修改登录密码");
        persist();
    }

    private boolean isEnabledUser(Map<String, Object> user) {
        return !"停用".equals(str(user.get("status")))
                && (isAdmin(user) || ("USER".equals(str(user.get("role")))
                && access.organizations().isActive(access.organizations().accountOrganization(user))));
    }

    /** Security snapshot rebuilt on every request. Business operations still enforce their own project checks. */
    public synchronized Set<String> permissions(Map<String, Object> user) {
        return Set.copyOf(allowedModules(user));
    }

    /** Used only by the internal transactional index worker. Missing rows produce delete events. */
    public synchronized SearchDocument indexDocument(String module, String id) {
        if (!SearchDocument.modules().contains(module)) throw new IllegalArgumentException("未知索引模块");
        return table(module).stream().filter(row -> id.equals(row.get("id")))
                .map(row -> SearchDocument.of(module, row)).findFirst().orElse(null);
    }

    /** Re-authorize each result using the same project and document rules as the ledger. */
    public synchronized List<SearchDocument> searchRows(String module, Map<String,Object> user, Set<String> candidates) {
        checkAccess(module, user, false);
        if (!SearchDocument.modules().contains(module)) throw new IllegalArgumentException("请选择可以搜索的模块");
        var hierarchy = access.organizations();
        var projects = projectScope(module,user,hierarchy);
        return table(module).stream().filter(row -> candidates == null || candidates.contains(str(row.get("id"))))
                .filter(row -> isAdmin(user) || inScope(module,row,hierarchy.accountOrganization(user),projects,hierarchy))
                .filter(row -> !"library".equals(module) || access.mayReadDocument(row,user,hierarchy))
                .map(row -> SearchDocument.of(module,row)).toList();
    }

    public synchronized Set<String> visibleProjects(String module, Map<String,Object> user) {
        checkAccess(module, user, false);
        return isAdmin(user) ? null : projectScope(module,user,access.organizations());
    }

    public synchronized String approvalPermission(String approvalId) {
        var flow = mutable("workflowApprovals", approvalId);
        return "wuye:" + str(flow.get("module")) + ":approve";
    }

    public synchronized Map<String, String> roleKeys(Map<String, Object> user) {
        if (isAdmin(user)) return Map.of("admin", "系统管理员");
        var result = new LinkedHashMap<String, String>();
        for (String id : access.roleIds(user, null, access.organizations())) {
            access.role(id).ifPresent(role -> result.put(str(role.get("roleCode")), str(role.get("name"))));
        }
        return result;
    }

    public synchronized Map<String, Object> bootstrap(Map<String, Object> user) throws IOException {
        Map<String, Object> result = new LinkedHashMap<>();
        OrganizationAccess hierarchy = access.organizations();
        Set<String> modules = allowedModules(user);
        Map<String, Object> identity = new LinkedHashMap<>(user);
        identity.put("organizationId", hierarchy.accountOrganization(user));
        var team = new AccountScope(this, access, user);
        String home = hierarchy.accountOrganization(user);
        identity.put("organizationName", str(hierarchy.get(home).get("name")));
        var jobIds = access.roleIds(user, null, hierarchy);
        identity.put("jobTitles", table("roles").stream().filter(role -> jobIds.contains(role.get("id")))
                .map(role -> str(role.get("name"))).sorted().toList());
        identity.put("accountLevel", isAdmin(user) ? "系统管理员" : team.title());
        result.put("user", identity);
        if (team.active()) result.put("assignableRoles", team.assignable());
        result.put("allowedModules", modules);
        Map<String, Set<String>> scopes = new LinkedHashMap<>();
        if (!isAdmin(user)) {
            for (String module : modules) scopes.put(module, projectScope(module, user, hierarchy));
            result.put("moduleProjects", scopes);
            Map<String,Set<String>> actionProjects = new LinkedHashMap<>();
            for (String module : modules) {
                if (!BUSINESS_MODULES.contains(module)) continue;
                for (String action : List.of("add","edit","submit","receive","collect","approve","voucher","export")) {
                    var enabled = scopes.get(module).stream()
                            .filter(project -> permittedAction(user, module, action, project, hierarchy)).collect(Collectors.toSet());
                    if (!enabled.equals(scopes.get(module))) actionProjects.put(module + ":" + action, enabled);
                }
            }
            result.put("actionProjects", actionProjects);
        }
        List<Map<String, Object>> organizations = listRows("organizations", user, RecordFilter.NONE);
        Set<String> visibleProjects = scopes.values().stream().flatMap(Set::stream).collect(Collectors.toSet());
        List<Map<String, Object>> directory = isAdmin(user) ? organizations
                : organizations.stream()
                .filter(row -> hierarchy.contains(str(row.get("id")), hierarchy.accountOrganization(user))
                        || team.assignable().containsKey(str(row.get("id")))
                        || visibleProjects.stream().anyMatch(project -> hierarchy.contains(str(row.get("id")), project)))
                .map(row -> fields(row, "id", "name", "type", "parentId", "parentName", "branch", "branchId", "companyName", "propertyType")).toList();
        result.put("organizations", directory);
        result.put("projects", directory.stream().filter(row -> OrganizationAccess.PROJECT.equals(row.get("type")))
                .filter(row -> isAdmin(user) || visibleProjects.contains(str(row.get("id")))).toList());
        result.put("inventory", references("inventory", user, modules, Inventory.POSTINGS,
                "id", "projectId", "category", "materialName", "spec", "unit", "quantity"));
        result.put("rooms", references("rooms", user, modules, Set.of("propertyFees"), "id", "name", "projectId"));
        result.put("suppliers", references("materialSuppliers", user, modules, Set.of("purchases", "materialPayments"),
                "id", "name", "contact", "phone", "projectId"));
        result.put("employees", references("employees", user, modules,
                Set.of("salaryPayments", "attendance", "attendanceCorrections", "leaves"),
                "id", "name", "projectId", "category", "employmentStatus").stream()
                .filter(row -> !"离职".equals(str(row.get("employmentStatus")))).toList());
        result.put("accounts", references("accounts", user, modules, PAYMENT_MODULES, "id", "accountName", "projectId"));
        result.put("purchases", references("purchases", user, modules, Set.of("materialPayments"),
                "id", "orderNo", "materialName", "projectId", "receiptStatus", "supplierId", "category",
                "purchaseDate", "receiptNo", "actualAmount", "paidAmount"));
        if (isAdmin(user)) {
            result.put("grantableModules", GRANTABLE_MODULES);
            result.put("roleDirectory", table("roles").stream().map(row -> fields(sanitize(row, "roles"), "id", "name", "status", "roleCode", "organizationType", "modules", "delegatedRoleIds")).toList());
            result.put("userDirectory", listRows("users", user, RecordFilter.NONE).stream()
                    .map(row -> fields(row, "id", "name", "username", "organizationId", "status")).toList());
        } else if (team.active()) {
            Set<String> roles = team.assignable().values().stream().flatMap(Set::stream).collect(Collectors.toSet());
            result.put("roleDirectory", table("roles").stream().filter(role -> roles.contains(str(role.get("id"))))
                    .map(row -> fields(row, "id", "name", "organizationType", "status")).toList());
            result.put("userDirectory", table("users").stream().filter(row -> team.manages(str(row.get("id"))))
                    .map(row -> {
                        var account = fields(row, "id", "name", "username", "status");
                        account.put("organizationId", hierarchy.accountOrganization(row));
                        return account;
                    }).toList());
        }
        if (modules.contains("library") && !isAdmin(user)) {
            result.put("documentRoles", table("roles").stream().filter(AccessAdministration::enabled)
                    .filter(role -> roleModules(str(role.get("id"))).contains("library"))
                    .map(row -> fields(row, "id", "name")).toList());
        }
        result.put("unread", todos(user, "todo").stream().filter(todo -> Boolean.TRUE.equals(todo.get("canApprove"))).count());
        result.put("serverTime", now());
        return result;
    }

    private static Map<String, Object> fields(Map<String, Object> row, String... keys) {
        Map<String, Object> result = new LinkedHashMap<>();
        for (String key : keys) {
            if (row.containsKey(key)) result.put(key, row.get(key));
        }
        return result;
    }

    private List<Map<String, Object>> references(String module, Map<String, Object> user, Set<String> modules,
                                                 Set<String> usingModules, String... keys) {
        Map<String, Map<String, Object>> references = new LinkedHashMap<>();
        if (modules.contains(module)) {
            for (var row : listRows(module, user, RecordFilter.NONE)) references.put(str(row.get("id")), fields(row, keys));
        }
        if (modules.stream().noneMatch(usingModules::contains)) return List.copyOf(references.values());
        var hierarchy = access.organizations();
        Set<String> projects = new java.util.HashSet<>();
        for (String consumer : usingModules) {
            if (modules.contains(consumer)) projects.addAll(projectScope(consumer, user, hierarchy));
        }
        for (var row : table(module)) {
            String projectId = str(row.get("projectId"));
            if (projects.contains(projectId) || projectId.isEmpty() && "materialSuppliers".equals(module)) {
                references.putIfAbsent(str(row.get("id")), fields(row, keys));
            }
        }
        return List.copyOf(references.values());
    }

    public synchronized List<Map<String, Object>> list(String module, Map<String, Object> user, RecordFilter filter) throws IOException {
        checkAccess(module, user, false);
        if ("workflowNodes".equals(module)) return filter.apply(workflow.configurableNodes());
        if ("permissionSettings".equals(module)) return filter.apply(permissionSettings());
        if ("salesSummary".equals(module)) {
            var scope = isAdmin(user) ? null : projectScope(module, user, access.organizations());
            return filter.apply(FinanceRules.summary(table("cashierRecords"), scope));
        }
        return listRows(module, user, filter);
    }

    private List<Map<String, Object>> listRows(String module, Map<String, Object> user, RecordFilter filter) {
        OrganizationAccess hierarchy = access.organizations();
        String home = hierarchy.accountOrganization(user);
        Set<String> projects = projectScope(module, user, hierarchy);
        String storage = "projects".equals(module) ? "organizations" : module;
        var team = !isAdmin(user) && AccountScope.MODULES.contains(module) ? new AccountScope(this, access, user) : null;
        List<Map<String, Object>> rows = table(storage).stream()
                .filter(row -> !"workflowApprovals".equals(module) || WORKFLOW_MODULES.contains(str(row.get("module"))))
                .filter(row -> !"projects".equals(module) || OrganizationAccess.PROJECT.equals(row.get("type")))
                .filter(row -> isAdmin(user) || !"projects".equals(module) || projects.contains(str(row.get("id"))))
                .filter(row -> team != null ? team.visible(module, row) : isAdmin(user) || inScope(storage, row, home, projects, hierarchy))
                .filter(row -> !"library".equals(module) || access.mayReadDocument(row, user, hierarchy))
                .map(row -> describe(storage, row, hierarchy)).toList();
        return filter.apply(rows);
    }

    static boolean fieldMatches(Map<String, Object> row, String key, String expected) {
        return RecordFilter.fieldMatches(row, key, expected);
    }

    /** sort = "field:asc" or "field:desc"; defaults to newest first. Numeric values compare numerically. */
    static Comparator<Map<String, Object>> sortOrder(String sort) {
        return RecordFilter.sortOrder(sort);
    }

    private static boolean inScope(String module, Map<String, Object> row, String home, Set<String> projects, OrganizationAccess hierarchy) {
        if ("organizations".equals(module)) {
            String id = str(row.get("id"));
            return hierarchy.contains(home, id) || hierarchy.contains(id, home);
        }
        String recordProject = str(row.get("projectId"));
        return projects.contains(recordProject) || recordProject.isEmpty() && Set.of("library", "materialSuppliers").contains(module);
    }

    private Map<String, Object> describe(String module, Map<String, Object> row, OrganizationAccess hierarchy) {
        if ("organizations".equals(module)) return hierarchy.describe(sanitize(row, module));
        Map<String, Object> result = sanitize(row, module);
        hierarchy.describeProject(result);
        FinanceRules.describe(module, result);
        if (Set.of("attendance", "attendanceCorrections", "salaryPayments", "leaves").contains(module)
                && !str(row.get("employeeId")).isEmpty()) {
            table("employees").stream().filter(person -> row.get("employeeId").equals(person.get("id"))
                    && str(row.get("projectId")).equals(str(person.get("projectId")))).findFirst().ifPresent(person -> {
                result.put("employeeName", person.get("name"));
                result.putIfAbsent("position", person.get("category"));
                result.putIfAbsent("category", person.get("category"));
            });
        }
        if ("users".equals(module)) {
            result.put("organizationId", hierarchy.accountOrganization(row));
            var roleIds = access.roleIds(row, null, hierarchy);
            String titles = table("roles").stream().filter(role -> roleIds.contains(str(role.get("id"))))
                    .map(role -> str(role.get("name"))).distinct().sorted().collect(Collectors.joining("、"));
            result.put("positionNames", isAdmin(row) ? "系统管理员" : titles.isEmpty() ? "未分配" : titles);
        }
        if ("positions".equals(module) && row.containsKey("userId")) {
            table("users").stream().filter(account -> row.get("userId").equals(account.get("id"))).findFirst()
                    .ifPresent(account -> { result.put("username", account.get("username")); result.put("accountName", account.get("name")); });
            result.put("organizationType", str(hierarchy.get(str(row.get("organizationId"))).get("type")));
        }
        return result;
    }

    private Map<String, Object> sanitize(Map<String, Object> row, String module) {
        Map<String, Object> result = new LinkedHashMap<>(row);
        result.remove("passwordHash");
        result.remove("sessionVersion");
        if ("employees".equals(module)) {
            result.keySet().removeAll(Set.of("idCard", "socialInsurance", "salary", "healthCertificate", "bank", "bankName", "accountNo"));
        }
        if ("accounts".equals(module)) result.remove("accountNo");
        if ("organizations".equals(module) && OrganizationAccess.PROJECT.equals(row.get("type"))
                && str(row.get("capPolicy")).isBlank() && !str(row.get("mode")).isBlank()) {
            result.put("capPolicy", "营收比例");
        }
        if ("roles".equals(module) && row.get("modules") instanceof List<?> grants) {
            result.put("modules", grants.stream().filter(GRANTABLE_MODULES::contains).toList());
        }
        for (String kind : ATTACHMENTS) {
            result.remove(kind + "Path");
            result.remove(kind + "Content");
        }
        result.remove("voucherPath");
        result.remove("voucherContent");
        result.remove("password");
        return result;
    }

    public synchronized Map<String, Object> create(String module, Map<String, Object> values, Map<String, Object> user) throws IOException {
        checkAccess(module, user, true);
        if ("workflowNodes".equals(module)) return catalog.saveNode("", values, user);
        if ("permissionSettings".equals(module)) throw new IllegalArgumentException("请编辑现有配置");
        Map<String, Object> row = editableFields(module, values);
        row.put("id", UUID.randomUUID().toString());
        row.put("createdAt", now());
        row.put("updatedAt", now());
        row.put("createdBy", user.get("username"));
        row.put("createdName", user.get("name"));
        row.putIfAbsent("status", "organizations".equals(storageModule(module)) ? "启用" : "accounts".equals(module) ? "正常" : "草稿");
        if (!isAdmin(user)) {
            if (AccountScope.MODULES.contains(module)) new AccountScope(this, access, user).check(module, row, null);
            else assignProject(module, row, user);
        }
        if ("satisfactionSurveys".equals(module) && str(row.get("name")).isBlank()) row.put("name", user.get("name"));
        validateProjectRecord(module, row, null);
        if (WORKFLOW_MODULES.contains(module)) {
            row.put("billNo", nextBill(module));
            if ("purchases".equals(module)) row.put("orderNo", row.get("billNo"));
            row.putIfAbsent("approvalStatus", "未提交");
        }
        access.validate(module, row, null);
        if ("library".equals(module)) checkProject(module, row, user);
        if ("users".equals(module)) handlePassword(row, null);
        BusinessRules.calculate(this, module, row);
        handleFile(row);
        if (Inventory.POSTINGS.contains(module)) {
            if ("cashierRecords".equals(module)) {
                String reference = str(row.get("reference")).trim();
                if (reference.isEmpty() || reference.length() > 100) throw new IllegalArgumentException("请填写销售流水号（最多100字）");
                if (table(module).stream().anyMatch(sale -> row.get("projectId").equals(sale.get("projectId"))
                        && reference.equals(sale.get("reference")))) throw new IllegalArgumentException("本项目已登记该销售流水号");
                row.put("reference", reference);
            }
            Inventory.post(module, row, table("inventory"));
        }
        table(storageModule(module)).add(row);
        if ("positions".equals(module)) access.markManaged(row);
        log(module, row, user, "新增", "新增记录");
        persist();
        return describe(storageModule(module), row, access.organizations());
    }

    public synchronized Map<String, Object> update(String module, String id, Map<String, Object> values,
                                                    Map<String, Object> user) throws IOException {
        checkAccess(module, user, true);
        if (Inventory.POSTINGS.contains(module)) throw new IllegalStateException("已入账单据不能修改");
        if ("permissionSettings".equals(module)) return updatePermissions(id, values, user);
        if ("workflowNodes".equals(module)) return catalog.saveNode(id, values, user);
        Map<String, Object> row = mutable(storageModule(module), id);
        if ("projects".equals(module) && !OrganizationAccess.PROJECT.equals(row.get("type"))) {
            throw new NoSuchElementException("项目不存在");
        }
        boolean delegated = !isAdmin(user) && AccountScope.MODULES.contains(module);
        if (delegated) new AccountScope(this, access, user).check(module, row, row);
        else checkProject(module, row, user);
        if (!isAdmin(user) && !delegated && str(row.get("projectId")).isEmpty()) {
            throw new SecurityException("共享记录由管理员维护");
        }
        if (Set.of("已审批", "已签订").contains(str(row.get("status")))) throw new IllegalStateException("已审批或已签订的数据已锁定，不能修改");
        if ("待审批".equals(str(row.get("status")))) throw new IllegalStateException("审批中的数据不能修改，请先由审批人驳回");
        Map<String, Object> updated = new LinkedHashMap<>(row);
        updated.putAll(editableFields(module, values));
        if (WORKFLOW_MODULES.contains(module) && !updated.containsKey("approvalStatus")) {
            // A newly edited pre-workflow ledger row must go through approval before being counted again.
            updated.put("approvalStatus", "未提交");
            updated.put("status", "草稿");
            if (str(updated.get("billNo")).isBlank()) updated.put("billNo", nextBill(module));
        }
        if (delegated) new AccountScope(this, access, user).check(module, updated, row);
        else if (!isAdmin(user)) assignProject(module, updated, user);
        validateProjectRecord(module, updated, row);
        updated.put("updatedAt", now());
        access.validate(module, updated, row);
        if ("library".equals(module)) checkProject(module, updated, user);
        if ("users".equals(module)) {
            handlePassword(updated, str(row.get("passwordHash")));
            updated.put("sessionVersion", UUID.randomUUID().toString());
        }
        BusinessRules.calculate(this, module, updated);
        handleFile(updated);
        if ("organizations".equals(storageModule(module))) {
            OrganizationAccess before = access.organizations();
            for (var child : table("organizations")) {
                if (!child.containsKey("parentId") && id.equals(before.parentId(child))) child.put("parentId", id);
            }
        }
        row.clear();
        row.putAll(updated);
        if ("positions".equals(module)) access.markManaged(row);
        String detail = "修改记录";
        if ("users".equals(module) && !str(values.get("password")).isEmpty()) detail = "重置登录密码";
        if ("workOrders".equals(module) || "inspections".equals(module)) detail = "状态更新为" + str(updated.get("status"));
        log(module, updated, user, "修改", detail);
        persist();
        return describe(storageModule(module), updated, access.organizations());
    }

    private void validateActiveProject(String project) {
        var hierarchy = access.organizations();
        if (!OrganizationAccess.PROJECT.equals(hierarchy.get(project).get("type")) || !hierarchy.isActive(project)) {
            throw new IllegalArgumentException("请选择已启用的物业项目");
        }
    }

    private void validateProjectRecord(String module, Map<String, Object> row, Map<String, Object> previous) {
        if (!BUSINESS_MODULES.contains(module) || "projects".equals(module)) return;
        String project = str(row.get("projectId"));
        if (previous != null && !project.equals(str(previous.get("projectId")))) {
            throw new IllegalArgumentException("不能变更已有记录的所属项目");
        }
        if (!project.isBlank() || !Set.of("library", "materialSuppliers").contains(module)) {
            validateActiveProject(project);
        }
        if (previous != null && ("workOrders".equals(module) && "已关闭".equals(previous.get("status"))
                || "inspections".equals(module) && "已整改".equals(previous.get("status")))) {
            throw new IllegalStateException("已办结的记录不可修改");
        }
        PropertyRules.validate(this, module, row, previous);
    }

    public synchronized Map<String, Object> collect(String id, Map<String, Object> values, Map<String, Object> user) throws IOException {
        checkAccess("propertyFees", user, true);
        var bill = mutable("propertyFees", id);
        checkProject("propertyFees", bill, user);
        validateActiveProject(str(bill.get("projectId")));
        PropertyRules.collect(bill, values, str(user.get("username")));
        log("propertyFees", bill, user, "登记收款", "收款金额 " + values.get("amount") + " 元");
        persist();
        return sanitize(bill, "propertyFees");
    }

    private static Map<String, Object> editableFields(String module, Map<String, Object> values) {
        Map<String, Object> editable = new LinkedHashMap<>(values);
        METADATA_FIELDS.forEach(editable::remove);
        for (String kind : ATTACHMENTS) {
            if (str(editable.get(kind + "Content")).isBlank()) editable.remove(kind + "Name");
        }
        if ("roles".equals(module)) editable.keySet().retainAll(Set.of("roleCode","name","organizationType","status","description","delegatedRoleIds"));
        if ("positions".equals(module)) editable.keySet().retainAll(Set.of("userId","roleId","organizationId","status"));
        if (WORKFLOW_MODULES.contains(module)) WORKFLOW_FIELDS.forEach(editable::remove);
        if ("purchases".equals(module)) PURCHASE_RECEIPT_FIELDS.forEach(editable::remove);
        editable.keySet().removeIf(key -> !key.matches("[a-zA-Z][a-zA-Z0-9_]{0,63}"));
        if (!"users".equals(module)) editable.remove("password");
        if ("employees".equals(module)) editable.keySet().retainAll(Set.of("name", "category", "phone", "projectId", "entryDate", "employmentStatus", "remark"));
        if ("accounts".equals(module)) editable.keySet().retainAll(Set.of("projectId", "accountName", "bank", "balance", "status", "remark", "fileContent", "fileName"));
        if ("users".equals(module)) editable.keySet().retainAll(Set.of("username", "password", "name", "phone", "organizationId", "status"));
        if ("cashierRecords".equals(module)) editable.keySet().retainAll(Set.of("projectId", "date", "reference", "businessType", "stockId", "quantity", "price", "transactions", "income", "remark"));
        if ("propertyFees".equals(module)) editable.keySet().retainAll(Set.of("projectId", "roomId", "month", "category", "amount", "remark"));
        if ("workOrders".equals(module)) editable.keySet().removeAll(Set.of("date", "month", "period", "paymentDate", "purchaseDate"));
        if (Inventory.POSTINGS.contains(module)) editable.keySet().removeAll(Set.of("fileContent", "photoContent", "noticeContent", "estimateContent"));
        if (BUSINESS_MODULES.contains(module)) editable.keySet().removeAll(Set.of("annual", "year"));
        return editable;
    }

    public synchronized void delete(String module, String id, Map<String, Object> user) throws IOException {
        if (!isAdmin(user)) throw new SecurityException("普通用户无删除权限");
        checkAccess(module, user, true);
        if ("workflowNodes".equals(module)) {
            catalog.deleteNode(id, user);
            return;
        }
        if ("permissionSettings".equals(module)) throw new IllegalArgumentException("该配置不能删除");
        String storage = storageModule(module);
        Map<String, Object> row = mutable(storage, id);
        if ("projects".equals(module) && !OrganizationAccess.PROJECT.equals(row.get("type"))) {
            throw new NoSuchElementException("项目不存在");
        }
        if (Inventory.POSTINGS.contains(module)) throw new IllegalStateException("已入账单据不能删除");
        checkReferences(storage, id, row);
        if (row.containsKey("workflowInstanceId")) throw new IllegalStateException("已产生审批记录的单据不能删除");
        if (PropertyRules.collected(row) || Set.of("已关闭", "已整改").contains(str(row.get("status")))) {
            throw new IllegalStateException("已收款或已办结记录不可删除");
        }
        if (Set.of("已审批", "已签订").contains(str(row.get("status")))) throw new IllegalStateException("已审批或已签订的数据不能删除");
        if ("待审批".equals(str(row.get("status")))) throw new IllegalStateException("审批中的数据不能删除，请先由审批人驳回");
        table(storage).remove(row);
        table("workflowApprovals").removeIf(approval -> id.equals(str(approval.get("recordId")))
                && module.equals(str(approval.get("module"))));
        log(module, row, user, "删除", "删除记录并清理关联流程");
        persist(connection -> workflow.deleteByRecord(connection, module, id));
    }

    public synchronized Map<String, Object> submit(String module, String id, Map<String, Object> user) throws IOException {
        checkAccess(module, user, true);
        if (!WORKFLOW_MODULES.contains(module)) throw new IllegalArgumentException("该模块无需提交审批");
        Map<String, Object> row = mutable(module, id);
        checkProject(module, row, user);
        if (Set.of("待审批", "已审批").contains(str(row.get("status")))) {
            throw new IllegalStateException("当前状态不能重复提交");
        }
        validateProjectRecord(module, row, row);
        if (PAYMENT_MODULES.contains(module)) BusinessRules.calculate(this, module, new LinkedHashMap<>(row));
        if ("materialPayments".equals(module)) {
            var orders = BusinessRules.purchaseIds(row);
            boolean busy = table("materialPayments").stream()
                    .filter(item -> "待审批".equals(item.get("status")) && !id.equals(item.get("id")))
                    .anyMatch(item -> BusinessRules.purchaseIds(item).stream().anyMatch(orders::contains));
            if (busy) throw new IllegalStateException("关联收货单已有付款审批在途，请处理后再提交");
        }
        List<Node> nodes = workflow.submissionNodes(module);
        workflow.validateCandidates(nodes, str(row.get("projectId")), table("users"), str(user.get("username")));
        String firstNode = nodes.get(0).name();
        var definition = workflow.activeDefinition(module);
        String approvalId = UUID.randomUUID().toString();
        row.put("status", "待审批");
        row.put("approvalStatus", "审批中");
        row.put("currentNode", firstNode);
        row.put("workflowInstanceId", approvalId);
        row.put("submittedAt", now());
        row.put("updatedAt", now());
        Map<String, Object> approval = new LinkedHashMap<>();
        approval.put("id", approvalId);
        approval.put("recordId", id);
        approval.put("module", module);
        approval.put("moduleName", moduleName(module));
        approval.put("flowId", definition.get("id"));
        approval.put("flowName", definition.get("flowName"));
        approval.put("version", definition.get("version"));
        approval.put("billNo", row.getOrDefault("billNo", id));
        approval.put("projectId", row.get("projectId"));
        approval.put("title", row.getOrDefault("title", row.getOrDefault("name", moduleName(module) + "审批")));
        if ("purchases".equals(module)) approval.put("title", "采购事前审批 · " + row.get("category") + " · " + row.get("materialName"));
        if ("materialPayments".equals(module)) approval.put("title", "收货付款事后审批 · " + row.get("receiptNo"));
        approval.put("amount", row.getOrDefault("amount", row.getOrDefault("totalScore", 0)));
        approval.put("status", "待审批");
        approval.put("currentNode", firstNode);
        approval.put("currentApprover", "");
        approval.put("initiator", user.get("username"));
        approval.put("initiatorName", user.get("name"));
        approval.put("createdAt", now());
        approval.put("updatedAt", now());
        approval.put("history", new ArrayList<Map<String, Object>>());
        table("workflowApprovals").add(approval);
        log(module, row, user, "提交", "提交至" + firstNode);
        List<Map<String, Object>> users = table("users");
        persist(connection -> workflow.start(connection, approval, nodes, users));
        return sanitize(row, module);
    }

    @SuppressWarnings("unchecked")
    public synchronized Map<String, Object> approve(String approvalId, String action, String comment,
                                                     Map<String, Object> user) throws IOException {
        if (!Set.of("pass", "reject").contains(action)) throw new IllegalArgumentException("审批动作无效");
        if ("reject".equals(action) && comment.isBlank()) throw new IllegalArgumentException("请填写驳回意见");
        if (comment.length() > 1000) throw new IllegalArgumentException("审批意见不能超过 1000 个字符");
        Map<String, Object> approval = mutable("workflowApprovals", approvalId);
        if (!"待审批".equals(str(approval.get("status")))) throw new IllegalStateException("该流程已处理");
        boolean pass = "pass".equals(action);
        String module = str(approval.get("module"));
        checkAccess(module, user, false);
        if (user.get("username").equals(approval.get("initiator"))) throw new SecurityException("发起人不能审核自己的申请");
        ApprovalTask task = workflow.requireApprovalTask(approvalId, user);
        String currentNode = task.name();
        Map<String, Object> row = mutable(module, str(approval.get("recordId")));
        checkProject(module, row, user);
        requireAction(user, module, "approve", str(row.get("id")), "");
        boolean finished = pass && task.nextNodeName() == null;
        if (finished && PAYMENT_MODULES.contains(module)) {
            var settlement = new LinkedHashMap<>(row);
            BusinessRules.calculate(this, module, settlement);
            BusinessRules.onPaymentApproved(this, module, settlement);
            row.putAll(settlement);
        }
        String nextNode = pass ? (finished ? "完成" : task.nextNodeName()) : "发起人修改";
        approval.put("status", pass ? (finished ? "已通过" : "待审批") : "已驳回");
        approval.put("currentNode", nextNode);
        approval.put("updatedAt", now());
        approval.put("approver", user.get("username"));
        approval.put("comment", comment);
        row.put("status", pass ? (finished ? "已审批" : "待审批") : "已驳回");
        row.put("approvalStatus", pass ? (finished ? "审批通过" : "审批中") : "审批驳回");
        row.put("currentNode", nextNode);
        if (finished) row.put("approvedAt", now());
        row.put("approverName", user.get("name"));
        row.put("approvalComment", comment);
        List<Map<String, Object>> previousHistory = (List<Map<String, Object>>) approval.get("history");
        List<Map<String, Object>> history = previousHistory == null ? new ArrayList<>() : new ArrayList<>(previousHistory);
        Map<String, Object> event = new LinkedHashMap<>();
        event.put("node", currentNode);
        event.put("action", pass ? "通过" : "驳回");
        event.put("approver", user.get("username"));
        event.put("approverName", user.get("name"));
        event.put("comment", comment);
        event.put("createdAt", now());
        history.add(event);
        approval.put("history", history);
        log(module, row, user, pass ? "审批通过" : "审批驳回", comment);
        persist(connection -> workflow.complete(connection, approval, task, pass, finished, comment, user, nextNode));
        return new LinkedHashMap<>(approval);
    }

    public synchronized Map<String, Object> receive(String id, Map<String, Object> values, Map<String, Object> user) throws IOException {
        checkAccess("purchases", user, true);
        Map<String, Object> original = mutable("purchases", id);
        Map<String, Object> row = new LinkedHashMap<>(original);
        checkProject("purchases", row, user);
        validateActiveProject(str(row.get("projectId")));
        if (!"已审批".equals(str(row.get("status")))) throw new IllegalStateException("采购订单审批通过后才能收货");
        if ("已收货".equals(str(row.get("receiptStatus")))) throw new IllegalStateException("该订单已完成收货，不能重复入库");
        if (row.get("items") instanceof List<?> items && !items.isEmpty()) {
            BusinessRules.receiveItems(row, values.get("items"));
        } else {
            double quantity = BusinessRules.receiptValue(values.get("actualQuantity"));
            double price = BusinessRules.receiptValue(values.get("actualPrice"));
            if (!Double.isFinite(quantity * price) || quantity <= 0 || price < 0) {
                throw new IllegalArgumentException("实收数量和价格必须有效");
            }
            row.put("actualQuantity", quantity);
            row.put("actualPrice", price);
            row.put("actualAmount", BusinessRules.lineAmount(quantity, price));
        }
        for (String kind : List.of("delivery", "receiptPhoto")) {
            if (str(values.get(kind + "Content")).isBlank()) continue;
            row.put(kind + "Content", values.get(kind + "Content"));
            row.put(kind + "Name", values.get(kind + "Name"));
            saveAttachment(row, kind + "Content", kind + "Name", kind + "Path", kind + "Size");
        }
        row.put("receiptStatus", "已收货");
        row.put("receiptNo", nextBill("receipts"));
        row.put("receivedAt", now());
        row.put("receiverName", user.get("name"));
        row.put("receiptRemark", values.getOrDefault("receiptRemark", ""));
        row.put("updatedAt", now());
        Inventory.receive(table("inventory"), row);
        original.putAll(row);
        log("purchases", row, user, "收货", "验收并入库，实收金额 " + row.get("actualAmount"));
        persist();
        return sanitize(row, "purchases");
    }

    public synchronized List<Map<String, Object>> todos(Map<String, Object> user, String box) throws IOException {
        Set<String> visibleIds = workflow.visibleIds(user);
        var pendingTasks = "done".equals(box) ? Map.<String,ApprovalTask>of() : workflow.pendingTasks();
        Set<String> modules = allowedModules(user);
        OrganizationAccess hierarchy = access.organizations();
        Map<String, Set<String>> projectScopes = new LinkedHashMap<>();
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> row : table("workflowApprovals")) {
            String module = str(row.get("module"));
            if (!modules.contains(module)) continue;
            if (!isAdmin(user) && !inScope(module, row, hierarchy.accountOrganization(user),
                    projectScopes.computeIfAbsent(module, key -> projectScope(key, user, hierarchy)), hierarchy)) continue;
            boolean pending = "待审批".equals(str(row.get("status")));
            if (!"history".equals(box) && pending == "done".equals(box)) continue;
            String id = str(row.get("id"));
            boolean canApprove = pending && !user.get("username").equals(row.get("initiator")) && workflow.canApprove(pendingTasks.get(id), user)
                    && (isAdmin(user) || permittedAction(user, module, "approve", str(row.get("projectId")), hierarchy));
            if (!visibleIds.contains(id) && !canApprove) continue;
            Map<String, Object> item = new LinkedHashMap<>(row);
            item.putIfAbsent("version", 1);
            item.put("canApprove", canApprove);
            result.add(item);
        }
        result.sort(Comparator.comparing((Map<String, Object> row) -> str(row.get("createdAt"))).reversed());
        return result;
    }

    public synchronized Map<String, Object> workflowDetail(String module, String recordId, String approvalId,
                                                            Map<String, Object> user) throws IOException {
        checkAccess(module, user, false);
        if (!WORKFLOW_MODULES.contains(module)) throw new IllegalArgumentException("该模块没有审批流程");
        Map<String, Object> record = find(module, recordId);
        checkProject(module, record, user);
        boolean exactApproval = approvalId != null && !approvalId.isBlank();
        if (exactApproval && !workflow.visibleIds(user).contains(approvalId) && !workflow.canApprove(approvalId, user)) {
            throw new SecurityException("无权查看指定的审批记录");
        }
        String instanceId = exactApproval ? approvalId : str(record.get("workflowInstanceId"));
        Map<String, Object> detail = workflow.detail(module, recordId, instanceId);
        if (exactApproval && !Boolean.TRUE.equals(detail.get("exists"))) {
            throw new NoSuchElementException("审批记录不存在或不属于该单据");
        }
        if ("materialPayments".equals(module)) {
            var receipts = new ArrayList<Map<String, Object>>();
            for (String orderId : BusinessRules.purchaseIds(record)) {
                table("purchases").stream().filter(order -> orderId.equals(order.get("id"))
                        && record.get("projectId").equals(order.get("projectId")))
                        .findFirst().ifPresent(order -> receipts.add(fields(order, "id", "orderNo", "receiptNo", "category",
                                "supplierId", "purchaseDate", "approvedAt", "approverName", "receiverName", "receivedAt",
                                "receiptRemark", "amount", "actualAmount", "paidAmount", "materialName", "quantity", "price",
                                "actualPrice", "actualQuantity", "items", "deliveryName", "receiptPhotoName")));
            }
            detail.put("receipts", receipts);
        }
        if ("purchases".equals(module) && allowedModules(user).contains("materialPayments")
                && (isAdmin(user) || projectScope("materialPayments", user, access.organizations()).contains(str(record.get("projectId"))))) {
            detail.put("payments", table("materialPayments").stream()
                    .filter(payment -> record.get("projectId").equals(payment.get("projectId"))
                            && BusinessRules.purchaseIds(payment).contains(recordId))
                    .map(payment -> fields(payment, "id", "billNo", "status", "amount", "paidAt", "approvalComment")).toList());
        }
        detail.put("record", record);
        return detail;
    }

    public synchronized List<Map<String, Object>> workflowDefinitions(Map<String, Object> user) throws IOException {
        if (!isAdmin(user)) throw new SecurityException("普通用户无流程配置查看权限");
        return workflow.definitions();
    }

    public synchronized List<Map<String, Object>> workflowPreview(String module, Map<String, Object> user) throws IOException {
        if (!allowedModules(user).contains(module)) throw new SecurityException("无权查看此流程");
        if (!WORKFLOW_MODULES.contains(module)) return List.of();
        return workflow.activePreview(module);
    }

    public synchronized Map<String, Object> saveWorkflow(Map<String, Object> values, Map<String, Object> user) throws IOException {
        if (!isAdmin(user)) throw new SecurityException("仅管理员可以维护流程配置");
        return catalog.save(values, user);
    }

    public synchronized Map<String, Object> publishWorkflow(String id, Map<String, Object> user) throws IOException {
        if (!isAdmin(user)) throw new SecurityException("仅管理员可以发布流程");
        return catalog.publish(id, user);
    }

    public synchronized void deleteWorkflow(String id, Map<String, Object> user) throws IOException {
        if (!isAdmin(user)) throw new SecurityException("仅管理员可以删除流程");
        catalog.delete(id, user);
    }

    public synchronized Map<String, Object> dashboard(Map<String, Object> user, DashboardFilter filter) throws IOException {
        String screen = "propertyDashboard";
        if (!allowedModules(user).contains(screen)) throw new SecurityException("无权访问运营看板");
        var projects = listRows("organizations", user, RecordFilter.NONE);
        Set<String> scope = isAdmin(user) ? null : projectScope(screen, user, access.organizations());
        var result = DashboardReport.calculate(this::table, projects, filter, scope);
        result.put("pending", todos(user, "todo").size());
        return result;
    }

    public synchronized Map<String, Object> file(String id, Map<String, Object> user) {
        return file("library", id, "file", user);
    }

    /** A voucher supplements a settled payment without changing its approved attachments or financial data. */
    public synchronized Map<String, Object> uploadVoucher(String module, String id, Map<String, Object> values,
                                                           Map<String, Object> user) throws IOException {
        if (!Set.of("materialPayments", "salaryPayments").contains(module)) {
            throw new IllegalArgumentException("该模块不支持上传支付凭证");
        }
        checkAccess(module, user, true);
        Map<String, Object> payment = mutable(module, id);
        checkProject(module, payment, user);
        if (!isAdmin(user) && str(payment.get("projectId")).isBlank()) throw new SecurityException("共享记录由管理员维护");
        if (!"已审批".equals(payment.get("status"))) throw new IllegalStateException("审批通过后才能上传支付凭证");
        Map<String, Object> voucher = new LinkedHashMap<>();
        voucher.put("voucherName", str(values.get("fileName")).trim());
        voucher.put("voucherContent", str(values.get("fileContent")));
        saveAttachment(voucher, "voucherContent", "voucherName", "voucherPath", "voucherSize");
        if (!voucher.containsKey("voucherPath")) throw new IllegalArgumentException("请选择支付凭证");
        payment.putAll(voucher);
        payment.put("voucherUploadedBy", user.get("username"));
        payment.put("voucherUploadedAt", now());
        payment.put("updatedAt", payment.get("voucherUploadedAt"));
        log(module, payment, user, "上传支付凭证", str(voucher.get("voucherName")));
        persist();
        return sanitize(payment, module);
    }

    /** Finance can inspect delivery evidence only through an authorized payment for that receipt. */
    public synchronized Map<String, Object> receiptFile(String paymentId, String orderId, String kind, Map<String, Object> user) {
        checkAccess("materialPayments", user, false);
        var payment = mutable("materialPayments", paymentId);
        checkProject("materialPayments", payment, user);
        if (!Set.of("delivery", "receiptPhoto").contains(kind) || !BusinessRules.purchaseIds(payment).contains(orderId)) {
            throw new SecurityException("附件不属于该收货付款单");
        }
        var order = mutable("purchases", orderId);
        if (!payment.get("projectId").equals(order.get("projectId"))) throw new SecurityException("收货项目不一致");
        if (order.get(kind + "Path") == null) throw new NoSuchElementException("缺少收货附件");
        return Map.of("fileName", order.get(kind + "Name"), "filePath", order.get(kind + "Path"));
    }

    /** Download an attachment, photo or payment voucher after checking its module and project. */
    public synchronized Map<String, Object> file(String module, String id, String kind, Map<String, Object> user) {
        checkModule(module);
        checkAccess(module, user, false);
        if (AccountScope.MODULES.contains(module)) throw new SecurityException("账号和岗位不提供附件");
        Map<String, Object> row = new LinkedHashMap<>(mutable(storageModule(module), id));
        checkProject(module, row, user);
        if (!ATTACHMENTS.contains(kind) && !"voucher".equals(kind)) throw new IllegalArgumentException("附件类型无效");
        Object path = row.get(kind + "Path");
        if (path == null) throw new NoSuchElementException("文件不存在");
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("filePath", path);
        result.put("fileName", row.get(kind + "Name"));
        return result;
    }

    private void handleFile(Map<String, Object> row) throws IOException {
        for (String kind : ATTACHMENTS) {
            saveAttachment(row, kind + "Content", kind + "Name", kind + "Path", kind + "Size");
        }
    }

    private void saveAttachment(Map<String, Object> row, String contentKey, String nameKey,
                                String pathKey, String sizeKey) throws IOException {
        String content = str(row.remove(contentKey));
        if (content.isEmpty()) return;
        String fileName = str(row.get(nameKey)).replaceAll("[\\\\/:*?\"<>|]", "_");
        if (fileName.length() > 120 || fileName.chars().anyMatch(Character::isISOControl)
                || !fileName.matches("(?i).+[.](pdf|png|jpg|jpeg|docx|xlsx|csv|txt)")) {
            throw new IllegalArgumentException("仅支持 PDF、PNG、JPG、DOCX、XLSX、CSV、TXT，文件名最多120字");
        }
        byte[] bytes;
        try {
            int comma = content.indexOf(',');
            bytes = Base64.getDecoder().decode(comma >= 0 ? content.substring(comma + 1) : content);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("文件内容编码错误");
        }
        if (bytes.length == 0) throw new IllegalArgumentException("文件内容不能为空");
        if (bytes.length > 10 * 1024 * 1024) throw new IllegalArgumentException("单个附件不能超过 10MB");
        String stored = UUID.randomUUID() + "-" + fileName;
        Files.write(uploadDir.resolve(stored), bytes);
        row.put(nameKey, fileName);
        row.put(pathKey, stored);
        row.put(sizeKey, bytes.length);
    }

    public Path uploadedFile(String storedName) {
        Path path = uploadDir.resolve(Path.of(storedName).getFileName().toString()).normalize();
        if (Files.isSymbolicLink(path) || !path.startsWith(uploadDir)) throw new SecurityException("非法文件路径");
        return path;
    }

    private void handlePassword(Map<String, Object> row, String oldHash) {
        String password = str(row.remove("password"));
        if (password.isEmpty() && oldHash != null) return;
        PasswordHasher.validate(password);
        row.put("passwordHash", PasswordHasher.hash(password));
    }

    private void checkAccess(String module, Map<String, Object> user, boolean write) {
        checkModule(module);
        if (!allowedModules(user).contains(module)) throw new SecurityException("没有该模块的访问权限");
        if (write && Set.of("projects", "accounts").contains(module) && !isAdmin(user)) {
            throw new SecurityException("只有管理员可以维护项目和资金账户");
        }
        if (write && READONLY_MODULES.contains(module)) throw new SecurityException("该模块为自动汇总或只读数据");
    }

    private void checkProject(String module, Map<String, Object> row, Map<String, Object> user) {
        if (isAdmin(user)) return;
        String projectId = str(row.get("projects".equals(module) ? "id" : "projectId"));
        var hierarchy = access.organizations();
        if (!projectScope(module, user, hierarchy).contains(projectId)
                && !(projectId.isEmpty() && Set.of("library", "materialSuppliers").contains(module))) {
            throw new SecurityException("不能操作其他项目的数据");
        }
        if ("library".equals(module) && !access.mayReadDocument(row, user, hierarchy)) {
            throw new SecurityException("当前角色无权访问该资料");
        }
    }

    private void assignProject(String module, Map<String, Object> row, Map<String, Object> user) {
        Set<String> projects = projectScope(module, user, access.organizations());
        String project = str(row.get("projectId"));
        if (project.isEmpty() && projects.size() == 1) project = projects.iterator().next();
        if (!projects.contains(project)) throw new SecurityException("请选择权限范围内的项目");
        row.put("projectId", project);
    }

    private static String storageModule(String module) {
        return "projects".equals(module) ? "organizations" : module;
    }

    private static Set<String> grantableModules() {
        Set<String> modules = new java.util.TreeSet<>(BUSINESS_MODULES);
        modules.addAll(DASHBOARDS);
        return modules;
    }

    private Set<String> allowedModules(Map<String, Object> user) {
        Set<String> modules = new java.util.TreeSet<>();
        modules.add("todo");
        if (isAdmin(user)) {
            modules.addAll(BUSINESS_MODULES);
            modules.addAll(SYSTEM_MODULES);
            modules.addAll(DASHBOARDS);
            modules.addAll(Set.of("workflowFlow", "approvalRecords"));
        } else {
            if (new AccountScope(this, access, user).active()) modules.addAll(AccountScope.MODULES);
            for (String id : access.roleIds(user, null, access.organizations())) modules.addAll(roleModules(id));
        }
        return modules;
    }

    /** A role held at another site must never grant write access at a read-only site. */
    public synchronized void requireExport(Map<String,Object> user, String module, String projectId) {
        if (isAdmin(user)) return;
        if (SYSTEM_MODULES.contains(module)) throw new SecurityException("系统名册仅限管理员导出");
        var hierarchy = access.organizations();
        var projects = projectScope(module,user,hierarchy);
        if (!projectId.isEmpty()) {
            requireAction(user,module,"export",null,projectId);
        } else if (projects.stream().anyMatch(project -> !permittedAction(user,module,"export",project,hierarchy))) {
            throw new SecurityException("请先选择有导出权限的项目");
        }
    }

    public synchronized void requireAction(Map<String,Object> user, String module, String action, String id, String requestedProject) {
        if (isAdmin(user) || SYSTEM_MODULES.contains(module)) return;
        String project = requestedProject;
        if (id != null) {
            Map<String,Object> row = mutable(storageModule(module), id);
            project = str(row.get("projectId"));
        }
        var hierarchy = access.organizations();
        var projects = projectScope(module, user, hierarchy);
        if (project.isEmpty() && projects.size() == 1) project = projects.iterator().next();
        if (!projects.contains(project) || !permittedAction(user, module, action, project, hierarchy)) {
            throw new SecurityException("当前岗位无权在该项目执行此操作");
        }
    }

    private boolean permittedAction(Map<String,Object> user, String module, String action,
                                    String project, OrganizationAccess hierarchy) {
        return access.roleIds(user, project, hierarchy).stream().anyMatch(id ->
                roleModules(id).contains(module) && access.actionEnabled(id, module, action));
    }

    private Set<String> projectScope(String module, Map<String, Object> user, OrganizationAccess hierarchy) {
        String home = hierarchy.accountOrganization(user);
        Set<String> projects = hierarchy.projectIds(home);
        if (isAdmin(user)) return projects;
        projects.removeIf(project -> access.roleIds(user, project, hierarchy).stream()
                .noneMatch(role -> roleModules(role).contains(module)));
        return projects;
    }

    private Set<String> roleModules(String id) {
        return access.role(id).map(role -> {
            if (!(role.get("modules") instanceof List<?> values)) return Set.<String>of();
            return values.stream().map(value -> str(value)).filter(GRANTABLE_MODULES::contains).collect(Collectors.toSet());
        }).orElseGet(Set::of);
    }

    private List<Map<String, Object>> permissionSettings() {
        return table("roles").stream().filter(role -> !AccessAdministration.builtInRole(role)).map(role -> {
            Map<String, Object> item = fields(role, "id", "name", "organizationType", "status");
            item.put("deniedActions", role.getOrDefault("deniedActions", List.of()));
            item.put("modules", new ArrayList<>(roleModules(str(role.get("id")))));
            return item;
        }).toList();
    }

    private Map<String, Object> updatePermissions(String id, Map<String, Object> values, Map<String, Object> operator) throws IOException {
        Map<String, Object> role = mutable("roles", id);
        if (AccessAdministration.builtInRole(role)) throw new IllegalArgumentException("系统角色的权限固定");
        if (!(values.get("modules") instanceof List<?> input)) throw new IllegalArgumentException("请选择可见模块");
        List<String> modules = input.stream().map(value -> str(value)).distinct().sorted().toList();
        if (!GRANTABLE_MODULES.containsAll(modules)) throw new IllegalArgumentException("包含不可配置的模块");
        if (workflow.referencedRoleModules(id).stream().filter(WORKFLOW_MODULES::contains).anyMatch(module -> !modules.contains(module))) {
            throw new IllegalArgumentException("请先调整使用该角色的流程节点，再移除对应模块权限");
        }
        var raw = values.getOrDefault("deniedActions", role.getOrDefault("deniedActions", List.of()));
        if (!(raw instanceof List<?> denied)) throw new IllegalArgumentException("请选择有效的操作权限");
        var actions = denied.stream().map(value -> str(value)).distinct().sorted().toList();
        for (var code : actions) {
            if (!code.matches("wuye:[A-Za-z]+:(add|edit|export|approve|submit|receive|collect|voucher)")) {
                throw new IllegalArgumentException("无效的操作权限");
            }
            if (code.endsWith(":approve") && workflow.referencedRoleModules(id).contains(code.split(":")[1])) {
                throw new IllegalArgumentException("请先调整该角色的审批节点");
            }
        }
        role.put("deniedActions", actions);
        role.put("modules", modules);
        role.put("updatedAt", now());
        log("permissionSettings", role, operator, "配置", "修改角色的可见模块");
        persist();
        return permissionSettings().stream().filter(item -> id.equals(item.get("id"))).findFirst().orElseThrow();
    }

    private void checkReferences(String module, String id, Map<String, Object> row) throws IOException {
        boolean referenced = switch (module) {
            case "organizations" -> {
                var hierarchy = access.organizations();
                yield table("organizations").stream().anyMatch(child -> id.equals(hierarchy.parentId(child)))
                        || table("users").stream().anyMatch(account -> id.equals(hierarchy.accountOrganization(account)))
                        || table("positions").stream().anyMatch(position -> id.equals(position.get("organizationId")))
                        || tables.values().stream().flatMap(List::stream).anyMatch(record -> id.equals(record.get("projectId")));
            }
            case "rooms" -> table("propertyFees").stream().anyMatch(fee -> id.equals(fee.get("roomId")));
            case "accounts" -> PAYMENT_MODULES.stream().flatMap(key -> table(key).stream()).anyMatch(pay -> id.equals(pay.get("accountId")));
            case "materialSuppliers" -> table("purchases").stream().anyMatch(order -> id.equals(order.get("supplierId")));
            case "employees" -> Set.of("attendance", "leaves", "attendanceCorrections", "salaryPayments").stream()
                    .flatMap(key -> table(key).stream()).anyMatch(entry -> id.equals(entry.get("employeeId"))
                            || entry.get("items") instanceof List<?> lines && lines.stream()
                            .anyMatch(line -> line instanceof Map<?, ?> item && id.equals(item.get("employeeId"))));
            case "users" -> isAdmin(row) || table("positions").stream().anyMatch(position -> id.equals(position.get("userId")))
                    || table("logs").stream().anyMatch(log -> row.get("username").equals(log.get("username")))
                    || table("workflowApprovals").stream().anyMatch(approval -> row.get("username").equals(approval.get("currentApprover"))
                            || row.get("username").equals(approval.get("initiator")));
            case "roles" -> AccessAdministration.builtInRole(row)
                    || table("roles").stream().anyMatch(role -> role.get("delegatedRoleIds") instanceof List<?> ids && ids.contains(id))
                    || table("positions").stream().anyMatch(position -> id.equals(position.get("roleId")))
                    || table("library").stream().anyMatch(doc -> doc.get("allowedRoles") instanceof List<?> ids && ids.contains(id))
                    || !workflow.referencedRoleModules(id).isEmpty();
            default -> false;
        };
        if (referenced) throw new IllegalArgumentException("该记录由系统管理或已被其他记录引用，不能删除");
    }

    private void checkModule(String module) {
        if (!BUSINESS_MODULES.contains(module) && !SYSTEM_MODULES.contains(module)) throw new NoSuchElementException("未知业务模块");
    }

    void log(String module, Map<String, Object> row, Map<String, Object> user, String action, String detail) {
        Map<String, Object> log = new LinkedHashMap<>();
        log.put("id", UUID.randomUUID().toString());
        log.put("createdAt", now());
        log.put("module", module);
        log.put("moduleName", moduleName(module));
        log.put("recordId", row.get("id"));
        log.put("projectId", row.get("projectId"));
        log.put("action", action);
        log.put("operator", user.get("name"));
        log.put("username", user.get("username"));
        log.put("detail", detail);
        table("logs").add(log);
    }

    String nextBill(String module) {
        String prefix = switch (module) {
            case "purchases" -> "CG";
            case "receipts" -> "SH";

            default -> PAYMENT_MODULES.contains(module) ? "FK" : "SP";
        };
        String stem = prefix + LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE);
        // Several workflows share a prefix. Deleted drafts may leave gaps, so count + 1 can duplicate a bill.
        boolean receipt = "receipts".equals(module);
        String field = receipt ? "receiptNo" : "billNo";
        var sources = receipt ? Set.of("purchases") : WORKFLOW_MODULES;
        long last = sources.stream().flatMap(key -> table(key).stream())
                .map(row -> str(row.get(field))).filter(code -> code.startsWith(stem))
                .map(code -> code.substring(stem.length())).filter(suffix -> suffix.matches("[0-9]{1,12}"))
                .mapToLong(Long::parseLong).max().orElse(0);
        return stem + String.format(java.util.Locale.ROOT, "%04d", last + 1);
    }

    static String moduleName(String module) {
        Map<String, String> names = Map.ofEntries(
                Map.entry("satisfactionSurveys", "满意度调查"), Map.entry("cashierRecords", "销售收银"), Map.entry("stockMovements", "领用与退库"),
                Map.entry("revenueNew", "经营月报"), Map.entry("workers", "宿舍入住"),
                Map.entry("purchases", "采购收货"), Map.entry("stocktakes", "物资盘点"), Map.entry("library", "资料库"),
                Map.entry("materialSuppliers", "供应商"), Map.entry("employees", "员工档案"), Map.entry("attendance", "员工考勤"),
                Map.entry("propertyContracts", "服务合同"), Map.entry("accounts", "资金账户"), Map.entry("rooms", "房屋与客户"),
                Map.entry("workOrders", "服务工单"), Map.entry("inspections", "日常巡检"), Map.entry("propertyFees", "收费台账"),
                Map.entry("materialPayments", "物资付款"), Map.entry("salaryPayments", "工资付款"),
                Map.entry("utilityPayments", "水电费付款"), Map.entry("wastePayments", "垃圾清运费付款"),
                Map.entry("miscPayments", "其他付款"), Map.entry("workflowNodes", "流程节点"), Map.entry("workflowDefinitions", "流程图"),
                Map.entry("projects", "项目档案"), Map.entry("organizations", "组织机构"),
                Map.entry("roles", "角色管理"), Map.entry("users", "账户管理"), Map.entry("positions", "岗位管理"),
                Map.entry("permissionSettings", "权限设置"), Map.entry("leaves", "请假"), Map.entry("attendanceCorrections", "考勤补卡"));
        return names.getOrDefault(module, module);
    }

    synchronized void persist() throws IOException {
        persist(null);
    }

    synchronized void persist(BusinessRecordDao.SqlWork additionalWork) throws IOException {
        try {
            database.persist(tables, additionalWork);
        } catch (IOException e) {
            try {
                tables = database.load();
            } catch (IOException reloadFailure) {
                tables = null;
                e.addSuppressed(reloadFailure);
            }
            throw e;
        }
    }

    public Map<String, Object> databaseHealth() throws IOException {
        return database.health();
    }

    public void close() {
        database.close();
    }

    static boolean isAdmin(Map<String, Object> user) {
        return "ADMIN".equals(str(user.get("role")));
    }

}
