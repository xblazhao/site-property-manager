package com.property.wuye;

import com.property.wuye.config.AppConfig;
import com.property.wuye.controller.ApiController;
import com.property.wuye.controller.StaticResourceHandler;
import com.property.wuye.dao.BusinessRecordDao;
import com.property.wuye.service.BusinessService;
import com.sun.net.httpserver.HttpServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.file.Path;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Starts the web application and owns the process-level resources. */
public final class App {
    private static final Logger LOGGER = LoggerFactory.getLogger(App.class);
    private static final int HTTP_THREADS = 12;

    private App() {}

    public static void main(String[] args) throws IOException {
        String configuredPort = args.length > 0 ? args[0] : System.getenv().getOrDefault("PORT", "8080");
        int port = Integer.parseInt(configuredPort);
        StaticResourceHandler staticResources = new StaticResourceHandler(Path.of("web"));
        AppConfig config = new AppConfig();
        if (!config.getBoolean("app.cookieSecure") && !Set.of("127.0.0.1", "::1", "localhost").contains(config.get("app.bindAddress"))) {
            throw new IllegalStateException("非回环地址必须配置安全 Cookie 和 HTTPS 代理");
        }
        BusinessRecordDao database = new BusinessRecordDao(config);
        BusinessService businessService;
        try {
            businessService = new BusinessService(Path.of("data").toAbsolutePath(), config, database);
        } catch (IOException | RuntimeException e) {
            database.close();
            throw e;
        }
        ExecutorService executor = Executors.newFixedThreadPool(HTTP_THREADS);
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress(config.get("app.bindAddress"), port), 0);
            server.createContext("/api/", new ApiController(businessService, config.getBoolean("app.cookieSecure")));
            server.createContext("/", staticResources);
            server.setExecutor(executor);
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                server.stop(5);
                executor.shutdown();
                businessService.close();
            }, "wuye-shutdown"));
            server.start();
            LOGGER.info("XXX物业管理系统已启动");
            LOGGER.info("访问地址 http://localhost:{}", server.getAddress().getPort());
        } catch (IOException | RuntimeException e) {
            executor.shutdownNow();
            businessService.close();
            throw e;
        }
    }
}
