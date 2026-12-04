package com.killeen.taskflow.components.user.service;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import com.killeen.taskflow.components.email.exception.EmailNotVerifiedException;
import com.killeen.taskflow.components.email.model.EmailToken;
import com.killeen.taskflow.components.email.model.EmailTokenType;
import com.killeen.taskflow.components.email.service.EmailService;
import com.killeen.taskflow.components.email.service.EmailTokenService;
import com.killeen.taskflow.components.user.exception.InvalidCredentialsException;
import com.killeen.taskflow.components.user.exception.UserAlreadyExistsException;
import com.killeen.taskflow.components.user.exception.UserNotFoundException;
import com.killeen.taskflow.components.refreshtoken.model.RefreshToken;
import com.killeen.taskflow.components.refreshtoken.service.RefreshTokenService;
import com.killeen.taskflow.components.user.model.LoginResponse;
import com.killeen.taskflow.components.user.model.RefreshRequest;
import com.killeen.taskflow.components.user.model.RefreshResponse;
import com.killeen.taskflow.components.user.model.User;
import com.killeen.taskflow.components.user.repository.UserRepository;
import com.killeen.taskflow.config.JwtService;
import com.killeen.taskflow.config.oauth.OAuthGrantRevocationService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.core.env.Environment;
import org.springframework.transaction.annotation.Transactional;

@Service
@Slf4j
@RequiredArgsConstructor
public class UserService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final EmailTokenService emailTokenService;
    private final EmailService emailService;
    private final RefreshTokenService refreshTokenService;
    private final OAuthGrantRevocationService oauthGrantRevocationService;
    private final Environment env;

    @Transactional
    public User register(String email, String password, String displayName) {
        log.info("Registering new user with email: {}", email);

        if (userRepository.findByEmail(email).isPresent()) {
            throw new UserAlreadyExistsException(env.getProperty("user.email.already.exists"));
        }

        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        User user = User.builder()
                .email(email.toLowerCase().trim())
                .passwordHash(passwordEncoder.encode(password))
                .displayName(displayName)
                .createdAt(now)
                .updatedAt(now)
                .emailVerified(false)
                .build();

        User savedUser = userRepository.save(user);

        String rawToken = emailTokenService.createToken(savedUser.getId(), EmailTokenType.VERIFY_EMAIL);
        emailService.sendVerificationEmail(savedUser.getEmail(), rawToken);

        log.info("Successfully registered user with id: {}", savedUser.getId());
        return savedUser;
    }

    public LoginResponse authenticate(String email, String password) {
        log.info("Authenticating user with email: {}", email);

        User user = userRepository.findByEmail(email.toLowerCase().trim())
                .orElseThrow(() -> new InvalidCredentialsException(env.getProperty("user.credentials.invalid")));

        if (!passwordEncoder.matches(password, user.getPasswordHash())) {
            throw new InvalidCredentialsException(env.getProperty("user.credentials.invalid"));
        }

        if (!user.isEmailVerified()) {
            throw new EmailNotVerifiedException(env.getProperty("email.not.verified"));
        }

        String token = jwtService.generateToken(user);
        String rawRefreshToken = refreshTokenService.createRefreshToken(user.getId());
        log.info("Successfully authenticated user: {}", user.getId());

        return LoginResponse.builder()
                .token(token)
                .expiresIn(jwtService.getExpirationMs())
                .refreshToken(rawRefreshToken)
                .build();
    }

    @Transactional
    public void verifyEmail(String rawToken) {
        EmailToken token = emailTokenService.validateAndConsume(rawToken, EmailTokenType.VERIFY_EMAIL);
        userRepository.setEmailVerified(token.getUserId(), true);
        log.info("Email verified for userId={}", token.getUserId());
    }

    public void resendVerification(String email) {
        User user = userRepository.findByEmail(email.toLowerCase().trim())
            .orElseThrow(() -> new UserNotFoundException(env.getProperty("email.no.account.found.with.email")));

        if (user.isEmailVerified()) {
            return;
        }

        String rawToken = emailTokenService.createToken(user.getId(), EmailTokenType.VERIFY_EMAIL);
        emailService.sendVerificationEmail(user.getEmail(), rawToken);
        log.info("Resent verification email to userId={}", user.getId());
    }

    public void forgotPassword(String email) {
        userRepository.findByEmail(email.toLowerCase().trim()).ifPresent(user -> {
            String rawToken = emailTokenService.createToken(user.getId(), EmailTokenType.RESET_PASSWORD);
            emailService.sendPasswordResetEmail(user.getEmail(), rawToken);
            log.info("Sent password reset email to userId={}", user.getId());
        });
    }

    @Transactional
    public void resetPassword(String rawToken, String newPassword) {
        EmailToken token = emailTokenService.validateAndConsume(rawToken, EmailTokenType.RESET_PASSWORD);
        String newHash = passwordEncoder.encode(newPassword);
        userRepository.updatePassword(token.getUserId(), newHash);
        // A reset often means a compromised account: end every session and AI client the old password opened
        refreshTokenService.deleteAllForUser(token.getUserId());
        oauthGrantRevocationService.revokeAllForUser(token.getUserId());
        log.info("Password reset for userId={}", token.getUserId());
    }

    public User getUserById(Long id) {
        return userRepository.findById(id)
                .orElseThrow(() -> new UserNotFoundException(env.getProperty("user.not.found")));
    }

    @Transactional
    public RefreshResponse refresh(RefreshRequest request) {
        RefreshToken stored = refreshTokenService.findByToken(request.getRefreshToken());
        if (refreshTokenService.isTokenExpired(stored)) {
            refreshTokenService.deleteByToken(request.getRefreshToken());
            // null return value signifies expired token
            return null;
        }

        User user = getUserById(stored.getUserId());
        refreshTokenService.deleteByToken(request.getRefreshToken());
        String replacement = refreshTokenService.createRefreshToken(user.getId());
        String access = jwtService.generateToken(user);

        return RefreshResponse.builder()
            .token(access)
            .expiresIn(jwtService.getExpirationMs())
            .refreshToken(replacement)
            .build();
    }
}
