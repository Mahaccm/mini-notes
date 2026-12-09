package com.ccm.notes.auth;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

// Creates the single demo account on startup, but ONLY if no account exists yet.
//  - Credentials come from APP_BOOTSTRAP_USERNAME / APP_BOOTSTRAP_PASSWORD (env vars / Secret Manager).
//  - There is no default password. Without credentials and without an account, nobody can log in.
//  - An existing account is never modified, so restarts do not reset the password.
// Never logs the password or its hash.
@Component
class AccountBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AccountBootstrap.class);
    static final int MIN_PASSWORD_LENGTH = 12;

    private final AppUserRepository users;
    private final PasswordEncoder encoder;
    private final String username;
    private final String password;

    AccountBootstrap(AppUserRepository users, PasswordEncoder encoder,
            @Value("${app.bootstrap.username:}") String username,
            @Value("${app.bootstrap.password:}") String password) {
        this.users = users;
        this.encoder = encoder;
        this.username = username.strip();
        this.password = password;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (users.count() > 0) {
            log.info("Login account already exists; bootstrap credentials (if any) are ignored");
            return;
        }
        if (username.isEmpty() || password.isEmpty()) {
            log.warn("No login account exists and APP_BOOTSTRAP_USERNAME / APP_BOOTSTRAP_PASSWORD are not set; "
                    + "nobody will be able to log in");
            return;
        }
        if (username.length() > 100) {
            throw new IllegalStateException("APP_BOOTSTRAP_USERNAME must be at most 100 characters");
        }
        if (password.length() < MIN_PASSWORD_LENGTH) {
            throw new IllegalStateException(
                    "APP_BOOTSTRAP_PASSWORD must be at least " + MIN_PASSWORD_LENGTH + " characters");
        }
        try {
            users.save(new AppUser(username, encoder.encode(password)));
            log.info("Created the login account from bootstrap credentials");
        } catch (DataIntegrityViolationException e) {
            // Another instance started at the same moment and created it first. That is fine.
            log.info("Login account was created concurrently by another instance");
        }
    }
}
