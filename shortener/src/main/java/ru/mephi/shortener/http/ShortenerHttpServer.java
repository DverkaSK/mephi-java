package ru.mephi.shortener.http;

import com.sun.net.httpserver.HttpContext;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import ru.mephi.shortener.service.LinkService;

import java.io.IOException;
import java.io.PrintStream;
import java.net.InetSocketAddress;
import java.time.Clock;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;

/** HTTP-сервер сервиса коротких ссылок на встроенном в JDK com.sun.net.httpserver. */
public final class ShortenerHttpServer implements AutoCloseable {

    private static final int STOP_DELAY_SECONDS = 1;

    private final HttpServer server;
    private final ExecutorService executor;

    private ShortenerHttpServer(HttpServer server, ExecutorService executor) {
        this.server = server;
        this.executor = executor;
    }

    public static ShortenerHttpServer start(
            InetSocketAddress address,
            LinkService links,
            Supplier<UUID> idGenerator,
            Clock clock,
            PrintStream accessLog) throws IOException {
        Objects.requireNonNull(links, "links");
        HttpServer server = HttpServer.create(address, 0);
        AccessLogFilter logFilter = new AccessLogFilter(accessLog, clock);
        register(server, "/health", new HealthHandler(), logFilter);
        register(server, LinkApiHandler.PREFIX, new LinkApiHandler(links, idGenerator, clock), logFilter);
        register(server, "/", new RedirectHandler(links), logFilter);
        ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
        server.setExecutor(executor);
        server.start();
        return new ShortenerHttpServer(server, executor);
    }

    private static void register(HttpServer server, String path, HttpHandler handler, AccessLogFilter filter) {
        HttpContext context = server.createContext(path, handler);
        context.getFilters().add(filter);
    }

    public int port() {
        return server.getAddress().getPort();
    }

    @Override
    public void close() {
        server.stop(STOP_DELAY_SECONDS);
        executor.shutdown();
    }
}
