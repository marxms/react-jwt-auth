package com.reference.config;

import com.reference.model.User;
import com.reference.repository.UserRepository;
import com.reference.service.AuthService;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Optional development seeding of demo accounts ({@code user}, {@code mod}, {@code admin}).
 *
 * <p>Disabled by default. When {@code app.seed.enabled} is true, {@code app.seed.password}
 * ({@code APP_SEED_PASSWORD}) must be provided - there is no hardcoded default password.</p>
 */
@Component
public class DataInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DataInitializer.class);

    private final AppProperties properties;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public DataInitializer(AppProperties properties, UserRepository userRepository,
            PasswordEncoder passwordEncoder) {
        this.properties = properties;
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (!properties.seed().enabled()) {
            return;
        }
        String password = properties.seed().password();
        if (password == null || password.length() < 8) {
            log.warn("app.seed.enabled is true but APP_SEED_PASSWORD is missing or shorter than 8 characters; "
                    + "skipping demo account seeding");
            return;
        }
        seed("user", "user@example.com", password, List.of(AuthService.DEFAULT_ROLE));
        seed("mod", "mod@example.com", password, List.of(AuthService.DEFAULT_ROLE, "ROLE_MODERATOR"));
        seed("admin", "admin@example.com", password, List.of(AuthService.DEFAULT_ROLE, "ROLE_ADMIN"));
    }

    private void seed(String username, String email, String rawPassword, List<String> roles) {
        if (userRepository.existsByUsername(username)) {
            return;
        }
        userRepository.save(new User(username, email, passwordEncoder.encode(rawPassword), roles));
        log.info("Seeded demo user '{}' with roles {}", username, roles);
    }
}
