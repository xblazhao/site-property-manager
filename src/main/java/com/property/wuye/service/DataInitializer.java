package com.property.wuye.service;

import com.property.wuye.config.AppConfig;
import com.property.wuye.dao.BusinessRecordDao;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static com.property.wuye.util.RecordValues.str;

/** Initializes only a database containing no records beyond the original Flyway seed rows. */
final class DataInitializer {
    private static final String SEED_TIMESTAMP = "2026-11-20 09:00:00";
    private static final Map<String, String> MIGRATION_USERNAMES = Map.of(
            "U003", "zhaohao", "U004", "heguo", "U005", "liuxiang", "U006", "wangmin", "U007", "supplier");
    private DataInitializer() {}

    static Map<String, List<Map<String, Object>>> load(BusinessRecordDao database, AppConfig config, Path directory)
            throws IOException {
        Map<String, List<Map<String, Object>>> tables = database.load();
        if (database.hasInitializationMarker() || !containsOnlyMigrationRows(tables)) return tables;

        boolean demo = config.getBoolean("app.initializeDemo");
        Path legacyFile = directory.resolve("wuye-data.bin");
        if (Files.isRegularFile(legacyFile)) {
            throw new IllegalStateException("检测到旧版数据文件，请先在隔离环境完成旧版迁移，或移走文件再初始化新库");
        }
        String password = config.get("app.bootstrapAdminPassword");
        try {
            PasswordHasher.validate(password);
        } catch (IllegalArgumentException invalid) {
            throw new IllegalStateException("首次初始化需设置 15 至 128 位 APP_BOOTSTRAP_ADMIN_PASSWORD");
        }
        // These rows are the exact V2 fixtures, and only on a verified, uninitialized database.
        tables.remove("qualityProjects");
        tables.remove("users");
        if (demo) SeedData.seed(tables);
        Map<String, Object> admin = new LinkedHashMap<>(Map.of(
                "id", "U001", "username", "manager", "role", "ADMIN", "name", "管理员",
                "position", "系统管理员", "projectId", "", "status", "启用",
                "passwordHash", PasswordHasher.hash(password)));
        SeedData.add(tables, "users", admin);
        SeedData.seedRoles(tables);
        SeedData.seedCompanyRoles(tables);
        database.persist(tables, connection -> database.recordInitialization(connection, null, 0, "初始化管理员及系统角色"));
        return tables;
    }

    static boolean containsOnlyMigrationRows(Map<String, List<Map<String, Object>>> tables) {
        return tables.entrySet().stream().allMatch(entry -> entry.getValue().stream()
                .allMatch(row -> isMigrationRow(entry.getKey(), row)));
    }

    private static boolean isMigrationRow(String module, Map<String, Object> row) {
        if (!SEED_TIMESTAMP.equals(str(row.get("updatedAt")))) return false;
        String id = str(row.get("id"));
        if ("qualityProjects".equals(module)) return id.matches("QP00[1-9]|QP01[0-2]");
        return "users".equals(module) && str(row.get("username")).equals(MIGRATION_USERNAMES.get(id))
                && "USER".equals(str(row.get("role"))) && "P001".equals(str(row.get("projectId")))
                && "启用".equals(str(row.get("status"))) && PasswordHasher.matches("123456", str(row.get("passwordHash")));
    }
}
