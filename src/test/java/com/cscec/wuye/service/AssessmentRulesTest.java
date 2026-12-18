package com.cscec.wuye.service;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AssessmentRulesTest {
    @Test
    void requiredAttachmentsAndAssessmentPeriodsAreEnforcedAtSubmission() {
        assertThrows(IllegalStateException.class, () -> BusinessRules.validateSubmit("staffAssessments", Map.of("items", List.of())));
        assertThrows(IllegalStateException.class, () -> BusinessRules.validateSubmit("qualityChecks", Map.of()));
        assertThrows(IllegalStateException.class, () -> BusinessRules.validateSubmit("unitAssessments",
                Map.of("period", "2026-01", "scoreDate", "2026-02-01")));
        assertThrows(IllegalStateException.class, () -> BusinessRules.validateSubmit("ciAssessments",
                Map.of("period", "2026-Q1", "scoreDate", "2026-04-01")));
        BusinessRules.validateSubmit("ciAssessments", Map.of("period", "2026-Q1", "scoreDate", "2026-03-31"));
    }

    @Test
    void invalidReceiptDoesNotMutateAnyEarlierLine() {
        Map<String, Object> row = new LinkedHashMap<>();
        BusinessRules.calculatePurchaseItems(row, List.of(Map.of("materialName", "白菜", "quantity", 5, "price", 2),
                Map.of("materialName", "萝卜", "quantity", 8, "price", 1)));
        assertThrows(IllegalArgumentException.class, () -> BusinessRules.receiveItems(row,
                List.of(Map.of("actualQuantity", 3), Map.of("actualQuantity", -1))));
        assertEquals(18.0, BusinessRules.receiveItems(row, List.of()));
    }
}
