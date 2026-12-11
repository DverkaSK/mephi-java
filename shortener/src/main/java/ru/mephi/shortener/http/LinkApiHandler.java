package ru.mephi.shortener.http;

import com.sun.net.httpserver.HttpExchange;
import ru.mephi.shortener.domain.ShortLink;
import ru.mephi.shortener.service.LinkService;

import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * REST API управления ссылками.
 * <pre>
 * POST   /api/links          создать ссылку (без X-User-Id выдаётся новый UUID владельца)
 * GET    /api/links          ссылки владельца
 * GET    /api/links/{code}   одна ссылка владельца
 * PATCH  /api/links/{code}   изменить url и/или clickLimit
 * DELETE /api/links/{code}   удалить
 * </pre>
 */
final class LinkApiHandler extends SafeHandler {

    static final String PREFIX = "/api/links";

    private static final int OK = 200;
    private static final int CREATED = 201;
    private static final int NO_CONTENT = 204;
    private static final Pattern ITEM = Pattern.compile(Pattern.quote(PREFIX) + "/([A-Za-z0-9]{1,32})");

    private final LinkService links;
    private final Supplier<UUID> idGenerator;
    private final Clock clock;

    LinkApiHandler(LinkService links, Supplier<UUID> idGenerator, Clock clock) {
        this.links = Objects.requireNonNull(links, "links");
        this.idGenerator = Objects.requireNonNull(idGenerator, "idGenerator");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    protected void handleSafely(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        if (path.equals(PREFIX) || path.equals(PREFIX + "/")) {
            handleCollection(exchange);
            return;
        }
        Matcher item = ITEM.matcher(path);
        if (item.matches()) {
            handleItem(exchange, item.group(1));
            return;
        }
        throw new ApiException(HttpErrors.NOT_FOUND, "Не найдено: " + path);
    }

    private void handleCollection(HttpExchange exchange) throws IOException {
        switch (exchange.getRequestMethod()) {
            case "POST" -> create(exchange);
            case "GET" -> {
                UUID owner = Exchanges.requireUser(exchange);
                List<LinkResponse> body = links.linksOf(owner).stream()
                        .map(link -> view(exchange, link))
                        .toList();
                Exchanges.sendJson(exchange, OK, body);
            }
            default -> throw methodNotAllowed(exchange, "GET, POST");
        }
    }

    private void handleItem(HttpExchange exchange, String code) throws IOException {
        switch (exchange.getRequestMethod()) {
            case "GET" -> Exchanges.sendJson(exchange, OK,
                    view(exchange, links.linkOf(Exchanges.requireUser(exchange), code)));
            case "PATCH" -> update(exchange, code);
            case "DELETE" -> {
                links.delete(Exchanges.requireUser(exchange), code);
                Exchanges.sendEmpty(exchange, NO_CONTENT);
            }
            default -> throw methodNotAllowed(exchange, "GET, PATCH, DELETE");
        }
    }

    private void create(HttpExchange exchange) throws IOException {
        LinkRequest request = Exchanges.readJson(exchange, LinkRequest.class);
        UUID owner = Exchanges.user(exchange).orElseGet(idGenerator);
        OptionalInt limit = request.clickLimit() == null ? OptionalInt.empty() : OptionalInt.of(request.clickLimit());
        ShortLink link = links.shorten(owner, request.url(), limit);
        exchange.getResponseHeaders().set(Exchanges.USER_HEADER, owner.toString());
        exchange.getResponseHeaders().set("Location", PREFIX + "/" + link.code());
        Exchanges.sendJson(exchange, CREATED, view(exchange, link));
    }

    private void update(HttpExchange exchange, String code) throws IOException {
        UUID owner = Exchanges.requireUser(exchange);
        LinkRequest request = Exchanges.readJson(exchange, LinkRequest.class);
        if (request.url() == null && request.clickLimit() == null) {
            throw new ApiException(HttpErrors.BAD_REQUEST, "Укажите url и/или clickLimit");
        }
        ShortLink link = links.linkOf(owner, code);
        if (request.url() != null) {
            link = links.updateUrl(owner, code, request.url());
        }
        if (request.clickLimit() != null) {
            link = links.updateClickLimit(owner, code, request.clickLimit());
        }
        Exchanges.sendJson(exchange, OK, view(exchange, link));
    }

    private LinkResponse view(HttpExchange exchange, ShortLink link) {
        return LinkResponse.of(link, Exchanges.baseUrl(exchange), Instant.now(clock));
    }
}
