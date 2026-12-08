package com.caredesk.caredesk.security;

import com.caredesk.caredesk.model.Roles;
import com.caredesk.caredesk.model.Users;
import com.caredesk.caredesk.repository.RolesRepository;
import com.caredesk.caredesk.repository.UsersRepository;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.crypto.password.PasswordEncoder;
import java.io.Console;
import java.util.Arrays;

/** Run only from an operator terminal with no HTTP server. */
@Component
@Profile({"bootstrap-admin", "reset-password"})
public class FirstAdminBootstrap implements ApplicationRunner {
    private final UsersRepository users;
    private final RolesRepository roles;
    private final PasswordEncoder passwords;
    private final org.springframework.core.env.Environment environment;

    public FirstAdminBootstrap(UsersRepository users, RolesRepository roles, PasswordEncoder passwords,
                               org.springframework.core.env.Environment environment) {
        this.users = users;
        this.roles = roles;
        this.passwords = passwords;
        this.environment = environment;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (!"none".equalsIgnoreCase(environment.getProperty("spring.main.web-application-type"))) {
            throw new IllegalStateException("Bootstrap requires spring.main.web-application-type=none");
        }
        // Serialize concurrent bootstrap attempts without introducing a database table.
        // PostgreSQL transaction-scoped advisory lock is released on commit/rollback.
        entityManager.unwrap(org.hibernate.Session.class).doWork(connection -> {
            try (var lock = connection.prepareStatement("SELECT pg_advisory_xact_lock(734281946)")) {
                lock.execute();
            }
        });
        boolean adminExists = users.findAll().stream().anyMatch(user ->
                "ADMIN".equalsIgnoreCase(user.getRole().getName().toUpperCase(java.util.Locale.ROOT).replaceFirst("^ROLE_", "")));
        boolean reset = environment.matchesProfiles("reset-password");
        if (!reset && adminExists) throw new IllegalStateException("An administrator already exists; bootstrap refused");
        Console console = System.console();
        if (console == null) throw new IllegalStateException("Bootstrap requires an interactive terminal");
        String email = console.readLine("Account email: ");
        String name = reset ? null : console.readLine("Full name: ");
        if (email == null || !email.matches("[^\\s@]+@[^\\s@]+") || (!reset && users.existsByEmail(email))) {
            throw new IllegalArgumentException("A new valid email is required");
        }
        char[] password = console.readPassword("New password (12-72 ASCII characters): ");
        char[] confirmation = console.readPassword("Confirm password: ");
        try {
            if (password == null || password.length < 12 || password.length > 72
                    || !Arrays.equals(password, confirmation)
                    || new String(password).chars().anyMatch(c -> c < 32 || c > 126)) {
                throw new IllegalArgumentException("Password requirements not met");
            }
            if (reset) {
                Users account = users.findByEmail(email).orElseThrow(() -> new IllegalArgumentException("Account not found"));
                account.setPasswordHash(passwords.encode(new String(password)));
                users.save(account);
                return;
            }
            Roles role = roles.findByName("ADMIN").orElseGet(() -> roles.findByName("ROLE_ADMIN").orElseGet(() -> {
                Roles created = new Roles();
                created.setName("ADMIN");
                return roles.save(created);
            }));
            users.save(Users.builder().email(email).fullName(name).role(role)
                    .passwordHash(passwords.encode(new String(password))).build());
        } finally {
            if (password != null) Arrays.fill(password, '\0');
            if (confirmation != null) Arrays.fill(confirmation, '\0');
        }
    }

    @jakarta.persistence.PersistenceContext
    private jakarta.persistence.EntityManager entityManager;
}

