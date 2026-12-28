package com.property.wuye.service;

import org.junit.jupiter.api.Test;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DataInitializerTest {
    private static final String MIGRATION_TIMESTAMP = "2026-11-20 09:00:00";

    @Test
    void recognizesOnlyUnmodifiedOriginalMigrationRows() throws Exception {
        String migrationHash = HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-256").digest("123456".getBytes(StandardCharsets.UTF_8)));
        Map<String, Object> qualityRow = Map.of("id", "QP010", "updatedAt", MIGRATION_TIMESTAMP);
        Map<String, Object> userRow = Map.of("id", "U003", "username", "zhaohao", "role", "USER",
                "projectId", "P001", "status", "启用", "updatedAt", MIGRATION_TIMESTAMP, "passwordHash", migrationHash);

        assertTrue(DataInitializer.containsOnlyMigrationRows(Map.of(
                "qualityProjects", List.of(qualityRow), "users", List.of(userRow))));
        assertFalse(DataInitializer.containsOnlyMigrationRows(Map.of(
                "qualityProjects", List.of(Map.of("id", "QP010", "updatedAt", "2026-11-21 09:00:00")))));
        assertFalse(DataInitializer.containsOnlyMigrationRows(Map.of(
                "organizations", List.of(Map.of("id", "P001", "updatedAt", MIGRATION_TIMESTAMP)))));
    }
}
