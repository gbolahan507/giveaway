package io.github.gbolahan507.giveaway.auth;

import io.github.gbolahan507.giveaway.common.EmailAlreadyRegisteredException;
import io.github.gbolahan507.giveaway.common.InvalidCredentialsException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final String dummyHarsh;
    private final  TokenService tokenService;



    public AuthService(UserRepository userRepository, PasswordEncoder passwordEncoder, TokenService tokenService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.tokenService = tokenService;

        this.dummyHarsh = passwordEncoder.encode("not-a-real-password");
    }

    @Transactional
    public RegisteredUser register(RegisterRequest registerRequest) {
        String email = registerRequest.email().trim().toLowerCase();

        if (userRepository.existsByEmail(email)) {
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

    @Transactional
    public LoginResponse login(LoginRequest loginRequest) {
        String email = loginRequest.email().trim().toLowerCase();
        User user = userRepository.findByEmail(email).orElse(null);
        String hashToCheck = (user == null) ? dummyHarsh : user.getPasswordHash();
        boolean correct = passwordEncoder.matches(loginRequest.password(), hashToCheck);
        if (user == null || !correct) {
            throw new InvalidCredentialsException();
        }
        String token = tokenService.issue(user.getId());
        return new LoginResponse(token, TokenService.TTL.toSeconds(), RegisteredUser.from(user));
    }












}
