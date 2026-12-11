package ru.mephi.shortener.http;

import java.io.Serial;

/** Ошибка уровня HTTP: неверный запрос, неподдерживаемый метод и т.п. */
public final class ApiException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    private final int status;

    public ApiException(int status, String message) {
        super(message);
        this.status = status;
    }

    public int status() {
        return status;
    }
}
