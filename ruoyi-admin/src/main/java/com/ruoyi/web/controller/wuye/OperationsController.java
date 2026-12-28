package com.ruoyi.web.controller.wuye;

import com.ruoyi.common.annotation.Log;
import com.ruoyi.common.enums.BusinessType;
import com.ruoyi.search.ElasticIndex;
import com.ruoyi.system.mapper.ProcurementEventMapper;
import com.ruoyi.system.mapper.SearchQueueMapper;
import java.util.Map;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/** Administration of durable projections. Retrying a projection can never re-run a business command. */
@RestController
@PreAuthorize("@ss.hasRole('admin') and @ss.hasPermi('wuye:logs:list')")
@RequestMapping("/api/wuye/operations")
public class OperationsController {
    private final ProcurementEventMapper events;
    private final SearchQueueMapper queue;
    private final ElasticIndex elastic;
    private final boolean rabbit;
    private final String cache;

    public OperationsController(ProcurementEventMapper events, SearchQueueMapper queue, ObjectProvider<ElasticIndex> elastic,
                                @Value("${wuye.mq-enabled}") boolean rabbit, @Value("${token.store}") String cache) {
        this.events = events;
        this.queue = queue;
        this.elastic = elastic.getIfAvailable();
        this.rabbit = rabbit;
        this.cache = cache;
    }

    @GetMapping
    public Map<String,Object> status() {
        return Map.of("queue",rabbit ? "RabbitMQ" : "本地投递", "cache","redis".equals(cache) ? "Redis" : "本机内存",
                "search",elastic == null ? "本地检索" : elastic.available() ? "Elasticsearch" : "等待索引服务",
                "unsent",events.unsent(),"missing",events.unconfirmed(),"pending",queue.remaining());
    }

    @PostMapping("/retry")
    @Log(title="重投未送达通知",businessType=BusinessType.OTHER)
    public int retry() {
        return events.requeueMissing();
    }

    @PostMapping("/reindex")
    @Log(title="重新同步搜索数据",businessType=BusinessType.OTHER)
    public int reindex() {
        if (elastic == null) throw new IllegalStateException("未启用 Elasticsearch");
        return queue.rebuild();
    }
}
