package io.github.gbolahan507.giveaway.common;

import org.springframework.http.HttpStatus;

/**
 * Base for the exceptions this API throws on purpose.
 *
 * The status travels with the exception as data rather than as a
 * @ResponseStatus annotation, so ApiExceptionHandler can handle every one of
 * them with a single method and give them all the same response shape.
 *
 * Anything that does NOT extend this is unexpected, and should become a 500.
 */
public abstract class ApiException extends RuntimeException {

    private final HttpStatus status;

    protected ApiException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    public HttpStatus getStatus() {
        return status;
    }
}
