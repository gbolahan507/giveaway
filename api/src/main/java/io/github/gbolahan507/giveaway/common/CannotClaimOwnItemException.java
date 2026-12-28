package io.github.gbolahan507.giveaway.common;

import org.springframework.http.HttpStatus;

public class CannotClaimOwnItemException extends ApiException {
    public CannotClaimOwnItemException(java.util.UUID id) {
        super(HttpStatus.FORBIDDEN, "You cannot claim your own item: " + id);
    }
}
