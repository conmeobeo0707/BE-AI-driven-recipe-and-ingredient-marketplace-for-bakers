package com.manhnv.capstonebakerai.identity.security;

import com.manhnv.capstonebakerai.user.entity.User;
import com.manhnv.capstonebakerai.user.enums.Role;
import com.manhnv.capstonebakerai.user.enums.UserStatus;
import com.manhnv.capstonebakerai.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.oauth2.jwt.Jwt;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ActiveUserJwtValidatorTest {

    private static final UUID USER_ID = UUID.randomUUID();

    @Mock UserRepository userRepository;
    @InjectMocks ActiveUserJwtValidator validator;

    private static Jwt jwt(String subject) {
        return Jwt.withTokenValue("token").header("alg", "HS256")
                .subject(subject).claim("role", "CUSTOMER").build();
    }

    private void storedUser(UserStatus status, Role role) {
        when(userRepository.findById(USER_ID))
                .thenReturn(Optional.of(User.builder().userId(USER_ID).status(status).role(role).build()));
    }

    private boolean rejects(String subject) {
        return validator.validate(jwt(subject)).hasErrors();
    }

    @Test
    void activeUserWithSameRole_isAccepted() {
        storedUser(UserStatus.ACTIVE, Role.CUSTOMER);

        assertThat(rejects(USER_ID.toString())).isFalse();
    }

    @ParameterizedTest
    @EnumSource(value = UserStatus.class, names = "ACTIVE", mode = EnumSource.Mode.EXCLUDE)
    void nonActiveUser_isRejected(UserStatus status) {
        storedUser(status, Role.CUSTOMER);

        assertThat(rejects(USER_ID.toString())).isTrue();
    }

    @Test
    void changedRole_isRejected() {
        storedUser(UserStatus.ACTIVE, Role.MANAGER);

        assertThat(rejects(USER_ID.toString())).isTrue();
    }

    @Test
    void deletedUser_isRejected() {
        when(userRepository.findById(USER_ID)).thenReturn(Optional.empty());

        assertThat(rejects(USER_ID.toString())).isTrue();
    }

    @Test
    void subjectThatIsNotAUserId_isRejected() {
        assertThat(rejects("not-a-uuid")).isTrue();
    }
}
