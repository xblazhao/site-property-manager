package com.ruoyi.web.controller.wuye;

import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.system.mapper.ProcurementEventMapper;
import com.ruoyi.wuye.service.BusinessService;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class NoticeController {
    private final ProcurementEventMapper events;
    private final BusinessService business;

    public NoticeController(ProcurementEventMapper events, BusinessService business) {
        this.events = events;
        this.business = business;
    }

    @GetMapping("/api/wuye/notices")
    @PreAuthorize("@ss.hasPermi('wuye:todo:list')")
    public List<Map<String,Object>> notices(@AuthenticationPrincipal LoginUser login) {
        var result = new ArrayList<Map<String,Object>>();
        for (String module : List.of("purchases","materialPayments","salaryPayments","utilityPayments","wastePayments",
                "miscPayments","attendanceCorrections","leaves","revenueNew","workOrders","inspections","propertyFees")) {
            if (!login.getPermissions().contains("wuye:" + module + ":list")) continue;
            var projects = business.visibleProjects(module, login.getAccount());
            if (projects == null || !projects.isEmpty()) result.addAll(events.latest(module, projects));
        }
        return result.stream().sorted(Comparator.comparing((Map<String,Object> r) -> r.get("createdAt").toString())
                .reversed()).limit(50).toList();
    }
}
