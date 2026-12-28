package io.github.gbolahan507.giveaway.common;

import org.springframework.http.HttpStatus;

public class EmailAlreadyRegisteredException extends ApiException {
    public EmailAlreadyRegisteredException(String email) {
        super(HttpStatus.CONFLICT, "Email already registered: " + email);
    }
}
