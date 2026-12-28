package com.property.wuye.service;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class FinanceRulesTest {
    @Test
    void includesOpeningAndClosingInventoryWhenSharingProfit() {
        var row = new HashMap<String, Object>(Map.of("canteenIncome", 120, "marketIncome", 60, "cashIncome", 10,
                "canteenExpense", 30, "marketExpense", 30, "miscCost", 10, "canteenOpening", 15,
                "marketStock", 5, "companyRatio", 30, "profit", 400));
        FinanceRules.calculateRevenue(row);
        assertEquals(190.0, row.get("income"));
        assertEquals(70.0, row.get("expense"));
        assertEquals(110.0, row.get("profit"));
        assertEquals(33.0, row.get("distributionAmount"));
        assertEquals(75.0, row.get("canteenMargin"));
        assertEquals(50.0, row.get("marketMargin"));
    }

    @Test
    void splitsMixedPaymentsInSettlementOrderUsingUnpaidAmounts() {
        var payment = Map.<String, Object>of("purchaseIds", List.of("a","b"), "amount", 100);
        var purchases = Map.of("a", Map.<String, Object>of("category", "食堂", "actualAmount", 50, "paidAmount", 10),
                "b", Map.<String, Object>of("actualAmount", 80, "items", List.of(
                        Map.of("category", "食堂", "actualAmount", 20), Map.of("category", "超市", "actualAmount", 60))));
        var portions = FinanceRules.splitPayment(payment, purchases, true);
        assertEquals(45.0, portions.get("market"));
        assertEquals(55.0, portions.get("canteen"));
    }
}
