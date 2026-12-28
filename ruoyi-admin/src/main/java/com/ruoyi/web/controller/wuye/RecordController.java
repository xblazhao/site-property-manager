package com.ruoyi.web.controller.wuye;

import com.ruoyi.common.annotation.Log;
import com.ruoyi.common.enums.BusinessType;
import com.ruoyi.wuye.service.BusinessService;
import com.ruoyi.wuye.service.DashboardFilter;
import com.ruoyi.wuye.service.RecordFilter;
import com.ruoyi.common.core.domain.model.LoginUser;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Year;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import static com.ruoyi.wuye.util.RecordValues.now;
import static com.ruoyi.wuye.util.RecordValues.str;

/** Preserve the existing ledger/export contracts while enforcing RuoYi and project scope checks. */
@RestController
@RequestMapping("/api")
public class RecordController extends com.ruoyi.common.core.controller.BaseController {
    private static final int DEFAULT_PAGE_SIZE = 20;
    private static final int MAX_PAGE_SIZE = 10_000;
    private final BusinessService businessService;
    private final com.ruoyi.system.mapper.SysOperLogMapper logs;
    private final com.ruoyi.system.mapper.SysMenuMapper menus;

    public RecordController(BusinessService businessService, com.ruoyi.system.mapper.SysOperLogMapper logs, com.ruoyi.system.mapper.SysMenuMapper menus) {
        this.menus = menus;
        this.logs = logs;
        this.businessService = businessService;
    }

    @GetMapping("/monitor/{kind:operlog|logininfor}/list")
    @PreAuthorize("@ss.hasPermi('wuye:logs:list')")
    public com.ruoyi.common.core.page.TableDataInfo logs(@PathVariable String kind, @RequestParam(defaultValue = "1") int pageNum,
                                                         @RequestParam(defaultValue = "20") int pageSize) {
        boolean login = "logininfor".equals(kind);
        int size = Math.max(1, Math.min(100, pageSize));
        int offset = (int) Math.min(Integer.MAX_VALUE, Math.max(0L, ((long)pageNum - 1) * size));
        var result = new com.ruoyi.common.core.page.TableDataInfo(
                login ? logs.selectLoginLogList(offset, size) : logs.selectOperLogList(offset, size),
                login ? logs.countLoginLog() : logs.countOperLog());
        result.setCode(200);
        result.setMsg("查询成功");
        return result;
    }

    @GetMapping("/health")
    public Map<String, Object> health() throws IOException {
        var result = new LinkedHashMap<>(businessService.databaseHealth());
        result.put("status", "ok");
        result.put("time", now());
        return result;
    }

    @GetMapping({"/bootstrap","/wuye/bootstrap"})
    public Map<String, Object> bootstrap(@AuthenticationPrincipal LoginUser login) throws IOException {
        var data = businessService.bootstrap(login.getAccount());
        if (login.getPermissions().contains("wuye:search:list")) {
            var enabled = new java.util.TreeSet<>(businessService.permissions(login.getAccount()));
            enabled.add("search");
            data.put("allowedModules", enabled);
        }
        if (login.getPermissions().contains("wuye:permissionSettings:edit")) {
            data.put("actionDirectory", menus.selectActions());
        }
        return data;
    }

    @GetMapping({"/dashboard","/wuye/dashboard"})
    @PreAuthorize("@ss.hasPermi('wuye:propertyDashboard:list')")
    public Map<String, Object> dashboard(@AuthenticationPrincipal LoginUser login,
                                         @RequestParam Map<String, String> parameters) throws IOException {
        DashboardFilter filter = new DashboardFilter(parameters.getOrDefault("year", Year.now().toString()),
                parameters.getOrDefault("projectId", ""), parameters.getOrDefault("branch", ""),
                parameters.getOrDefault("mode", ""), parameters.getOrDefault("scope", ""),
                parameters.getOrDefault("fromMonth", ""), parameters.getOrDefault("toMonth", ""));
        return businessService.dashboard(login.getAccount(), filter);
    }

    @GetMapping("/wuye/{module}/list")
    @PreAuthorize("@ss.hasPermi('wuye:' + #module + ':list')")
    public com.ruoyi.common.core.page.TableDataInfo list(@AuthenticationPrincipal LoginUser login,
            @PathVariable String module, @RequestParam Map<String,String> q) throws IOException {
        var result = records(login, module, q);
        var page = getDataTable((List<?>)result.get("records"), (Integer)result.get("total"));
        page.setTotals(result.get("totals"));
        return page;
    }

