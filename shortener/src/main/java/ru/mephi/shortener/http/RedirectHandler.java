package ru.mephi.shortener.http;

import com.sun.net.httpserver.HttpExchange;
import ru.mephi.shortener.domain.ShortLink;
import ru.mephi.shortener.service.LinkService;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Objects;
import java.util.regex.Pattern;

/** Корень сайта: GET / отдаёт страницу с формой, GET /{code} перенаправляет на исходный адрес. */
final class RedirectHandler extends SafeHandler {

    private static final int OK = 200;
    private static final int FOUND = 302;
    private static final Pattern CODE = Pattern.compile("/([A-Za-z0-9]{1,32})");

    private final LinkService links;
    private final byte[] indexPage;

    RedirectHandler(LinkService links) {
        this.links = Objects.requireNonNull(links, "links");
        this.indexPage = loadIndexPage();
    }

    @Override
    protected void handleSafely(HttpExchange exchange) throws IOException {
        String method = exchange.getRequestMethod();
        if (!method.equals("GET") && !method.equals("HEAD")) {
            throw methodNotAllowed(exchange, "GET, HEAD");
        }
        String path = exchange.getRequestURI().getPath();
        if (path.equals("/")) {
            Exchanges.send(exchange, OK, "text/html; charset=utf-8", indexPage);
            return;
        }
        if (!CODE.matcher(path).matches()) {
            throw new ApiException(HttpErrors.NOT_FOUND, "Страница не найдена");
        }
        if (!method.equals("GET")) {
            // Переходом считается только GET: HEAD не должен расходовать лимит
            throw methodNotAllowed(exchange, "GET");
        }
        ShortLink link = links.follow(path.substring(1));
        exchange.getResponseHeaders().set("Location", link.originalUrl());
        Exchanges.sendEmpty(exchange, FOUND);
    }

    @Override
    protected void onError(HttpExchange exchange, int status, String message) throws IOException {
        // Переход по ссылке открывают в браузере, поэтому ошибку показываем текстом, а не JSON
        Exchanges.sendText(exchange, status, message);
    }

    private static byte[] loadIndexPage() {
        try (InputStream in = RedirectHandler.class.getResourceAsStream("/public/index.html")) {
            if (in == null) {
                throw new IllegalStateException("Не найден ресурс /public/index.html");
            }
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
