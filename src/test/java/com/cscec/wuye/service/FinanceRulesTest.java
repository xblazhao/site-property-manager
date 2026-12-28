package com.cscec.wuye.service;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class FinanceRulesTest {
    @Test
    void tenderLedgerUsesMonthlyFiguresAndNotTheLegacyBudgetDifference() {
        var entries = List.of(Map.of("income", 1000, "laborCost", 200, "otherCost", 80, "net", 720,
                        "coefficient", 0.5, "profit", 360),
                Map.of("income", "50.91", "laborCost", 60, "otherCost", 0, "net", -9.09,
                        "coefficient", "0.50", "profit", -4.55));
        var row = new HashMap<String, Object>(Map.of("entries", entries, "estimatedSaving", 0));
        FinanceRules.describe("tenders", row);
        assertEquals(1050.91, row.get("income"));
        assertEquals(260.0, row.get("laborCost"));
        assertEquals(80.0, row.get("otherCost"));
        assertEquals(710.91, row.get("estimatedSaving"));
        assertEquals(0.5, row.get("coefficient"));
        assertEquals(355.45, row.get("profit"));
        assertSame(entries, row.get("entries"));
    }

    @Test
    void tenderLedgerDoesNotInventAMixedCoefficientOrReplaceLegacyAmounts() {
        var row = new HashMap<String, Object>(Map.of("entries", List.of(
                Map.of("coefficient", 0.5), Map.of("coefficient", 0.4))));
        FinanceRules.describe("tenders", row);
        assertFalse(row.containsKey("coefficient"));
        assertFalse(row.containsKey("estimatedSaving"));
        var legacy = new HashMap<String, Object>(Map.of("budget", 320, "bidAmount", 290));
        BusinessRules.calculate(null, "tenders", legacy);
        FinanceRules.describe("tenders", legacy);
        assertEquals(30.0, legacy.get("estimatedSaving"));
    }

    @Test
    void cashRegistersCalculateEachAverageAndTheCombinedLegacyAmounts() {
        var row = new HashMap<String, Object>(Map.of("canteenIncome", "60.04", "canteenCount", 3,
                "marketIncome", 9.99, "marketCount", 2, "stock", 400, "income", 9999, "transactions", 30));
        BusinessRules.calculate(null, "cashierRecords", row);
        assertEquals(20.01, row.get("canteenAverage"));
        assertEquals(5.0, row.get("marketAverage"));
        assertEquals(70.03, row.get("income"));
        assertEquals(5L, row.get("transactions"));
        assertEquals(14.01, row.get("averageSpend"));
        assertEquals(400, row.get("stock"));
        row.put("marketCount", 0);
        BusinessRules.calculate(null, "cashierRecords", row);
        assertEquals(0.0, row.get("marketAverage"));
    }

    @Test
    void completionReportSharesNetProfitAndAllocatesAnyRoundingRemainder() {
        var row = new HashMap<String, Object>(Map.of("canteenIncome", 500, "marketIncome", 250,
                "cashIncome", "20.50", "interest", 2.51, "canteenStock", 15, "marketStock", 5, "companyRatio", 50));
        row.putAll(Map.of("canteenExpense", 250, "marketExpense", 100, "laborCost", 60, "utilityCost", 35,
                "wasteCost", 4, "miscCost", 20, "deduction", 1, "profit", 9999));
        BusinessRules.calculate(null, "profitDistributions", row);
        assertEquals(773.01, row.get("income"));
        assertEquals(470.0, row.get("cost"));
        assertEquals(323.01, row.get("profit"));
        assertEquals(161.51, row.get("distributionAmount"));
        assertEquals(161.50, row.get("propertyAmount"));
    }

    @Test
    void legacyReceiptsAndProfitRowsRetainTheirAggregateFields() {
        var receipt = new HashMap<String, Object>(Map.of("businessType", "超市", "income", 55, "transactions", 2));
        BusinessRules.calculate(null, "cashierRecords", receipt);
        FinanceRules.describe("cashierRecords", receipt);
        assertEquals(55, receipt.get("income"));
        assertEquals(2, receipt.get("marketCount"));
        assertEquals(27.5, receipt.get("marketAverage"));
        var profit = new HashMap<String, Object>(Map.of("income", 100, "cost", 55, "profit", 48, "companyRatio", 40));
        profit.put("canteenIncome", null);
        BusinessRules.calculate(null, "profitDistributions", profit);
        assertEquals(100, profit.get("income"));
        assertEquals(48, profit.get("profit"));
        assertEquals(19.2, profit.get("distributionAmount"));
        assertEquals(28.8, profit.get("propertyAmount"));
    }

    @Test
    void includesOpeningAndClosingInventoryWhenSharingProfit() {
        var row = new HashMap<String, Object>(Map.of("canteenIncome", 120, "marketIncome", 60, "cashIncome", 10,
                "canteenExpense", 30, "marketExpense", 30, "miscCost", 10, "canteenOpening", 15,
                "marketStock", 5, "companyRatio", 30, "profit", 400));
        FinanceRules.calculate(null, "revenueNew", row);
        assertEquals(190.0, row.get("income"));
        assertEquals(70.0, row.get("expense"));
        assertEquals(110.0, row.get("profit"));
        assertEquals(33.0, row.get("distributionAmount"));
        assertEquals(75.0, row.get("canteenMargin"));
        assertEquals(50.0, row.get("marketMargin"));
    }

    @Test
    void approvedStatementUsesNetDistributionWithoutSubtractingPaymentsTwice() {
        var data = DashboardReport.calculate(module -> switch (module) {
            case "organizations" -> List.of(Map.of("id","p","type","项目","name","P"));
            case "revenueNew" -> List.of(Map.of("projectId","p","month","2026-11","status","已审批",
                    "canteenIncome",120,"income",120,"distributionAmount",30));
            case "materialPayments" -> List.of(Map.of("projectId","p","month","2026-11","status","已审批","amount",35));
            default -> List.of();
        }, new DashboardFilter("2026","p","","","project"), null);
        assertEquals(30.0, data.get("propertySaving"));
        assertEquals(30.0, data.get("total"));
        assertEquals(35.0, data.get("materialPaid"));
    }

    @Test
    void totalsOldFeesAndManagementSavingsWithoutDuplicatingThem() {
        var row = new HashMap<String, Object>(Map.of("projectId", "p", "month", "2026-12", "status", "已审批",
                "managementSaving", 20, "utilitiesDue", 100, "utilitiesFee", 80, "temporaryDue", 60, "temporaryFee", 60));
        FinanceRules.calculate(null, "revenueOld", row);
        assertEquals(20.0, row.get("utilitiesArrears"));
        assertEquals(160.0, row.get("income"));
        assertEquals(140.0, row.get("subtotalFee"));
        var report = DashboardReport.calculate(module -> switch (module) {
            case "organizations" -> List.of(Map.of("id", "p", "type", "项目", "name", "P"));
            case "revenueOld" -> List.of(row);
            default -> List.of();
        }, new DashboardFilter("2026", "p", "", "", "project"), null);
        assertEquals(160.0, report.get("propertySaving"));
    }

    @Test
    void checksEachSubcontractChargeAndSeparatesEstimatesFromActualCharges() {
        var row = new HashMap<String, Object>(Map.of("waterPlanned", 10, "waterDue", 8, "waterReceived", 6,
                "temporaryDue", 20, "temporaryReceived", 10, "status", "草稿", "approvalStatus", "未提交"));
        FinanceRules.calculate(null, "subcontractFees", row);
        assertEquals(10.0, row.get("plannedAmount"));
        assertEquals(28.0, row.get("payableAmount"));
        assertEquals(16.0, row.get("receivedAmount"));
        assertEquals(12.0, row.get("arrears"));
        assertFalse(FinanceRules.included("subcontractFees", row));
        row.put("waterReceived", 9);
        assertThrows(IllegalArgumentException.class, () -> FinanceRules.calculate(null, "subcontractFees", row));
    }

    @Test
    void derivesSavingsRatesAndContractAllocations() {
        var row = new HashMap<String, Object>(Map.of("compareSaving", 60, "transferSaving", 10, "layoutSaving", 30, "managerSaving", 20));
        FinanceRules.saving(row, true, 1000);
        assertEquals(10.0, row.get("savingRate"));
        FinanceRules.saving(row, false, 1000);
        assertEquals(11.0, row.get("savingRate"));
        var contract = new HashMap<String, Object>(Map.of("startDate", "2026-04-01", "endDate", "2026-04-30",
                "contractAmount", 3000, "laborCost", 300, "profitRatio", 5));
        FinanceRules.calculate(null, "propertyContracts", contract);
        assertEquals(30L, contract.get("days"));
        assertEquals(100.0, contract.get("allocatedContract"));
        assertEquals(10.0, contract.get("allocatedLabor"));
        assertEquals(5.0, contract.get("allocatedProfit"));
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