    @GetMapping("/records")
    @PreAuthorize("@ss.hasPermi('wuye:' + #module + ':list')")
    public Map<String, Object> records(@AuthenticationPrincipal LoginUser login, @RequestParam String module,
                                       @RequestParam Map<String, String> q) throws IOException {
        var user = login.getAccount();
        if ("1".equals(q.get("export"))) {
            if (!login.getPermissions().contains("wuye:" + module + ":export")) throw new SecurityException("没有导出权限");
            businessService.requireExport(user, module, q.getOrDefault("projectId", ""));
        }
        List<Map<String, Object>> all = businessService.list(module, user, recordFilter(q));
        int page = positiveInt(q.getOrDefault("pageNum", q.get("page")), 1);
        int size = Math.min(MAX_PAGE_SIZE, positiveInt(q.getOrDefault("pageSize", q.get("size")), DEFAULT_PAGE_SIZE));
        int from = (int) Math.min(all.size(), (long) (page - 1) * size);
        int to = (int) Math.min(all.size(), (long) from + size);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("records", new ArrayList<>(all.subList(from, to)));
        result.put("total", all.size());
        result.put("page", page);
        result.put("size", size);
        // 合计行：sum=amount,actualAmount 对全部筛选结果求和。
        String sum = q.getOrDefault("sum", "").trim();
        if (!sum.isEmpty()) {
            Map<String, Object> totals = new LinkedHashMap<>();
            for (String field : sum.split(",")) {
                if (!field.matches("[A-Za-z][A-Za-z0-9]{0,63}")) continue;
                java.math.BigDecimal total = java.math.BigDecimal.ZERO;
                for (Map<String, Object> row : all) {
                    try {
                        String value = str(row.get(field));
                        if (value.matches("-?[0-9]{1,18}([.][0-9]{1,10})?")) total = total.add(new java.math.BigDecimal(value));
                    } catch (NumberFormatException ignored) {
                        // Non-numeric values are not part of the total.
                    }
                }
                totals.put(field, total.setScale(2, java.math.RoundingMode.HALF_UP).doubleValue());
            }
            result.put("totals", totals);
        }
        return result;
    }

    @PostMapping({"/records/{module}/new", "/wuye/{module}"})
    @PreAuthorize("@ss.hasPermi('wuye:' + #module + ':add')")
    @Log(title = "新增", businessType = BusinessType.INSERT)
    public Map<String, Object> create(@AuthenticationPrincipal LoginUser login, @PathVariable String module,
                                      @RequestBody Map<String, Object> body) throws IOException {
        businessService.requireAction(login.getAccount(), module, "add", null, str(body.get("projectId")));
        return businessService.create(module, body, login.getAccount());
    }

    @PutMapping({"/records/{module}/{id}", "/wuye/{module}/{id}"})
    @PreAuthorize("@ss.hasPermi('wuye:' + #module + ':edit')")
    @Log(title = "编辑", businessType = BusinessType.UPDATE)
    public Map<String, Object> update(@AuthenticationPrincipal LoginUser login, @PathVariable String module,
                                      @PathVariable String id, @RequestBody Map<String, Object> body) throws IOException {
        businessService.requireAction(login.getAccount(), module, "edit", id, "");
        return businessService.update(module, id, body, login.getAccount());
    }

    @DeleteMapping({"/records/{module}/{id}", "/wuye/{module}/{id}"})
    @PreAuthorize("@ss.hasPermi('wuye:' + #module + ':remove')")
    @Log(title = "删除", businessType = BusinessType.DELETE)
    public Map<String, String> delete(@AuthenticationPrincipal LoginUser login, @PathVariable String module,
                                      @PathVariable String id) throws IOException {
        businessService.delete(module, id, login.getAccount());
        return Map.of("message", "删除成功");
    }

    @PostMapping({"/records/{module}/{id}/submit", "/wuye/{module}/{id}/submit"})
    @PreAuthorize("@ss.hasPermi('wuye:' + #module + ':submit')")
    @Log(title = "提交审批", businessType = BusinessType.UPDATE)
    public Map<String, Object> submit(@AuthenticationPrincipal LoginUser login, @PathVariable String module,
                                      @PathVariable String id) throws IOException {
        businessService.requireAction(login.getAccount(), module, "submit", id, "");
        return businessService.submit(module, id, login.getAccount());
    }

    @PostMapping({"/records/propertyFees/{id}/collect", "/wuye/propertyFees/{id}/collect"})
    @PreAuthorize("@ss.hasPermi('wuye:propertyFees:collect')")
    @Log(title = "登记收款", businessType = BusinessType.UPDATE)
    public Map<String, Object> collect(@AuthenticationPrincipal LoginUser login, @PathVariable String id,
                                       @RequestBody Map<String, Object> body) throws IOException {
        businessService.requireAction(login.getAccount(), "propertyFees", "collect", id, "");
        return businessService.collect(id, body, login.getAccount());
    }

    @PostMapping({"/records/purchases/{id}/receive", "/wuye/purchases/{id}/receive"})
    @PreAuthorize("@ss.hasPermi('wuye:purchases:receive')")
    @Log(title = "验收入库", businessType = BusinessType.UPDATE)
    public Map<String, Object> receive(@AuthenticationPrincipal LoginUser login, @PathVariable String id,
                                       @RequestBody Map<String, Object> body) throws IOException {
        businessService.requireAction(login.getAccount(), "purchases", "receive", id, "");
        return businessService.receive(id, body, login.getAccount());
    }

