package com.property.wuye.service;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ReceiptValidationTest {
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
