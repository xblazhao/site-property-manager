package com.ruoyi.wuye.service;

import com.ruoyi.wuye.dao.WorkflowDao;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.UUID;

import static com.ruoyi.wuye.util.RecordValues.str;

/** Administrator-only workflow revision management, called under the BusinessService lock. */
final class WorkflowCatalog {
    private final BusinessService store;
    private final WorkflowService workflow;
    private final WorkflowDao dao;

    WorkflowCatalog(BusinessService store, WorkflowService workflow, WorkflowDao dao) {
        this.store = store;
        this.workflow = workflow;
        this.dao = dao;
    }

    Map<String, Object> save(Map<String, Object> values, Map<String, Object> operator) throws IOException {
        var flows = workflow.definitions();
        String existing = str(values.get("id"));
        String id = existing.isEmpty() ? UUID.randomUUID().toString() : existing;
        String module = required(values, "module", "业务模块", 64);
        if (!BusinessService.WORKFLOW_MODULES.contains(module)) throw new IllegalArgumentException("请选择支持审批的业务模块");
        String name = required(values, "flowName", "流程名称", 160);
        String code = required(values, "flowCode", "流程编码", 80);
        String page = str(values.get("page")).trim();
        if (page.length() > 255) throw new IllegalArgumentException("审批页面不能超过 255 字符");
        int version = positive(values.get("version"), "版本号");
        for (var other : flows) {
            if (id.equals(other.get("id"))) continue;
            boolean sameModule = module.equals(other.get("module"));
            if (code.equalsIgnoreCase(str(other.get("flowCode"))) && !sameModule) {
                throw new IllegalArgumentException("此流程编码已经关联其他业务模块");
            }
            if (sameModule && version == (int) other.get("version")) throw new IllegalArgumentException("该模块版本号已存在");
        }
        String sourceId;
        if (!existing.isEmpty()) {
            var previous = find(flows, id);
            requireDraft(previous);
            if (!module.equals(previous.get("module"))) throw new IllegalArgumentException("已有流程不能变更模块");
            sourceId = null;
        } else {
            String copyFrom = str(values.get("copyFrom"));
            sourceId = copyFrom.isBlank() ? str(workflow.activeDefinition(module).get("id")) : copyFrom;
            if (!module.equals(find(flows, sourceId).get("module"))) throw new IllegalArgumentException("仅能复制本模块的流程节点");
        }
        var flow = Map.<String, Object>of("id", id, "module", module, "flowName", name, "flowCode", code, "page", page, "version", version);
        store.log("workflowDefinitions", flow, operator, existing.isEmpty() ? "新增" : "编辑", name + " V" + version);
        store.persist(connection -> dao.saveDraft(connection, flow, sourceId));
        return find(workflow.definitions(), id);
    }

    Map<String, Object> publish(String id, Map<String, Object> operator) throws IOException {
        var flows = workflow.definitions();
        var draft = find(flows, id);
        requireDraft(draft);
        String module = str(draft.get("module"));
        int version = (int) draft.get("version");
        if (flows.stream().anyMatch(other -> module.equals(other.get("module")) && other.get("publishedAt") != null
                && version <= (int) other.get("version"))) {
            throw new IllegalArgumentException("发布版本号须高于本模块已发布的版本");
        }
        var nodes = workflow.configurableNodes().stream().filter(n -> id.equals(n.get("flowId"))).toList();
        if (nodes.isEmpty()) throw new IllegalArgumentException("没有审批节点的流程不能发布");
        for (var node : nodes) {
            if ("ORG_ROLE".equals(node.get("approverType"))) requireRole(str(node.get("roleId")), module);
            else if (!"ROLE".equals(node.get("approverType")) || !"ADMIN".equals(node.get("approverValue"))) {
                throw new IllegalArgumentException("发布前请将原有审批节点绑定到业务角色");
            }
        }
        store.log("workflowDefinitions", draft, operator, "发布", draft.get("flowName") + " V" + version);
        store.persist(connection -> dao.publish(connection, module, id));
        return find(workflow.definitions(), id);
    }

    void delete(String id, Map<String, Object> operator) throws IOException {
        var flow = find(workflow.definitions(), id);
        requireDraft(flow);
        store.log("workflowDefinitions", flow, operator, "删除", flow.get("flowName") + " V" + flow.get("version"));
        store.persist(connection -> dao.deleteDraft(connection, id));
    }

