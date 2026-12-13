package com.manhnv.capstonebakerai.identity.security;

import com.manhnv.capstonebakerai.user.entity.User;
import com.manhnv.capstonebakerai.user.enums.UserStatus;
import com.manhnv.capstonebakerai.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.UUID;

/** Rejects a still-unexpired access token whose account was deleted, blocked,
 * deactivated or moved to another role after the token was issued. Not cached,
 * so an admin's change applies from the very next request. */
@Component
@RequiredArgsConstructor
public class ActiveUserJwtValidator implements OAuth2TokenValidator<Jwt> {

    private static final OAuth2Error SESSION_NO_LONGER_VALID = new OAuth2Error(
            OAuth2ErrorCodes.INVALID_TOKEN, "The account session is no longer valid", null);

    private final UserRepository userRepository;

    @Override
    public OAuth2TokenValidatorResult validate(Jwt jwt) {
        boolean valid = findUser(jwt.getSubject())
                .filter(user -> user.getStatus() == UserStatus.ACTIVE)
                .filter(user -> user.getRole().name().equals(jwt.getClaimAsString("role")))
                .isPresent();

        return valid
                ? OAuth2TokenValidatorResult.success()
                : OAuth2TokenValidatorResult.failure(SESSION_NO_LONGER_VALID);
    }

    private Optional<User> findUser(String subject) {
        if (subject == null) {
            return Optional.empty();
        }
        UUID userId;
        try {
            userId = UUID.fromString(subject);
        } catch (IllegalArgumentException ex) {
            return Optional.empty();
        }
        return userRepository.findById(userId);
    }
}
