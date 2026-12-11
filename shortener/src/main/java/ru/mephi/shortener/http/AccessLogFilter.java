package ru.mephi.shortener.http;

import com.sun.net.httpserver.Filter;
import com.sun.net.httpserver.HttpExchange;

import java.io.IOException;
import java.io.PrintStream;
import java.time.Clock;
import java.time.Instant;
import java.util.Objects;

/** Журнал запросов в stdout: его видно в docker logs. */
final class AccessLogFilter extends Filter {

    private final PrintStream log;
    private final Clock clock;

    AccessLogFilter(PrintStream log, Clock clock) {
        this.log = Objects.requireNonNull(log, "log");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public void doFilter(HttpExchange exchange, Chain chain) throws IOException {
        try {
            chain.doFilter(exchange);
        } finally {
            log.printf("%s %s %s -> %d%n", Instant.now(clock), exchange.getRequestMethod(),
                    exchange.getRequestURI().getRawPath(), exchange.getResponseCode());
        }
    }

    @Override
    public String description() {
        return "access log";
    }
}
