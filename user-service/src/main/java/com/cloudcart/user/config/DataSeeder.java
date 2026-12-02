package com.cloudcart.user.config;

import com.cloudcart.user.domain.Role;
import com.cloudcart.user.domain.User;
import com.cloudcart.user.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/** Creates the first admin account from configuration if it does not exist yet. */
@Component
public class DataSeeder implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DataSeeder.class);

    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final String adminEmail;
    private final String adminPassword;

    public DataSeeder(UserRepository users, PasswordEncoder encoder,
                      @Value("${cloudcart.admin.email:}") String adminEmail,
                      @Value("${cloudcart.admin.password:}") String adminPassword) {
        this.users = users;
        this.encoder = encoder;
        this.adminEmail = adminEmail;
        this.adminPassword = adminPassword;
    }

    @Override
    public void run(String... args) {
        if (adminEmail.isBlank() || adminPassword.isBlank() || users.existsByEmailIgnoreCase(adminEmail)) {
            return;
        }
        users.save(new User("Administrator", adminEmail.toLowerCase(), encoder.encode(adminPassword), Role.ADMIN));
        log.info("Created admin account {}", adminEmail);
    }
}
