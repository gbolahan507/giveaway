package io.github.gbolahan507.giveaway.common;

import org.springframework.http.HttpStatus;

public class ItemNotFoundException extends ApiException {
    public ItemNotFoundException(java.util.UUID id) {
        super(HttpStatus.NOT_FOUND, "No item with id " + id);
    }
}