    Map<String, Object> saveNode(String id, Map<String, Object> values, Map<String, Object> operator) throws IOException {
        var all = workflow.configurableNodes();
        var node = id.isEmpty() ? new java.util.LinkedHashMap<String, Object>() : find(all, id);
        String flowId = str(values.getOrDefault("flowId", node.get("flowId")));
        var flow = find(workflow.definitions(), flowId);
        String module = str(flow.get("module"));
        if (!id.isEmpty() && !flowId.equals(node.get("flowId"))) throw new IllegalArgumentException("节点不能跨流程移动");
        boolean live = "1".equals(str(flow.get("enabled")));
        if (!live || id.isEmpty()) requireDraft(flow);
        if (live) {
            for (String key : List.of("nodeName", "condition", "previousId", "nextId", "timeLimitHours")) {
                if (values.containsKey(key) && !str(values.get(key)).equals(str(node.get(key)))) {
                    throw new IllegalStateException("已发布流程只允许调整审批角色，结构变更请复制新版本");
                }
            }
        }
        String roleId = str(values.getOrDefault("roleId", node.get("roleId")));
        if (!roleId.isEmpty()) {
            requireRole(roleId, module);
            node.put("approverType", "ORG_ROLE");
            node.put("approverValue", roleId);
        } else if (id.isEmpty()) {
            throw new IllegalArgumentException("新增节点必须选择审批角色");
        } else if ("ORG_ROLE".equals(node.get("approverType"))) {
            if (!flowId.equals("FD-" + module)) throw new IllegalArgumentException("自定义节点必须指定审批角色");
            var defaultNode = workflow.defaultNode(module, (int) node.get("nodeOrder"));
            node.put("approverType", defaultNode.approverType());
            node.put("approverValue", defaultNode.approverValue());
        }
        if (live) {
            store.log("workflowNodes", node, operator, "配置", "调整审批角色 " + node.get("nodeName"));
            store.persist(connection -> dao.updateApprover(connection, id, str(node.get("approverType")), str(node.get("approverValue"))));
        } else {
            if (id.isEmpty()) node.put("id", UUID.randomUUID().toString());
            if (id.isEmpty() || values.containsKey("nodeName")) node.put("nodeName", required(values, "nodeName", "节点名称", 120));
            String condition = str(values.getOrDefault("condition", node.get("condition"))).trim();
            if (condition.length() > 500) throw new IllegalArgumentException("执行条件不能超过 500 字符");
            node.put("condition", condition);
            node.put("timeLimitHours", positive(values.getOrDefault("timeLimitHours", node.getOrDefault("timeLimitHours", 24)), "审批时限"));
            var sequence = sequence(all, flowId);
            int index = id.isEmpty() ? sequence.size() : sequence.indexOf(node);
            sequence.remove(node);
            String previous = str(values.get("previousId")), next = str(values.get("nextId"));
            if (!previous.isEmpty()) index = sequence.indexOf(find(sequence, previous)) + 1;
            if (!next.isEmpty()) {
                int nextIndex = sequence.indexOf(find(sequence, next));
                if (!previous.isEmpty() && nextIndex != index) throw new IllegalArgumentException("前后节点必须相邻");
                index = nextIndex;
            }
            sequence.add(index, node);
            store.log("workflowNodes", node, operator, id.isEmpty() ? "新增" : "编辑", str(node.get("nodeName")));
            store.persist(connection -> dao.replaceDraftNodes(connection, flowId, sequence));
        }
        return find(workflow.configurableNodes(), str(node.get("id")));
    }

    void deleteNode(String id, Map<String, Object> operator) throws IOException {
        var all = workflow.configurableNodes();
        var node = find(all, id);
        requireDraft(node);
        String flowId = str(node.get("flowId"));
        var sequence = sequence(all, flowId);
        sequence.remove(node);
        store.log("workflowNodes", node, operator, "删除", str(node.get("nodeName")));
        store.persist(connection -> dao.replaceDraftNodes(connection, flowId, sequence));
    }

    private static List<Map<String, Object>> sequence(List<Map<String, Object>> nodes, String flowId) {
        return new ArrayList<>(nodes.stream().filter(n -> flowId.equals(n.get("flowId"))).toList());
    }

    private void requireRole(String id, String module) {
        var role = store.mutable("roles", id);
        if (!AccessAdministration.enabled(role) || AccessAdministration.builtInRole(role)) {
            throw new IllegalArgumentException("请选择已启用的业务角色");
        }
        if (role.get("deniedActions") instanceof List<?> denied && denied.contains("wuye:" + module + ":approve")) {
            throw new IllegalArgumentException("该角色没有审批权限");
        }
        if (!(role.get("modules") instanceof List<?> modules) || !modules.contains(module)) {
            throw new IllegalArgumentException("请先在权限设置中授予此角色对应的业务模块");
        }
    }

    private static void requireDraft(Map<String, Object> row) {
        if (row.get("publishedAt") != null || "1".equals(str(row.get("enabled")))) {
            throw new IllegalStateException("已发布的流程不可变更结构，请复制为新版本后编辑");
        }
    }

    private static Map<String, Object> find(List<Map<String, Object>> rows, String id) {
        return rows.stream().filter(row -> id.equals(row.get("id"))).findFirst()
                .orElseThrow(() -> new NoSuchElementException("流程或节点不存在"));
    }

    private static String required(Map<String, Object> row, String key, String label, int length) {
        String value = str(row.get(key)).trim();
        if (value.isBlank() || value.length() > length) throw new IllegalArgumentException(label + "必填且不得超过 " + length + " 字符");
        return value;
    }

    private static int positive(Object value, String label) {
        try {
            int number = Integer.parseInt(str(value));
            if (number > 0) return number;
        } catch (NumberFormatException ignored) {
            // Give the same feedback for a non-integer and an invalid range.
        }
        throw new IllegalArgumentException(label + "须为正整数");
    }
}
