package com.ruoyi.web.controller.wuye;

import com.ruoyi.common.annotation.Log;
import com.ruoyi.common.enums.BusinessType;
import com.ruoyi.system.mapper.ProcurementEventMapper;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/** Administration of durable projections. Retrying a projection can never re-run a business command. */
@RestController
@PreAuthorize("@ss.hasRole('admin') and @ss.hasPermi('wuye:logs:list')")
@RequestMapping("/api/wuye/operations")
public class OperationsController {
    private final ProcurementEventMapper events;
    private final boolean rabbit;
    private final String cache;

    public OperationsController(ProcurementEventMapper events,
                                @Value("${wuye.mq-enabled}") boolean rabbit, @Value("${token.store}") String cache) {
        this.events = events;
        this.rabbit = rabbit;
        this.cache = cache;
    }

    @GetMapping
    public Map<String,Object> status() {
        return Map.of("queue",rabbit ? "RabbitMQ" : "本地投递", "cache","redis".equals(cache) ? "Redis" : "本机内存",
                "unsent",events.unsent(),"missing",events.unconfirmed());
    }

    @PostMapping("/retry")
    @Log(title="重投未送达通知",businessType=BusinessType.OTHER)
    public int retry() {
        return events.requeueMissing();
    }
}
