package io.github.gbolahan507.giveaway.auth;

import io.github.gbolahan507.giveaway.common.EmailAlreadyRegisteredException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public AuthService(UserRepository userRepository, PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional
    public RegisteredUser register(RegisterRequest registerRequest) {
        String email = registerRequest.email().trim().toLowerCase();

        if(userRepository.existsByEmail(email)){
            throw new EmailAlreadyRegisteredException(email);
        }
        String passwordHash = passwordEncoder.encode(registerRequest.password());
        try {
            User saved = userRepository.save(new User(email, passwordHash, registerRequest.displayName()));
            return RegisteredUser.from(saved);
        } catch (DataIntegrityViolationException e) {
            throw new EmailAlreadyRegisteredException(email);
        }
    }


}
