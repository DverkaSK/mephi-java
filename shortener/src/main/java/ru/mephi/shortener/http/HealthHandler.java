package ru.mephi.shortener.http;

import com.sun.net.httpserver.HttpExchange;

import java.io.IOException;
import java.util.Map;
import java.util.Optional;

/** GET /health: проверка живости и версия сборки, по ней CI сверяет развёрнутый образ. */
final class HealthHandler extends SafeHandler {

    private static final int OK = 200;

    private final String version = Optional.ofNullable(HealthHandler.class.getPackage().getImplementationVersion())
            .orElse("dev");

    @Override
    protected void handleSafely(HttpExchange exchange) throws IOException {
        String method = exchange.getRequestMethod();
        if (!method.equals("GET") && !method.equals("HEAD")) {
            throw methodNotAllowed(exchange, "GET, HEAD");
        }
        if (!exchange.getRequestURI().getPath().equals("/health")) {
            throw new ApiException(HttpErrors.NOT_FOUND, "Не найдено");
        }
        Exchanges.sendJson(exchange, OK, Map.of("status", "UP", "version", version));
    }
}
