package io.github.gbolahan507.giveaway.auth;

import java.util.UUID;

/**
 * What a caller gets back after registering.
 *
 * Deliberately not the User entity: that has getPasswordHash() on it, and a
 * controller returning an entity hands Jackson every getter it can reach.
 */
public record RegisteredUser(
        UUID id,
        String displayName,
        String email
) {
    static RegisteredUser from(User user) {
        return new RegisteredUser(user.getId(), user.getDisplayName(), user.getEmail());
    }
}
