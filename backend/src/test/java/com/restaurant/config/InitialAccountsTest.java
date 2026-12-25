package com.restaurant.config;

import com.restaurant.entity.UserEntity;
import com.restaurant.enums.RoleEnum;
import com.restaurant.repository.UserRepository;
import com.restaurant.security.CustomUserDetailsService;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class InitialAccountsTest {
    private final UserRepository users = mock(UserRepository.class);
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(4);
    private final MockEnvironment environment = new MockEnvironment();
    private final InitialAccounts accounts = new InitialAccounts(users,
            new CustomUserDetailsService(users, false), encoder, environment);

    private UserEntity account(String name, RoleEnum role, String password) {
        UserEntity user = new UserEntity();
        user.setRole(role);
        user.setPasswordHash(encoder.encode(password));
        when(users.findByUsername(name)).thenReturn(Optional.of(user));
        return user;
    }

    @Test
    void replacesRehashedDemoPasswordsOnceAndPreservesThemOnRestart() {
        var admin = account("admin", RoleEnum.ADMIN, "Admin123@");
        var staff = account("staff01", RoleEnum.STAFF, "Admin123@");
        environment.setProperty("INITIAL_ADMIN_PASSWORD", "new-admin-for-test");
        environment.setProperty("INITIAL_STAFF_PASSWORD", "new-staff-for-test");
        accounts.run(null);
        assertThat(encoder.matches("new-admin-for-test", admin.getPasswordHash())).isTrue();
        assertThat(encoder.matches("new-staff-for-test", staff.getPasswordHash())).isTrue();
        String newHash = admin.getPasswordHash();
        environment.setProperty("INITIAL_ADMIN_PASSWORD", "another-test-value");
        accounts.run(null);
        assertThat(admin.getPasswordHash()).isEqualTo(newHash);
    }

    @Test
    void refusesToExposeAnImportedDemoPassword() {
        account("admin", RoleEnum.ADMIN, "Admin123@");
        assertThatThrownBy(() -> accounts.run(null)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("INITIAL_ADMIN_PASSWORD");
    }
}
