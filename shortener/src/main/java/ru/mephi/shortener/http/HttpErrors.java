package ru.mephi.shortener.http;

import ru.mephi.shortener.domain.error.AccessDeniedException;
import ru.mephi.shortener.domain.error.CodeGenerationException;
import ru.mephi.shortener.domain.error.InvalidInputException;
import ru.mephi.shortener.domain.error.LinkNotFoundException;
import ru.mephi.shortener.domain.error.LinkUnavailableException;
import ru.mephi.shortener.domain.error.ShortenerException;

/** Соответствие доменных ошибок HTTP-статусам. */
public final class HttpErrors {

    public static final int BAD_REQUEST = 400;
    public static final int UNAUTHORIZED = 401;
    public static final int FORBIDDEN = 403;
    public static final int NOT_FOUND = 404;
    public static final int METHOD_NOT_ALLOWED = 405;
    public static final int GONE = 410;
    public static final int PAYLOAD_TOO_LARGE = 413;
    public static final int UNSUPPORTED_MEDIA_TYPE = 415;
    public static final int INTERNAL_ERROR = 500;
    public static final int UNAVAILABLE = 503;

    private HttpErrors() {
    }

    public static int statusOf(ShortenerException error) {
        return switch (error) {
            case InvalidInputException ignored -> BAD_REQUEST;
            case AccessDeniedException ignored -> FORBIDDEN;
            case LinkNotFoundException ignored -> NOT_FOUND;
            case LinkUnavailableException ignored -> GONE;
            case CodeGenerationException ignored -> UNAVAILABLE;
        };
    }
}
