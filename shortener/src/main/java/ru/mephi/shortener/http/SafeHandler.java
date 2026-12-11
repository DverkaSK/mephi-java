package ru.mephi.shortener.http;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import ru.mephi.shortener.domain.error.ShortenerException;

import java.io.IOException;

/** Обработчик, который превращает исключения в HTTP-ответы с понятным текстом. */
abstract class SafeHandler implements HttpHandler {

    private static final System.Logger LOGGER = System.getLogger(SafeHandler.class.getName());

    @Override
    public final void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            try {
                handleSafely(exchange);
            } catch (ApiException e) {
                onError(exchange, e.status(), e.getMessage());
            } catch (ShortenerException e) {
                onError(exchange, HttpErrors.statusOf(e), e.getMessage());
            } catch (RuntimeException e) {
                LOGGER.log(System.Logger.Level.ERROR, "Unhandled error for " + exchange.getRequestURI(), e);
                onError(exchange, HttpErrors.INTERNAL_ERROR, "Внутренняя ошибка сервера");
            }
        }
    }

    protected abstract void handleSafely(HttpExchange exchange) throws IOException;

    protected void onError(HttpExchange exchange, int status, String message) throws IOException {
        Exchanges.sendError(exchange, status, message);
    }

    protected static ApiException methodNotAllowed(HttpExchange exchange, String allowed) {
        exchange.getResponseHeaders().set("Allow", allowed);
        return new ApiException(HttpErrors.METHOD_NOT_ALLOWED,
                "Метод %s не поддерживается, допустимо: %s".formatted(exchange.getRequestMethod(), allowed));
    }
}
