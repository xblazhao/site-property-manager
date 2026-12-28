package com.property.wuye.service;

/** Scope and period used to calculate dashboard metrics. */
public record DashboardFilter(String year, String projectId, String branch, String mode, String scope,
                              String fromMonth, String toMonth) {
    public DashboardFilter(String year, String projectId, String branch, String mode, String scope) {
        this(year, projectId, branch, mode, scope, "", "");
    }

    public DashboardFilter {
        if (fromMonth.isBlank()) fromMonth = year + "-01";
        if (toMonth.isBlank()) toMonth = year + "-12";
        if (!validMonth(fromMonth) || !validMonth(toMonth)) {
            throw new IllegalArgumentException("看板月份格式应为 YYYY-MM");
        }
        if (fromMonth.compareTo(toMonth) > 0) throw new IllegalArgumentException("开始时间不能晚于结束时间");
    }

    private static boolean validMonth(String text) {
        return text.matches("[0-9]{4}-(0[1-9]|1[0-2])");
    }

    boolean includes(String month) {
        if (month.matches("[0-9]{4}")) {
            return (month + "-01").compareTo(fromMonth) >= 0 && (month + "-12").compareTo(toMonth) <= 0;
        }
        return month.compareTo(fromMonth) >= 0 && month.compareTo(toMonth) <= 0 && validMonth(month);
    }
}
