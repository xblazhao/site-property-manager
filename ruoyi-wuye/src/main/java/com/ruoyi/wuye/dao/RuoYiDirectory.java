package com.ruoyi.wuye.dao;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ruoyi.system.mapper.SysDirectoryMapper;
import com.ruoyi.system.mapper.WuyeRecordMapper;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.apache.ibatis.session.SqlSession;

import static com.ruoyi.wuye.util.RecordValues.str;

/** Single system of record for users, departments, roles, and posts. Never duplicate login credentials. */
final class RuoYiDirectory {
    static final Set<String> MODULES = Set.of("users", "organizations", "roles", "positions");
    private final SysDirectoryMapper mapper;
    private final ObjectMapper json;

    RuoYiDirectory(SqlSession session, ObjectMapper json) {
        this.mapper = session.getMapper(SysDirectoryMapper.class);
        this.json = json;
    }

    void migrate(Map<String, List<Map<String, Object>>> tables, WuyeRecordMapper records) throws IOException {
        if (mapper.migrated() != 0) return;
        if (!mapper.loadDirectory().isEmpty()) throw new IOException("若依目录中已有记录，请检查目标数据库");
        int expected = 0;
        for (String module : MODULES) {
            for (var row : tables.getOrDefault(module, List.of())) {
                save(module, row);
                expected++;
            }
        }
        bind();
        var entries = mapper.loadDirectory();
        if (entries.size() != expected) throw new IOException("组织与账号迁移数量不一致");
        // Only remove rows that were copied, within the same transaction. Other ledgers are unchanged.
        for (var entry : entries) {
            if (records.delete(entry.module(), entry.id()) != 1) throw new IOException("迁移源记录缺失");
        }
        mapper.completeMigration();
    }

    List<SysDirectoryMapper.Entry> entries() { return mapper.loadDirectory(); }

    void applyGrants(List<Map<String, Object>> roles) {
        Map<String, List<String>> modules = new HashMap<>();
        for (var grant : mapper.loadGrants()) {
            modules.computeIfAbsent(grant.role(), ignored -> new ArrayList<>()).add(grant.module());
        }
        for (var role : roles) {
            if (!Set.of("ADMIN", "USER").contains(str(role.get("roleCode")))) {
                role.put("modules", modules.getOrDefault(str(role.get("id")), List.of()));
            }
        }
    }

    void save(String module, Map<String, Object> row) throws IOException {
        String id = str(row.get("id"));
        String name = str(row.get("name"));
        String status = "停用".equals(row.get("status")) ? "1" : "0";
        var extra = new LinkedHashMap<>(row);
        extra.remove("password");
        extra.remove("passwordHash");
        extra.remove("modules");
        String payload = json.writeValueAsString(extra);
        switch (module) {
            case "users" -> mapper.saveUser("ADMIN".equals(row.get("role")) ? 1L : null, id,
                    str(row.get("username")), name, str(row.get("phone")), str(row.get("passwordHash")), status, payload);
            case "organizations" -> mapper.saveDept(id, name, status, payload);
            case "positions" -> mapper.savePost(id, name, status, payload);
            case "roles" -> {
                String code = str(row.get("roleCode"));
                boolean admin = "ADMIN".equals(code);
                mapper.saveRole(admin ? 1L : null, id, name, admin ? "admin" : code, status,
                        str(row.get("organizationType")), admin ? "1" : "4", payload);
                mapper.clearPermissions(id);
                if (admin) mapper.grantAdmin();
                else if (row.get("modules") instanceof List<?> modules) {
                    for (Object value : modules) mapper.grantModule(id, str(value));
                    if (row.get("deniedActions") instanceof List<?> actions) {
                        for (Object action : actions) mapper.excludeAction(id, str(action));
                    }
                }
            }
            default -> throw new IllegalArgumentException("不支持的目录数据");
        }
    }

    void delete(String module, String id) {
        switch (module) {
            case "users" -> mapper.deleteUser(id);
            case "organizations" -> mapper.deleteDept(id);
            case "positions" -> mapper.deletePost(id);
            case "roles" -> {
                mapper.clearPermissions(id);
                mapper.deleteRole(id);
            }
            default -> throw new IllegalArgumentException("不支持的目录数据");
        }
    }

    void bind() {
        mapper.linkDepartments();
        mapper.updateAncestors();
        mapper.linkUsers();
        mapper.linkPosts();
        mapper.clearUserPosts();
        mapper.clearUserRoles();
        mapper.bindUserPosts();
        mapper.bindUserRoles();
        mapper.invalidatePermissions();
    }
}
