package com.ccm.notes.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;

import com.ccm.notes.AbstractDatabaseTest;
import com.ccm.notes.TestDatabase;

// @Transactional: everything here is rolled back, so the shared demo account is not disturbed.
@Transactional
class AccountBootstrapTest extends AbstractDatabaseTest {

    @Autowired
    AppUserRepository users;
    @Autowired
    PasswordEncoder encoder;

    private static final String TEST_ONLY_PASSWORD = "a-test-only-password-123";

    @Test
    void storesOnlyAHashAndNeverResetsAnExistingAccount() {
        AppUser existing = users.findByUsername(TestDatabase.USERNAME_FOR_LOGIN).orElseThrow();
        String hashBefore = existing.getPasswordHash();
        assertThat(hashBefore).isNotEqualTo(TestDatabase.PASSWORD_FOR_LOGIN).startsWith("{bcrypt}");
        assertThat(encoder.matches(TestDatabase.PASSWORD_FOR_LOGIN, hashBefore)).isTrue();

        // "Restart" with different bootstrap credentials: nothing may change.
        new AccountBootstrap(users, encoder, "someone-else", "another-long-password-1").run(null);

        assertThat(users.count()).isEqualTo(1);
        assertThat(users.findByUsername(TestDatabase.USERNAME_FOR_LOGIN).orElseThrow().getPasswordHash())
                .isEqualTo(hashBefore);
        assertThat(users.findByUsername("someone-else")).isEmpty();
    }

    @Test
    void createsAccountOnlyWhenNoneExistsAndCredentialsAreGiven() {
        users.deleteAll();
        new AccountBootstrap(users, encoder, "", "").run(null);
        assertThat(users.count()).as("no credentials -> no account, no default password").isZero();

        new AccountBootstrap(users, encoder, "demo", TEST_ONLY_PASSWORD).run(null);
        AppUser created = users.findByUsername("demo").orElseThrow();
        assertThat(created.getPasswordHash()).doesNotContain(TEST_ONLY_PASSWORD);
        assertThat(encoder.matches(TEST_ONLY_PASSWORD, created.getPasswordHash())).isTrue();
    }

    @Test
    void weakPasswordIsRefusedWithoutEchoingIt() {
        users.deleteAll();
        assertThatThrownBy(() -> new AccountBootstrap(users, encoder, "demo", "short").run(null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageNotContaining("short ")
                .hasMessageContaining("at least");
        assertThat(users.count()).isZero();
    }
}
