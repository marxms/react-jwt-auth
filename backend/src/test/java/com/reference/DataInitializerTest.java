package com.reference;

import static org.assertj.core.api.Assertions.assertThat;

import com.reference.config.AppProperties;
import com.reference.config.DataInitializer;
import com.reference.model.User;
import com.reference.repository.UserRepository;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test")
class DataInitializerTest {

    @Autowired
    private UserRepository userRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private AppProperties properties;

    private AppProperties withSeed(boolean enabled, String password) {
        return new AppProperties(
                properties.jwt(),
                properties.cors(),
                new AppProperties.Seed(enabled, password));
    }

    @Test
    void seedingDisabledByDefaultInTestProfile() {
        assertThat(properties.seed().enabled()).isFalse();
        long before = userRepository.count();

        new DataInitializer(withSeed(false, "AnyPassword123"), userRepository, passwordEncoder)
                .run(null);

        assertThat(userRepository.count()).isEqualTo(before);
    }

    @Test
    void seedingSkipsWhenPasswordMissingOrTooShort() {
        long before = userRepository.count();

        new DataInitializer(withSeed(true, ""), userRepository, passwordEncoder).run(null);
        new DataInitializer(withSeed(true, "short"), userRepository, passwordEncoder).run(null);

        assertThat(userRepository.count()).isEqualTo(before);
    }

    @Test
    void seedingCreatesThreeDemoAccountsWithHashedPasswords() {
        new DataInitializer(withSeed(true, "DemoPassword123"), userRepository, passwordEncoder).run(null);

        User user = userRepository.findByUsername("user").orElseThrow();
        User mod = userRepository.findByUsername("mod").orElseThrow();
        User admin = userRepository.findByUsername("admin").orElseThrow();

        assertThat(user.getRoles()).containsExactly("ROLE_USER");
        assertThat(mod.getRoles()).containsExactlyInAnyOrder("ROLE_USER", "ROLE_MODERATOR");
        assertThat(admin.getRoles()).containsExactlyInAnyOrder("ROLE_USER", "ROLE_ADMIN");
        assertThat(passwordEncoder.matches("DemoPassword123", admin.getPassword())).isTrue();
        assertThat(admin.getPassword()).isNotEqualTo("DemoPassword123");
        assertThat(List.of(user, mod, admin)).allSatisfy(u -> assertThat(u.getEmail()).contains("@"));
    }
}
