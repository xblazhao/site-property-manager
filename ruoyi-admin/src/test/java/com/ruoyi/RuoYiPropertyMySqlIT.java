package com.ruoyi;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ruoyi.framework.web.service.SessionStore;
import com.ruoyi.wuye.config.AppConfig;

import jakarta.servlet.http.Cookie;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

/** Isolated Spring / MyBatis / MySQL contract test, with the actual security filter chain. */
class RuoYiPropertyMySqlIT {
    private final ObjectMapper json = new ObjectMapper();
    private MockMvc mvc;
    private String password;

    private MockHttpServletResponse call(MockHttpServletRequestBuilder builder, Cookie cookie, int status) throws Exception {
        if (cookie != null) builder.cookie(cookie);
        var response = mvc.perform(builder.header("X-Wuye-Request","1").contentType("application/json"))
                .andReturn().getResponse();
        assertEquals(status, response.getStatus(), () -> "Unexpected HTTP status: " + response.getStatus());
        return response;
    }

    private JsonNode getJson(Cookie cookie, String path) throws Exception {
        return json.readTree(call(get("/api/" + path), cookie, 200).getContentAsByteArray());
    }

    private JsonNode send(Cookie cookie, String path, Object input, int status) throws Exception {
        return json.readTree(call(post("/api/wuye/" + path).content(json.writeValueAsBytes(input)), cookie, status).getContentAsByteArray()).path("data");
    }

    private Cookie login(String user) throws Exception {
        JsonNode challenge = getJson(null, "captchaImage");
        var matcher = java.util.regex.Pattern.compile("<text [^>]*>(.)</text>").matcher(challenge.get("svg").asText());
        StringBuilder code = new StringBuilder();
        while (matcher.find()) code.append(matcher.group(1));
        var body = Map.of("username",user,"password",password,"code",code.toString(),"uuid",challenge.get("uuid").asText());
        var response = call(post("/api/login").content(json.writeValueAsBytes(body)), null, 200);
        assertFalse(response.getContentAsString().contains("token"));
        String header = response.getHeader("Set-Cookie");
        assertNotNull(header);
        assertTrue(header.contains("HttpOnly") && header.contains("SameSite=Strict"));
        return new Cookie(com.ruoyi.framework.web.service.TokenService.COOKIE, header.split(";",2)[0].split("=",2)[1]);
    }

    private Cookie assign(Cookie admin, String name, String org, String role) throws Exception {
        var user = send(admin, "users", Map.of("username",name,"name",name,"organizationId",org,
                "status","启用","password",password), 200);
        send(admin, "positions", Map.of("userId",user.get("id").asText(),"roleId",role,"organizationId",org,"status","启用"), 200);
        return login(name);
    }

