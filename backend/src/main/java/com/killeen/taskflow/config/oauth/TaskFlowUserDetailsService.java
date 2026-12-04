package com.killeen.taskflow.config.oauth;

import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import com.killeen.taskflow.components.user.repository.UserRepository;

import lombok.RequiredArgsConstructor;

/**
 * Authenticates the OAuth login form against the users table. Only used by the authorization server chain;
 * the REST API keeps authenticating through UserService and its own JWTs.
 */
@Service
@RequiredArgsConstructor
public class TaskFlowUserDetailsService implements UserDetailsService {

    private final UserRepository userRepository;

    @Override
    public UserDetails loadUserByUsername(String email) {
        return userRepository.findByEmail(email.toLowerCase().trim())
                // Username is the user id so the OAuth principal name, and therefore the token "sub",
                // is the id (stable, what AuthUtils expects) rather than the email (changeable)
                .map(user -> User.withUsername(String.valueOf(user.getId()))
                        .password(user.getPasswordHash())
                        // Same rule as UserService.authenticate(): unverified accounts can't sign in
                        .disabled(!user.isEmailVerified())
                        .build())
                .orElseThrow(() -> new UsernameNotFoundException("User not found"));
    }
}
