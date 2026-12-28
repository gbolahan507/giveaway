package io.github.gbolahan507.giveaway.common;

import org.springframework.http.HttpStatus;

public class UserNotFoundException extends ApiException {
    public UserNotFoundException(java.util.UUID id) {
        super(HttpStatus.NOT_FOUND, "No user with id " + id);
    }
}
