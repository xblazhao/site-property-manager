package com.ruoyi.web.controller.wuye;

import com.ruoyi.common.annotation.Log;
import com.ruoyi.common.enums.BusinessType;
import com.ruoyi.wuye.service.BusinessService;
import com.ruoyi.common.core.domain.model.LoginUser;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import static com.ruoyi.wuye.util.RecordValues.str;

@RestController
@RequestMapping("/api")
public class WorkflowController extends com.ruoyi.common.core.controller.BaseController {
    private final BusinessService service;

    public WorkflowController(BusinessService service) {
        this.service = service;
    }

    @GetMapping({"/todos","/wuye/todos"})
    @PreAuthorize("@ss.hasPermi('wuye:todo:list')")
    public List<Map<String, Object>> todos(@AuthenticationPrincipal LoginUser login,
                                            @RequestParam(defaultValue = "todo") String box) throws IOException {
        var tasks = service.todos(login.getAccount(), box);
        for (var task : tasks) {
            if (!login.getPermissions().contains("wuye:" + task.get("module") + ":approve")) task.put("canApprove", false);
        }
        return tasks;
    }

    @GetMapping({"/workflow-detail","/wuye/workflow-detail"})
    @PreAuthorize("@ss.hasPermi('wuye:' + #module + ':list')")
    public Map<String, Object> detail(@AuthenticationPrincipal LoginUser login, @RequestParam String module,
                                      @RequestParam String recordId, @RequestParam(required = false) String approvalId) throws IOException {
        return service.workflowDetail(module, recordId, approvalId, login.getAccount());
    }

    @GetMapping({"/workflow-definitions","/wuye/workflow-definitions"})
    @PreAuthorize("@ss.hasPermi(#module.isBlank() ? 'wuye:workflowFlow:list' : 'wuye:' + #module + ':list')")
    public List<Map<String, Object>> definitions(@AuthenticationPrincipal LoginUser login,
                                                 @RequestParam(defaultValue = "") String module) throws IOException {
        return module.isBlank() ? service.workflowDefinitions(login.getAccount())
                : service.workflowPreview(module.trim(), login.getAccount());
    }

    @PostMapping({"/workflow-definitions","/wuye/workflow-definitions"})
    @PreAuthorize("@ss.hasPermi('wuye:workflowFlow:edit')")
    @Log(title = "保存流程", businessType = BusinessType.UPDATE)
    public Map<String, Object> save(@AuthenticationPrincipal LoginUser login,
                                    @RequestBody Map<String, Object> body) throws IOException {
        return service.saveWorkflow(body, login.getAccount());
    }

    @PostMapping({"/workflow-definitions/{id}/publish","/wuye/workflow-definitions/{id}/publish"})
    @PreAuthorize("@ss.hasPermi('wuye:workflowFlow:publish')")
    @Log(title = "发布流程", businessType = BusinessType.UPDATE)
    public Map<String, Object> publish(@AuthenticationPrincipal LoginUser login, @PathVariable String id) throws IOException {
        return service.publishWorkflow(id, login.getAccount());
    }

    @DeleteMapping({"/workflow-definitions/{id}","/wuye/workflow-definitions/{id}"})
    @PreAuthorize("@ss.hasPermi('wuye:workflowFlow:remove')")
    @Log(title = "删除", businessType = BusinessType.DELETE)
    public Map<String, String> delete(@AuthenticationPrincipal LoginUser login, @PathVariable String id) throws IOException {
        service.deleteWorkflow(id, login.getAccount());
        return Map.of("message", "删除成功");
    }

    @PostMapping({"/approvals/{id}","/wuye/approvals/{id}"})
    @PreAuthorize("@ss.hasPermi('wuye:todo:approve') and @ss.hasPermi(@businessService.approvalPermission(#id))")
    @Log(title = "流程审批", businessType = BusinessType.UPDATE)
    public Map<String, Object> approve(@AuthenticationPrincipal LoginUser login, @PathVariable String id,
                                       @RequestBody Map<String, Object> body) throws IOException {
        return service.approve(id, str(body.get("action")), str(body.get("comment")), login.getAccount());
    }
}
