package ru.mephi.shortener.http;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Чтение запросов и отправка ответов поверх {@link HttpExchange}. */
public final class Exchanges {

    public static final String USER_HEADER = "X-User-Id";

    private static final int MAX_BODY_BYTES = 16 * 1024;
    private static final long NO_BODY = -1;
    private static final ObjectMapper MAPPER = new ObjectMapper()
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .enable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES);

    private Exchanges() {
    }

    public static <T> T readJson(HttpExchange exchange, Class<T> type) throws IOException {
        String contentType = Optional.ofNullable(exchange.getRequestHeaders().getFirst("Content-Type")).orElse("");
        if (!contentType.toLowerCase(Locale.ROOT).startsWith("application/json")) {
            throw new ApiException(HttpErrors.UNSUPPORTED_MEDIA_TYPE, "Ожидается Content-Type: application/json");
        }
        byte[] body = readLimited(exchange.getRequestBody());
        try {
            T value = MAPPER.readValue(body, type);
            if (value == null) {
                throw new ApiException(HttpErrors.BAD_REQUEST, "Тело запроса пустое");
            }
            return value;
        } catch (JsonProcessingException e) {
            throw new ApiException(HttpErrors.BAD_REQUEST, "Некорректный JSON: " + e.getOriginalMessage());
        }
    }

    public static Optional<UUID> user(HttpExchange exchange) {
        String value = exchange.getRequestHeaders().getFirst(USER_HEADER);
        if (value == null || value.isBlank()) {
            return Optional.empty();
        }
        try {
            return Optional.of(UUID.fromString(value.strip()));
        } catch (IllegalArgumentException e) {
            throw new ApiException(HttpErrors.BAD_REQUEST, "Заголовок %s должен содержать UUID".formatted(USER_HEADER));
        }
    }

    public static UUID requireUser(HttpExchange exchange) {
        return user(exchange).orElseThrow(() -> new ApiException(HttpErrors.UNAUTHORIZED,
                "Укажите UUID владельца в заголовке %s".formatted(USER_HEADER)));
    }

    /** Базовый адрес сервиса так, как его видит клиент: из заголовков Host и X-Forwarded-Proto. */
    public static String baseUrl(HttpExchange exchange) {
        String proto = Optional.ofNullable(exchange.getRequestHeaders().getFirst("X-Forwarded-Proto"))
                .filter(value -> value.equals("http") || value.equals("https"))
                .orElse("http");
        String host = Optional.ofNullable(exchange.getRequestHeaders().getFirst("Host"))
                .filter(value -> value.matches("[A-Za-z0-9.\\-]+(:\\d{1,5})?|\\[[0-9A-Fa-f:]+](:\\d{1,5})?"))
                .orElse("localhost:" + exchange.getLocalAddress().getPort());
        return proto + "://" + host;
    }

    public static void sendJson(HttpExchange exchange, int status, Object body) throws IOException {
        send(exchange, status, "application/json; charset=utf-8", MAPPER.writeValueAsBytes(body));
    }

    public static void sendError(HttpExchange exchange, int status, String message) throws IOException {
        sendJson(exchange, status, Map.of("status", status, "error", message));
    }

    public static void sendText(HttpExchange exchange, int status, String text) throws IOException {
        send(exchange, status, "text/plain; charset=utf-8", text.getBytes(StandardCharsets.UTF_8));
    }

    public static void send(HttpExchange exchange, int status, String contentType, byte[] body) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", contentType);
        exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        boolean head = "HEAD".equals(exchange.getRequestMethod());
        exchange.sendResponseHeaders(status, head ? NO_BODY : body.length);
        if (!head) {
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
        }
    }

    public static void sendEmpty(HttpExchange exchange, int status) throws IOException {
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.sendResponseHeaders(status, NO_BODY);
    }

    private static byte[] readLimited(InputStream in) throws IOException {
        try (in) {
            byte[] body = in.readNBytes(MAX_BODY_BYTES + 1);
            if (body.length > MAX_BODY_BYTES) {
                throw new ApiException(HttpErrors.PAYLOAD_TOO_LARGE,
                        "Тело запроса больше %d байт".formatted(MAX_BODY_BYTES));
            }
            return body;
        }
    }
}
