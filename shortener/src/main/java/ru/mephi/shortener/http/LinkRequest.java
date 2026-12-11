package ru.mephi.shortener.http;

/** Тело запросов POST и PATCH /api/links. Оба поля необязательны, проверяет обработчик. */
public record LinkRequest(String url, Integer clickLimit) {
}
