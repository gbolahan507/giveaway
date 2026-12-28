package io.github.gbolahan507.giveaway.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record RegisterRequest(
        @NotBlank @Size(max = 50) String displayName,
        @NotBlank @Email @Size(max = 100) String email,
        @NotBlank @Size(min = 8 , max = 72) String password

) {}