    @PostMapping({"/records/{module}/{id}/voucher", "/wuye/{module}/{id}/voucher"})
    @PreAuthorize("@ss.hasPermi('wuye:' + #module + ':voucher')")
    @Log(title = "上传凭证", businessType = BusinessType.UPDATE)
    public Map<String, Object> voucher(@AuthenticationPrincipal LoginUser login, @PathVariable String module,
                                       @PathVariable String id, @RequestBody Map<String, Object> body) throws IOException {
        businessService.requireAction(login.getAccount(), module, "voucher", id, "");
        return businessService.uploadVoucher(module, id, body, login.getAccount());
    }

    @GetMapping({"/export","/wuye/export"})
    @PreAuthorize("@ss.hasPermi('wuye:' + #module + ':export')")
    @Log(title = "导出", businessType = BusinessType.EXPORT)
    public ResponseEntity<byte[]> export(@AuthenticationPrincipal LoginUser login, @RequestParam String module,
                                          @RequestParam Map<String, String> filters) throws IOException {
        var user = login.getAccount();
        if (("users".equals(module) || "positions".equals(module)) && !"ADMIN".equals(user.get("role"))) {
            throw new SecurityException("团队账号与岗位名册仅限系统管理员导出");
        }
        businessService.requireExport(user, module, filters.getOrDefault("projectId", ""));
        List<Map<String, Object>> rows = businessService.list(module, user, recordFilter(filters));
        List<String> columns = rows.isEmpty() ? List.of("id") : rows.stream().flatMap(row -> row.keySet().stream()).distinct().toList();
        StringBuilder csv = new StringBuilder("\uFEFF");
        csv.append(String.join(",", columns.stream().map(RecordController::csv).toList())).append("\r\n");
        for (Map<String, Object> row : rows) {
            List<String> values = new ArrayList<>();
            for (String column : columns) values.add(csv(str(row.get(column))));
            csv.append(String.join(",", values)).append("\r\n");
        }
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_TYPE, "text/csv; charset=UTF-8")
                .header(HttpHeaders.CONTENT_DISPOSITION, downloadName(module + ".csv"))
                .body(csv.toString().getBytes(StandardCharsets.UTF_8));
    }

    @GetMapping({"/file","/wuye/file"})
    @PreAuthorize("@ss.hasPermi('wuye:' + #module + ':list')")
    @Log(title = "下载附件", businessType = BusinessType.EXPORT)
    public ResponseEntity<FileSystemResource> file(@AuthenticationPrincipal LoginUser login,
            @RequestParam(defaultValue = "library") String module, @RequestParam String id,
            @RequestParam(defaultValue = "file") String kind, @RequestParam(required = false) String orderId) {
        var file = "materialPayments".equals(module) && orderId != null
                ? businessService.receiptFile(id, orderId, kind, login.getAccount())
                : businessService.file(module, id, kind, login.getAccount());
        var path = businessService.uploadedFile(str(file.get("filePath")));
        if (!Files.isRegularFile(path)) throw new NoSuchElementException("附件文件不存在");
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_TYPE, "application/octet-stream")
                .header(HttpHeaders.CONTENT_DISPOSITION, downloadName(str(file.get("fileName"))))
                .body(new FileSystemResource(path));
    }

    private static String downloadName(String value) {
        return "attachment; filename*=UTF-8''" + URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private static int positiveInt(String value, int fallback) {
        try {
            return Math.max(1, Integer.parseInt(value));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static RecordFilter recordFilter(Map<String, String> parameters) {
        Map<String, String> fields = new LinkedHashMap<>();
        for (String key : List.of("type", "parentId", "name", "username", "phone", "organizationType", "organizationId",
                "roleId", "userId", "branch", "branchId", "projectName", "period")) {
            String value = parameters.getOrDefault(key, "").trim();
            if (!value.isEmpty()) fields.put(key, value);
        }
        // Generic list filters: eq_<field>, like_<field>, from_<field>, to_<field>, in_<field> (comma separated) and sort.
        parameters.forEach((key, raw) -> {
            String value = raw == null ? "" : raw.trim();
            if (value.isEmpty()) return;
            if (key.matches("(eq|like|from|to|in)_[A-Za-z][A-Za-z0-9]{0,63}") || "sort".equals(key)) fields.put(key, value);
        });
        return new RecordFilter(parameters.getOrDefault("projectId", ""), parameters.getOrDefault("status", ""),
                parameters.getOrDefault("month", ""), parameters.getOrDefault("keyword", ""), fields);
    }

    static String csv(String value) {
        String trimmed = value.stripLeading();
        if (!trimmed.isEmpty() && "=+-@".indexOf(trimmed.charAt(0)) >= 0 && !trimmed.matches("-[0-9]+([.][0-9]+)?")) {
            value = "'" + value;
        }
        return '"' + value.replace("\"", "\"\"").replace("\r", " ").replace("\n", " ") + '"';
    }
}
