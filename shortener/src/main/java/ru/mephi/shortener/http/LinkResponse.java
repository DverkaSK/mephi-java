package ru.mephi.shortener.http;

import ru.mephi.shortener.domain.ShortLink;

import java.time.Instant;

/** Представление ссылки в ответах API. */
public record LinkResponse(
        String code,
        String shortUrl,
        String originalUrl,
        String owner,
        int clickLimit,
        int clickCount,
        int remainingClicks,
        String status,
        String createdAt,
        String expiresAt) {

    public static LinkResponse of(ShortLink link, String baseUrl, Instant now) {
        return new LinkResponse(
                link.code(),
                baseUrl + "/" + link.code(),
                link.originalUrl(),
                link.owner().toString(),
                link.clickLimit(),
                link.clickCount(),
                link.remainingClicks(),
                link.statusAt(now).name(),
                link.createdAt().toString(),
                link.expiresAt().toString());
    }
}
