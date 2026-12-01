package com.eadx.salesforce.common.web;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Missing credentials stop the app at startup with a message that names the environment variables. */
class BasicAuthCredentialsTest {

    private static BasicAuthRestConfig config(String username, String password) {
        BasicAuthRestConfig config = new BasicAuthRestConfig();
        ReflectionTestUtils.setField(config, "username", username);
        ReflectionTestUtils.setField(config, "password", password);
        return config;
    }

    @ParameterizedTest(name = "username={0}, password={1}")
    @CsvSource(value = {"NULL, secret", "' ', secret", "user, NULL", "user, ' '"}, nullValues = "NULL")
    void rejectsAMissingUsernameOrPassword(String username, String password) {
        BasicAuthRestConfig config = config(username, password);

        assertThatThrownBy(() -> config.userDetailsService(new BCryptPasswordEncoder()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("BASIC_AUTH_USERNAME and BASIC_AUTH_PASSWORD");
    }

    @Test
    void createsTheUserWhenBothAreSet() {
        assertThat(config("user", "secret").userDetailsService(new BCryptPasswordEncoder()).loadUserByUsername("user"))
                .satisfies(user -> assertThat(user.getAuthorities()).extracting(Object::toString).containsExactly("ROLE_USER"));
    }
}
