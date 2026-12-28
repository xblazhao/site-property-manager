package com.property.wuye.service;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import static com.property.wuye.util.RecordValues.str;

/** Filters shared by business record lists and exports. */
public record RecordFilter(String projectId, String status, String month, String keyword, Map<String, String> fields) {
    public static final RecordFilter NONE = new RecordFilter("", "", "", "", Map.of());
    private static final Pattern NUMERIC = Pattern.compile("[-+]?(?:\\d+(?:\\.\\d*)?|\\.\\d+)(?:[eE][-+]?\\d+)?");
    private static final Pattern DATE_BOUND = Pattern.compile("\\d{4}-\\d{2}(?:-\\d{2}(?:[ T]\\d{2}:\\d{2}(?::\\d{2})?)?)?");
    private static final Set<String> TEXT_FIELDS = Set.of("name", "username", "phone", "projectName");

    List<Map<String, Object>> apply(List<Map<String, Object>> rows) {
        String search = str(keyword).trim().toLowerCase(Locale.ROOT);
        return rows.stream()
                .filter(row -> projectId.isBlank() || projectId.equals(value(row, "projectId")))
                .filter(row -> status.isBlank() || status.equals(str(row.get("status"))))
                .filter(row -> month.isBlank() || matchesMonth(value(row, "month"), month))
                .filter(row -> fields.entrySet().stream().allMatch(e -> fieldMatches(row, e.getKey(), e.getValue())))
                .filter(row -> search.isEmpty() || row.values().stream()
                        .anyMatch(item -> str(item).toLowerCase(Locale.ROOT).contains(search)))
                .sorted(sortOrder(str(fields.get("sort"))))
                .toList();
    }

    private static String value(Map<String, Object> row, String field) {
        if (OrganizationAccess.PROJECT.equals(row.get("type")) && !row.containsKey("projectId")) {
            if ("projectId".equals(field)) return str(row.get("id"));
            if ("projectName".equals(field)) return str(row.get("name"));
        }
        String value = str(row.get(field));
        if ("month".equals(field) && value.isBlank()) return BusinessRules.month(row);
        return value;
    }

    private static boolean matchesMonth(String value, String month) {
        if (month.matches("0?[1-9]|1[0-2]")) {
            if (value.matches("\\d{4}-\\d{2}")) value = value.substring(5);
            if (value.matches("\\d{6}")) value = value.substring(4);
            return value.matches("\\d{1,2}") && Integer.parseInt(value) == Integer.parseInt(month);
        }
        return value.replace("-", "").startsWith(month.replace("-", ""));
    }

    static boolean fieldMatches(Map<String, Object> row, String key, String expected) {
        if ("sort".equals(key)) return true;
        int split = key.indexOf('_');
        String op = split > 0 ? key.substring(0, split) : "";
        String field = key.substring(split + 1);
        String actual = value(row, field);
        if ("month".equals(field) && Boolean.TRUE.equals(row.get("annual")) && actual.matches("[0-9]{4}")) {
            if ("from".equals(op) && expected.length() > 4) actual += "-01";
            if ("to".equals(op) && expected.length() > 4) actual += "-12";
        }
        return switch (op) {
            case "eq" -> actual.equals(expected);
            case "like" -> contains(actual, expected);
            case "from", "to" -> inRange(actual, expected, "to".equals(op));
            case "in" -> Arrays.stream(expected.split(",", -1)).map(String::trim).anyMatch(actual::equals);
            default -> TEXT_FIELDS.contains(field) ? contains(actual, expected) : actual.equals(expected);
        };
    }

    private static boolean contains(String value, String part) {
        return value.toLowerCase(Locale.ROOT).contains(part.toLowerCase(Locale.ROOT));
    }

    private static boolean inRange(String actual, String bound, boolean upper) {
        if (actual.isBlank()) return false;
        int comparison;
        if (NUMERIC.matcher(bound).matches()) {
            if (!NUMERIC.matcher(actual).matches()) return false;
            comparison = new BigDecimal(actual).compareTo(new BigDecimal(bound));
        } else {
            // A day or month selected as the upper bound includes the entire final day or month.
            if (DATE_BOUND.matcher(bound).matches()) {
                actual = actual.replace('T', ' ');
                bound = bound.replace('T', ' ');
                if (upper && actual.startsWith(bound)) return true;
            }
            comparison = actual.compareTo(bound);
        }
        return upper ? comparison <= 0 : comparison >= 0;
    }

    static Comparator<Map<String, Object>> sortOrder(String sort) {
        Comparator<Map<String, Object>> newest = Comparator.comparing((Map<String, Object> row) -> str(row.get("createdAt"))).reversed();
        if (!sort.matches("[A-Za-z][A-Za-z0-9]{0,63}:(asc|desc)")) return newest;
        String field = sort.substring(0, sort.indexOf(':'));
        Comparator<Map<String, Object>> order = (a, b) -> compare(value(a, field), value(b, field));
        return (sort.endsWith(":desc") ? order.reversed() : order).thenComparing(newest);
    }

    // Excel imports and JSON forms can store the same column as strings and numbers.
    private static int compare(String left, String right) {
        boolean leftNumber = NUMERIC.matcher(left).matches();
        boolean rightNumber = NUMERIC.matcher(right).matches();
        if (leftNumber != rightNumber) return leftNumber ? -1 : 1;
        if (leftNumber) return new BigDecimal(left).compareTo(new BigDecimal(right));
        return left.compareTo(right);
    }
}
