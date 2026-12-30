package io.github.gbolahan507.giveaway.auth;

public record LoginResponse(
        String token,
        long expiredInseconds,
        RegisteredUser user
) {}
