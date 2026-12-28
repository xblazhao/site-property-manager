package com.ruoyi.web.controller.wuye;

import com.ruoyi.common.annotation.Log;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.search.ElasticIndex;
import com.ruoyi.wuye.service.BusinessService;
import com.ruoyi.wuye.service.RecordFilter;
import com.ruoyi.wuye.service.SearchDocument;
import java.io.IOException;
import java.util.*;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/wuye/search")
@PreAuthorize("@ss.hasPermi('wuye:search:list')")
public class SearchController {
    private final BusinessService business;
    private final ElasticIndex elastic;

    public SearchController(BusinessService business, ObjectProvider<ElasticIndex> elastic) {
        this.business = business;
        this.elastic = elastic.getIfAvailable();
    }

    @GetMapping
    public Map<String,Object> search(@AuthenticationPrincipal LoginUser login,
            @RequestParam(defaultValue="") String keyword, @RequestParam(defaultValue="") String module,
            @RequestParam(defaultValue="") String projectId, @RequestParam(defaultValue="") String month,
            @RequestParam(defaultValue="") String status, @RequestParam(defaultValue="1") int pageNum,
            @RequestParam(defaultValue="20") int pageSize) {
        String query = keyword.trim();
        if (query.length()>80 || query.split("\\s+").length>10 || status.length()>32
                || !month.isBlank() && !month.matches("[0-9]{4}-(0[1-9]|1[0-2])")) {
            throw new IllegalArgumentException("请缩短关键词或检查筛选条件");
        }
        var scopes = new TreeMap<String,Set<String>>();
        for (String key : SearchDocument.modules()) {
            if (!login.getPermissions().contains("wuye:"+key+":list") || !module.isEmpty() && !module.equals(key)) continue;
            var projects = business.visibleProjects(key,login.getAccount());
            if (projects != null && Set.of("library","materialSuppliers").contains(key)) projects.add("");
            scopes.put(key,projects);
        }
        if (!module.isEmpty() && !scopes.containsKey(module)) throw new SecurityException("无权搜索此模块");
        ElasticIndex.Candidates candidates = null;
        if (elastic != null) {
            try {
                candidates = elastic.find(scopes,query,projectId,month,status);
            } catch (IOException unavailable) {
                // Fall back to the same authorized fields until all queued changes are searchable.
            }
        }
        var hits = new ArrayList<SearchDocument>();
        for (String key : scopes.keySet()) {
            var ids = candidates == null ? null : candidates.records().getOrDefault(key,Set.of());
            if (ids != null && ids.isEmpty()) continue;
            for (var row : business.searchRows(key,login.getAccount(),ids)) {
                if (!projectId.isBlank() && !projectId.equals(row.projectId())) continue;
                if (!status.isBlank() && !status.equals(row.status())) continue;
                if (!month.isBlank() && !month.equals(row.period())) continue;
                if (candidates == null && !row.matches(query)) continue;
                hits.add(row);
            }
        }
        hits.sort(Comparator.comparing(SearchDocument::period).reversed()
                .thenComparing(SearchDocument::module).thenComparing(SearchDocument::id));
        int size = Math.min(100, Math.max(1,pageSize));
        int start = (int)Math.min(hits.size(),Math.max(0L,(long)pageNum-1)*size);
        return Map.of("rows",hits.subList(start,Math.min(hits.size(),start+size)), "total",hits.size(),
                "engine",candidates != null ? "Elasticsearch" : elastic == null ? "本地检索" : "本地检索（索引同步中或暂不可用）",
                "modules",scopes.keySet(),"truncated",candidates != null && candidates.truncated());
    }

    @GetMapping("/detail")
    public Map<String,Object> detail(@AuthenticationPrincipal LoginUser login, @RequestParam String module,
                                      @RequestParam String id) throws IOException {
        if (!SearchDocument.modules().contains(module) || !login.getPermissions().contains("wuye:"+module+":list")) {
            throw new SecurityException("无权查看该内容");
        }
        return business.list(module, login.getAccount(), new RecordFilter("", "", "", "", Map.of("eq_id",id)))
                .stream().findFirst().orElseThrow();
    }
}
