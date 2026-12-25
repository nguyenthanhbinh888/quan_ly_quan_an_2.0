package com.restaurant.config;

import com.restaurant.enums.RoleEnum;
import com.restaurant.repository.UserRepository;
import com.restaurant.security.CustomUserDetailsService;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;

@Component
@Profile("render")
public class InitialAccounts implements ApplicationRunner {
    private final UserRepository users;
    private final CustomUserDetailsService userDetails;
    private final PasswordEncoder encoder;
    private final Environment environment;

    public InitialAccounts(UserRepository users, CustomUserDetailsService userDetails,
                           PasswordEncoder encoder, Environment environment) {
        this.users = users;
        this.userDetails = userDetails;
        this.encoder = encoder;
        this.environment = environment;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        initialize("admin", RoleEnum.ADMIN, "INITIAL_ADMIN_PASSWORD");
        initialize("staff01", RoleEnum.STAFF, "INITIAL_STAFF_PASSWORD");
    }

    private void initialize(String username, RoleEnum role, String variable) {
        var user = users.findByUsername(username).orElse(null);
        // Never reset an existing password or create a deleted account on a redeploy.
        if (user == null || user.getRole() != role) {
            return;
        }
        // Local integration tests may have re-hashed the public demo password with a new salt.
        boolean seeded = userDetails.isDemoAccountBlocked(user);
        if (!seeded && !encoder.matches("Admin123@", user.getPasswordHash())) {
            return;
        }
        String password = environment.getProperty(variable, "");
        if (seeded && password.isEmpty() && role == RoleEnum.STAFF) {
            return;
        }
        if (password.strip().length() < 12 || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new IllegalStateException(variable + " must be at least 12 characters and at most 72 UTF-8 bytes");
        }
        user.setPasswordHash(encoder.encode(password));
    }
}
