package io.github.gbolahan507.giveaway.common;

import org.springframework.http.HttpStatus;

public class ItemAlreadyClaimedException extends ApiException {
    public ItemAlreadyClaimedException(java.util.UUID id) {
        super(HttpStatus.CONFLICT, "Item is already claimed: " + id);
    }
}
