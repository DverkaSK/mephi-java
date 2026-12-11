package ru.mephi.shortener.http;

import org.junit.jupiter.api.Test;
import ru.mephi.shortener.domain.LinkStatus;
import ru.mephi.shortener.domain.ShortLink;
import ru.mephi.shortener.domain.error.AccessDeniedException;
import ru.mephi.shortener.domain.error.CodeGenerationException;
import ru.mephi.shortener.domain.error.InvalidInputException;
import ru.mephi.shortener.domain.error.LinkNotFoundException;
import ru.mephi.shortener.domain.error.LinkUnavailableException;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class HttpErrorsTest {

    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");
    private static final ShortLink LINK = new ShortLink("abc123", "https://example.com/", UUID.randomUUID(),
            NOW, NOW.plus(Duration.ofHours(1)), 1, 1);

    @Test
    public void mapsDomainErrorsToHttpStatuses() {
        assertEquals(400, HttpErrors.statusOf(new InvalidInputException("bad")));
        assertEquals(403, HttpErrors.statusOf(new AccessDeniedException("abc123")));
        assertEquals(404, HttpErrors.statusOf(new LinkNotFoundException("abc123")));
        assertEquals(410, HttpErrors.statusOf(new LinkUnavailableException(LINK, LinkStatus.LIMIT_EXHAUSTED)));
        assertEquals(410, HttpErrors.statusOf(new LinkUnavailableException(LINK, LinkStatus.EXPIRED)));
        assertEquals(503, HttpErrors.statusOf(new CodeGenerationException(20)));
    }

    @Test
    public void responseShowsShortUrlAndRemainingClicks() {
        ShortLink link = new ShortLink("xyz789", "https://example.com/a", UUID.randomUUID(),
                NOW, NOW.plus(Duration.ofHours(1)), 5, 2);

        LinkResponse response = LinkResponse.of(link, "http://short.test:8080", NOW);

        assertEquals("http://short.test:8080/xyz789", response.shortUrl());
        assertEquals(3, response.remainingClicks());
        assertEquals("ACTIVE", response.status());
        assertEquals("EXPIRED", LinkResponse.of(link, "http://x", NOW.plus(Duration.ofDays(1))).status());
    }
}