    @Test
    void allModulesUseTheSameIdentityAndTwoSeparateApprovals(@TempDir Path dir) throws Exception {
        var config = new AppConfig();
        password = config.get("app.bootstrapAdminPassword");
        assertTrue(config.getBoolean("app.initializeDemo"));
        assertTrue(config.get("db.url").matches("jdbc:mysql://127[.]0[.]0[.]1:[0-9]+/wuye_test_[A-Za-z0-9_]+([?].*)?"));
        if ("true".equalsIgnoreCase(System.getenv("WUYE_MQ_ENABLED"))) {
            assertTrue(System.getenv().getOrDefault("RABBITMQ_VHOST","").matches("/(integration|wuye_test_[A-Za-z0-9_-]+)"),
                    "Use an isolated test vhost");
        }
        try (var con = DriverManager.getConnection(config.get("db.url"),config.get("db.username"),config.get("db.password"));
             var stmt = con.createStatement(); var tables = stmt.executeQuery("SHOW TABLES")) {
            assertFalse(tables.next(), "Use an empty test schema");
        }
        try (var context = (ServletWebServerApplicationContext) new SpringApplicationBuilder(RuoYiApplication.class)
                .run("--server.port=0","--server.address=127.0.0.1","--wuye.data=" + dir)) {
            mvc = MockMvcBuilders.webAppContextSetup(context)
                    .addFilters(context.getBean("springSecurityFilterChain",jakarta.servlet.Filter.class)).build();
            call(get("/api/getRouters"),null,401);
            var admin = login("manager");
            assertEquals(403, mvc.perform(post("/api/wuye/rooms").cookie(admin)
                    .contentType("application/json").content("{}")).andReturn().getResponse().getStatus());
            call(post("/api/wuye/rooms").content("{\"name\":\"a\",\"name\":\"b\"}"),admin,400);
            var buyer = assign(admin,"buyer","P003","R-SITE");
            var finance = assign(admin,"finance","P003","R-FINANCE");
            var clerk = assign(admin,"clerk","P001","R-SERVICE");
            var routes = getJson(admin,"getRouters").path("data");
            assertEquals(39,routes.findValuesAsText("component").stream().filter(c -> c.startsWith("wuye/")).count());
            for (String key : routes.findValuesAsText("name")) {
                if (key.startsWith("Group") || List.of("todo","propertyDashboard","workflowFlow","approvalRecords").contains(key)) continue;
                var list = getJson(admin,"wuye/" + key + "/list?pageNum=1&pageSize=2");
                assertEquals(200,list.path("code").asInt(),key);
                assertTrue(list.path("rows").isArray(),key);
            }
            assertFalse(getJson(clerk,"getRouters").toString().contains("purchases"));
            call(get("/api/wuye/purchases/list"),clerk,403);
            call(get("/api/monitor/operlog/list"),clerk,403);
            assertFalse(getJson(buyer,"getInfo").toString().contains("passwordHash"));
            assertTrue(getJson(buyer,"getInfo").path("permissions").toString().contains("wuye:purchases:receive"));

            var order = send(buyer,"purchases",Map.of("category","工人食堂","projectId","P003","supplierId","S003",
                    "purchaseDate","2026-12-01","items",List.of(Map.of("materialName","午餐食材","unit","盒","quantity",10,
                            "price",5,"actualQuantity",999)),"receiptStatus","已收货"),200);
            assertEquals("未收货",order.get("receiptStatus").asText());
            assertFalse(order.get("items").get(0).has("actualQuantity"));
            String id = order.path("id").asText();
            String purchase = "purchases/" + id;
            var receipt = Map.of("items",List.of(Map.of("actualQuantity",8,"actualPrice",4)),
                    "deliveryName","签收单.pdf","deliveryContent","AQID");
            var payment = Map.of("projectId","P003","purchaseId",id,"month","2026-12","amount",32,"accountId","A003");
            send(buyer,purchase + "/receive",receipt,400);
            String first = send(buyer,purchase + "/submit",Map.of(),200).path("workflowInstanceId").asText();
            var pass = Map.of("action","pass","comment","同意");
            send(buyer,"approvals/" + first,pass,403);
            send(admin,"approvals/" + first,pass,200);
            send(finance,"materialPayments",payment,400);
            var received = send(buyer,purchase + "/receive",receipt,200);
            assertEquals(32,received.path("actualAmount").asInt());
            send(buyer,purchase + "/receive",receipt,400);
            var bill = send(finance,"materialPayments",payment,200);
            String paymentId = bill.path("id").asText();
            var submit = "materialPayments/" + paymentId + "/submit";
            String second = send(finance,submit,Map.of(),200).path("workflowInstanceId").asText();
            assertNotEquals(first,second);
            var duplicate = send(finance,"materialPayments",payment,200);
            send(finance,"materialPayments/" + duplicate.path("id").asText() + "/submit",Map.of(),400);
            var proof = getJson(admin,"wuye/workflow-detail?module=materialPayments&recordId=" + paymentId);
            assertEquals(8,proof.path("data").path("receipts").get(0).path("items").get(0).path("actualQuantity").asInt());
            assertArrayEquals(new byte[]{1,2,3},call(get("/api/wuye/file?module=materialPayments&kind=delivery&id="
                    + paymentId + "&orderId=" + id),finance,200).getContentAsByteArray());
            send(admin,"approvals/" + second,Map.of("action","reject","comment","请核实"),200);
            assertEquals(20000,getJson(finance,"wuye/accounts/list").path("rows").get(0).path("balance").asInt());
            String third = send(finance,submit,Map.of(),200).path("workflowInstanceId").asText();
            assertNotEquals(second,third);
            send(admin,"approvals/" + third,pass,200);
            send(admin,"approvals/" + third,pass,400);
            assertEquals(19968,getJson(finance,"wuye/accounts/list").path("rows").get(0).path("balance").asInt());
            assertEquals(8,getJson(buyer,"wuye/inventory/list?keyword=午餐食材").path("rows").get(0).path("quantity").asInt());
            assertEquals(32,getJson(buyer,"records?module=purchases").path("records").get(0).path("paidAmount").asInt());
            var restriction = Map.of("modules",List.of("purchases","inventory"),"deniedActions", List.of("wuye:purchases:receive"));
            call(put("/api/wuye/permissionSettings/R-SITE").content(json.writeValueAsBytes(restriction)),admin,200);
            assertFalse(getJson(buyer,"getInfo").path("permissions").toString().contains("wuye:purchases:receive"));
            send(buyer,purchase + "/receive",receipt,403);
            assertTrue(getJson(admin,"monitor/operlog/list").path("total").asInt() > 0);
            assertTrue(getJson(admin,"monitor/logininfor/list").path("total").asInt() >= 4);
            assertFalse(routes.findValuesAsText("name").contains("search"));
            assertFalse(getJson(admin,"getInfo").path("permissions").toString().contains("wuye:search:"));
            var detail = getJson(buyer,"wuye/purchases/list?eq_id=" + id + "&pageSize=1");
            assertEquals(id,detail.path("rows").get(0).path("id").asText());
            call(get("/api/wuye/purchases/list?eq_id=" + id),clerk,403);
            try (var con = context.getBean(javax.sql.DataSource.class).getConnection();
                 var stmt = con.createStatement(); var tables = stmt.executeQuery("SHOW TABLES LIKE 'wuye_search_queue'")) {
                if (tables.next()) {
                    try (var check = con.createStatement(); var rows = check.executeQuery("SELECT COUNT(*) FROM wuye_search_queue")) {
                        assertTrue(rows.next());
                        assertEquals(0, rows.getLong(1));
                    }
                }
            }
            if (context.getBean(SessionStore.class) instanceof SessionStore.Redis) {
                var payload = json.writeValueAsBytes(Map.of("projectId","P001","name","5-101","status","自住"));
                String nonce = java.util.UUID.randomUUID().toString();
                call(post("/api/wuye/rooms").header("X-Request-Id",nonce).content(payload),clerk,200);
                call(post("/api/wuye/rooms").header("X-Request-Id",nonce).content(payload),clerk,409);
            }
            var dispatcher = context.getBean(com.ruoyi.messaging.ProcurementNotifications.class);
            dispatcher.dispatch();
            var events = context.getBean(com.ruoyi.system.mapper.ProcurementEventMapper.class);
            assertTrue(events.pending().isEmpty());
            org.awaitility.Awaitility.await().atMost(java.time.Duration.ofSeconds(10)).until(
                    () -> getJson(buyer,"wuye/notices").path("data").size() == 3);
            var notices = getJson(buyer,"wuye/notices").path("data");
            assertEquals(3, notices.size());
            var ops = getJson(admin, "wuye/operations").path("data");
            assertFalse(ops.has("search"));
            assertEquals(0,ops.path("unsent").asInt());
            assertEquals(0,ops.path("missing").asInt());
            send(admin, "operations/retry",Map.of(),200);
            if (context.getEnvironment().getProperty("wuye.mq-enabled",Boolean.class,false)) {
                var rabbit = context.getBean(org.springframework.amqp.rabbit.core.RabbitTemplate.class);
                var invalid = org.springframework.amqp.core.MessageBuilder.withBody(
                        "invalid-test-event".getBytes(java.nio.charset.StandardCharsets.UTF_8)).build();
                rabbit.send("wuye.business","business.changed",invalid);
                var dead = rabbit.receive("wuye.business.notifications.dead",12000);
                assertNotNull(dead, "Failed messages must be parked");
                assertArrayEquals(invalid.getBody(),dead.getBody());
                assertFalse(dead.getMessageProperties().getXDeathHeader().isEmpty());
            }
            dispatcher.expireDelivered();
            call(get("/api/wuye/operations"),clerk,403);
            events.deliver(notices.get(0).path("id").asText());
            assertEquals(3, getJson(buyer,"wuye/notices").path("data").size());
            assertEquals(0, getJson(clerk,"wuye/notices").path("data").size());
            call(post("/api/logout"),buyer,200);
            call(get("/api/getInfo"),buyer,401);
        }
    }
}
