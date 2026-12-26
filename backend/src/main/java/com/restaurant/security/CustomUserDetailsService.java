package com.restaurant.security;

import com.restaurant.entity.UserEntity;
import com.restaurant.repository.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Set;

@Service
public class CustomUserDetailsService implements UserDetailsService {

    // Match the V2 seed hashes so existing accounts with updated passwords stay enabled.
    private static final Set<String> DEMO_PASSWORD_HASHES = Set.of(
            "$2a$10$BuT4gXogjk7u6o3uGMILuOtkuePZR8azKzQDf3z7vjB6ILzZROTpO",
            "$2a$10$b8EDCFkd2.IK.30Ze2wp/uRm9FeyOMDMBL01fIfFWo/SC9WPBj1ca"
    );

    private final boolean allowDemoAccounts;
    private final UserRepository userRepository;

    public CustomUserDetailsService(
            UserRepository userRepository,
            @Value("${app.auth.allow-demo-accounts:false}") boolean allowDemoAccounts
    ) {
        this.allowDemoAccounts = allowDemoAccounts;
        this.userRepository = userRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public CustomUserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        UserEntity user = userRepository.findByUsername(username)
                .orElseThrow(() -> new UsernameNotFoundException("Tài khoản không tồn tại: " + username));
        if (isDemoAccountBlocked(user)) {
            throw new UsernameNotFoundException("Account unavailable");
        }
        return new CustomUserDetails(user);
    }

    public boolean isDemoAccountBlocked(UserEntity user) {
        return !allowDemoAccounts && DEMO_PASSWORD_HASHES.contains(user.getPasswordHash());
    }
}
