package com.property.wuye.controller;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Set;

import static com.property.wuye.controller.HttpSupport.contentType;
import static com.property.wuye.controller.HttpSupport.send;

/** Serves the frontend from the configured web directory. */
public final class StaticResourceHandler implements HttpHandler {
    // Keep package metadata, development dependencies and retired scripts outside the public surface.
    private static final Set<String> PUBLIC_FILES = Set.of(
            "index.html", "mark.svg", "config.js", "schemas.js", "schemas-system.js", "schemas-finance.js",
            "dashboard.js", "line-items.js", "excel.js", "vue-app.js", "styles.css", "todo.css", "dashboard.css",
            "vendor/vue.global.prod.js", "vendor/element-plus.full.min.js", "vendor/element-plus-locale-zh-cn.js",
            "vendor/element-plus-icons.iife.min.js", "vendor/axios.min.js", "vendor/element-plus.css",
            "vendor/fontawesome/css/fontawesome.min.css", "vendor/fontawesome/css/solid.min.css",
            "vendor/fontawesome/webfonts/fa-solid-900.woff2", "vendor/fontawesome/LICENSE.txt");
    private final Path webRoot;

    public StaticResourceHandler(Path webRoot) throws IOException {
        this.webRoot = webRoot.toRealPath();
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        try {
            HttpSupport.protect(exchange);
            String method = exchange.getRequestMethod();
            boolean head = "HEAD".equals(method);
            if (!head && !"GET".equals(method)) {
                exchange.getResponseHeaders().set("Allow", "GET, HEAD");
                send(exchange, 405, "Method Not Allowed", "text/plain");
                return;
            }

            Path file = resolve(exchange.getRequestURI().getPath());
            if (file == null) {
                exchange.sendResponseHeaders(404, -1);
                return;
            }
            long length = Files.size(file);
            exchange.getResponseHeaders().set("Content-Type", contentType(file.toString()));
            exchange.getResponseHeaders().set("Cache-Control", "no-cache");
            if (head || length == 0) {
                exchange.getResponseHeaders().set("Content-Length", Long.toString(length));
                exchange.sendResponseHeaders(200, -1);
                return;
            }
            exchange.sendResponseHeaders(200, length);
            Files.copy(file, exchange.getResponseBody());
        } catch (InvalidPathException e) {
            send(exchange, 400, "Bad Request", "text/plain");
        } finally {
            exchange.close();
        }
    }

    private Path resolve(String requestPath) throws IOException {
        String relativePath = requestPath.startsWith("/") ? requestPath.substring(1) : requestPath;
        if (relativePath.isEmpty()) relativePath = "index.html";
        if (!PUBLIC_FILES.contains(relativePath)) return null;
        return existingFile(webRoot.resolve(relativePath));
    }

    private Path existingFile(Path file) throws IOException {
        if (!file.startsWith(webRoot) || !Files.isRegularFile(file)) {
            return null;
        }
        Path realPath = file.toRealPath();
        return realPath.startsWith(webRoot) ? realPath : null;
    }
}
