package com.ruoyi.search;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ruoyi.system.mapper.SearchQueueMapper;
import com.ruoyi.wuye.service.BusinessService;
import com.ruoyi.wuye.service.SearchDocument;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/** HTTP client for the Elasticsearch 8 index and search APIs. No user-controlled endpoints or raw query strings. */
@Service
@ConditionalOnProperty(name="wuye.search.enabled", havingValue="true")
public class ElasticIndex {
    private static final int MAX_HITS = 1000;
    private static final org.slf4j.Logger LOG = LoggerFactory.getLogger(ElasticIndex.class);
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
    private final BusinessService business;
    private final ObjectMapper json;
    private final SearchQueueMapper queue;
    private final String endpoint;
    private final String apiKey;
    private volatile boolean ready;
    private volatile long nextAttempt;

    public ElasticIndex(@Value("${wuye.search.url}") String url, @Value("${wuye.search.index}") String index,
                        @Value("${wuye.search.api-key}") String apiKey, BusinessService business,
                        SearchQueueMapper queue, ObjectMapper json) {
        var uri = URI.create(url);
        if (!index.matches("[a-z0-9][a-z0-9_-]{0,79}") || uri.getHost() == null || uri.getUserInfo() != null
                || uri.getQuery() != null || uri.getFragment() != null || !Set.of("http","https").contains(uri.getScheme())) {
            throw new IllegalStateException("ES 地址或索引名称无效");
        }
        if (!Set.of("localhost","127.0.0.1","[::1]").contains(uri.getHost())
                && (!"https".equals(uri.getScheme()) || apiKey.isBlank())) {
            throw new IllegalStateException("远程 Elasticsearch 必须使用 HTTPS 和 API Key");
        }
        this.endpoint = url.replaceFirst("/+$","") + "/" + index;
        this.apiKey = apiKey;
        this.business = business;
        this.queue = queue;
        this.json = json;
    }

    private HttpResponse<String> send(String method, String path, String body) throws IOException, InterruptedException {
        var request = HttpRequest.newBuilder(URI.create(endpoint + path)).timeout(Duration.ofSeconds(6))
                .header("Content-Type",path.startsWith("/_bulk") ? "application/x-ndjson" : "application/json");
        if (!apiKey.isBlank()) request.header("Authorization", "ApiKey " + apiKey);
        request.method(method,body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
        var response = http.send(request.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (response.statusCode() >= 300 && !(method.equals("HEAD") && response.statusCode() == 404)) {
            throw new IOException("Elasticsearch HTTP " + response.statusCode());
        }
        return response;
    }

    private void prepare() throws IOException, InterruptedException {
        if (send("HEAD","",null).statusCode() == 404) {
            Map<String,Object> properties = new HashMap<>();
            for (String name : List.of("id","module","projectId","period","status")) {
                properties.put(name, Map.of("type","keyword"));
            }
            for (String name : List.of("title","code","category")) {
                properties.put(name, Map.of("type","text","analyzer","standard"));
            }
            send("PUT","",json.writeValueAsString(Map.of("mappings",Map.of("dynamic","strict","properties",properties))));
            queue.rebuild();
        }
        ready = true;
    }

    @Scheduled(fixedDelayString="${wuye.search.delay:1800}")
    public void sync() {
        if (System.currentTimeMillis() < nextAttempt) return;
        try {
            if (!ready) prepare();
            var changes = queue.pending();
            if (changes.isEmpty()) return;
            var ndjson = new StringBuilder();
            for (var change : changes) {
                SearchDocument document = business.indexDocument(change.module(), change.id());
                String key = Base64.getUrlEncoder().withoutPadding().encodeToString(
                        (change.module()+"/"+change.id()).getBytes(StandardCharsets.UTF_8));
                ndjson.append(json.writeValueAsString(Map.of(document==null ? "delete":"index", Map.of("_id", key)))).append('\n');
                if (document != null) ndjson.append(json.writeValueAsString(document)).append('\n');
            }
            var items = json.readTree(send("POST","/_bulk?refresh=wait_for",ndjson.toString()).body()).path("items");
            if (items.size() != changes.size()) throw new IOException("索引应答数量不一致");
            for (int i=0; i<changes.size(); i++) {
                JsonNode result = items.get(i);
                JsonNode op = result.has("index") ? result.get("index") : result.path("delete");
                int code = op.path("status").asInt();
                if (code == 200 || code == 201 || code == 404 && "not_found".equals(op.path("result").asText())) {
                    // A concurrent update has a different revision and remains queued.
                    queue.acknowledge(changes.get(i));
                } else throw new IOException("写入索引失败 " + code);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            unavailable();
            LOG.warn("全文索引同步暂停，将自动重试，原因 {}", e.getClass().getSimpleName());
        }
    }

    private void unavailable() {
        ready = false;
        nextAttempt = System.currentTimeMillis() + 15000;
    }

    public boolean available() { return ready; }

    public record Candidates(Map<String,Set<String>> records, boolean truncated) {}

    public Candidates find(Map<String,Set<String>> scopes, String keyword, String project, String period, String status)
            throws IOException {
        if (!ready || queue.remaining() != 0) throw new IOException("索引同步中");
        List<Object> permissionFilters = new ArrayList<>();
        scopes.forEach((module, ids) -> {
            var moduleTerm = Map.of("term",Map.of("module",module));
            if (ids == null) permissionFilters.add(moduleTerm);
            else if (!ids.isEmpty()) permissionFilters.add(Map.of("bool",Map.of("filter",List.of(
                    moduleTerm,Map.of("terms",Map.of("projectId",ids))))));
        });
        if (permissionFilters.isEmpty()) return new Candidates(Map.of(),false);
        var filters = new ArrayList<>();
        filters.add(Map.of("bool", Map.of("should", permissionFilters,"minimum_should_match",1)));
        if (!project.isBlank()) filters.add(Map.of("term", Map.of("projectId",project)));
        if (!period.isBlank()) filters.add(Map.of("term", Map.of("period",period)));
        if (!status.isBlank()) filters.add(Map.of("term", Map.of("status",status)));
        var must = new ArrayList<>();
        for (var term : keyword.split("\\s+")) {
            if (!term.isBlank()) must.add(Map.of("multi_match", Map.of("query",term,"type","phrase_prefix",
                    "fields", List.of("title^3","code^4","category"))));
        }
        Map<String,Object> body = Map.of("size",MAX_HITS+1,"_source",List.of("module","id"),
                "query",Map.of("bool",Map.of("filter",filters,"must",must)));
        try {
            var response = json.readTree(send("POST","/_search",json.writeValueAsString(body)).body());
            if (response.path("timed_out").asBoolean() || response.path("_shards").path("failed").asInt()>0) throw new IOException("索引查询不完整");
            var hits = response.path("hits").path("hits");
            Map<String,Set<String>> ids = new HashMap<>();
            for (int i=0; i<Math.min(MAX_HITS,hits.size()); i++) {
                var item = hits.get(i).path("_source");
                ids.computeIfAbsent(item.get("module").asText(), ignored -> new HashSet<>()).add(item.get("id").asText());
            }
            return new Candidates(ids,hits.size()>MAX_HITS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException(e);
        } catch (IOException e) {
            unavailable();
            throw e;
        }
    }
}
