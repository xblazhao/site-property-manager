package com.property.wuye.service;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.property.wuye.util.RecordValues.str;

/** Directory management is delegated explicitly, independently from access to business records. */
final class AccountScope {
    static final Set<String> MODULES = Set.of("users", "positions");
    private final Map<String, Set<String>> assignable = new LinkedHashMap<>();
    private final Set<String> accounts = new LinkedHashSet<>();
    private final OrganizationAccess hierarchy;
    private final String operatorId;
    private int managementLevel = 3;

    AccountScope(BusinessService store, AccessAdministration access, Map<String, Object> operator) {
        hierarchy = access.organizations();
        operatorId = str(operator.get("id"));
        String home = hierarchy.accountOrganization(operator);
        if (!hierarchy.isActive(home) || !AccessAdministration.enabled(operator)) return;
        var positions = store.table("positions");
        for (var post : positions) {
            if (!operatorId.equals(post.get("userId")) || !AccessAdministration.enabled(post)) continue;
            String root = str(post.get("organizationId"));
            if (!hierarchy.contains(home, root) || !hierarchy.isActive(root)) continue;
            var manager = access.role(str(post.get("roleId"))).orElse(Map.of());
            if (!AccessAdministration.enabled(manager) || !str(hierarchy.get(root).get("type")).equals(manager.get("organizationType"))
                    || !(manager.get("delegatedRoleIds") instanceof List<?> grants)) continue;
            for (Object id : grants) {
                var role = access.role(str(id)).orElse(null);
                if (role == null || !AccessAdministration.enabled(role) || !canDelegate(manager, role)) continue;
                for (var org : store.table("organizations")) {
                    String scope = str(org.get("id"));
                    if (org.get("type").equals(role.get("organizationType")) && hierarchy.contains(root, scope) && hierarchy.isActive(scope)) {
                        managementLevel = Math.min(managementLevel, level(manager));
                        assignable.computeIfAbsent(scope, key -> new LinkedHashSet<>()).add(str(id));
                    }
                }
            }
        }
        if (!active()) return;
        // A password reset affects all of a person's roles, even a second post outside this manager's remit.
        for (var account : store.table("users")) {
            if (mayManageAccount(account)) accounts.add(str(account.get("id")));
        }
        for (var post : positions) {
            if (!mayAssign(post)) accounts.remove(str(post.get("userId")));
        }
    }

    static boolean canDelegate(Map<String, Object> manager, Map<String, Object> target) {
        if (AccessAdministration.builtInRole(target) || manager.get("id").equals(target.get("id"))) return false;
        int parent = level(manager), child = level(target);
        boolean managesStaff = target.get("delegatedRoleIds") instanceof List<?> roles && !roles.isEmpty();
        return parent >= 0 && child >= parent && (child > parent || !managesStaff);
    }

    private static int level(Map<String, Object> role) {
        return List.of(OrganizationAccess.COMPANY, OrganizationAccess.BRANCH, OrganizationAccess.PROJECT)
                .indexOf(str(role.get("organizationType")));
    }

    String title() {
        return switch (managementLevel) {
            case 0 -> "机关管理岗";
            case 1 -> "分公司管理岗";
            case 2 -> "项目管理岗";
            default -> "业务岗";
        };
    }

    boolean active() { return !assignable.isEmpty(); }
    Map<String, Set<String>> assignable() { return assignable; }
    boolean manages(String id) { return accounts.contains(id); }

    private boolean mayManageAccount(Map<String, Object> row) {
        return !BusinessService.isAdmin(row) && !operatorId.equals(row.get("id"))
                && assignable.containsKey(hierarchy.accountOrganization(row));
    }

    private boolean mayAssign(Map<String, Object> row) {
        return assignable.getOrDefault(str(row.get("organizationId")), Set.of()).contains(str(row.get("roleId")));
    }

    boolean visible(String module, Map<String, Object> row) {
        return "users".equals(module) ? manages(str(row.get("id"))) : manages(str(row.get("userId"))) && mayAssign(row);
    }

    void check(String module, Map<String, Object> row, Map<String, Object> previous) {
        if (previous != null && !visible(module, previous)) throw new SecurityException("无权管理此账号或岗位");
        if ("users".equals(module)) {
            if (!mayManageAccount(row)) throw new SecurityException("只能维护授权组织范围内的下属账号");
            if (previous != null && !hierarchy.accountOrganization(previous).equals(hierarchy.accountOrganization(row))) {
                throw new SecurityException("账号跨组织调动需要系统管理员处理");
            }
        } else {
            if (!visible(module, row)) throw new SecurityException("该账号、任职组织或角色超出授权范围");
            if (previous != null && (!previous.get("userId").equals(row.get("userId"))
                    || !previous.get("organizationId").equals(row.get("organizationId")))) {
                throw new SecurityException("不能更换岗位所属账号或组织，请停用原岗位后重新分配");
            }
        }
    }
}
