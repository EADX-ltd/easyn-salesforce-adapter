package com.eadx.salesforce.adapter.routes.base;

import org.apache.camel.Exchange;
import org.apache.camel.impl.DefaultCamelContext;
import org.apache.camel.support.DefaultExchange;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** {@link RestBasicAuth}: the credential check of the Camel REST endpoints. */
class RestBasicAuthTest {

    private final RestBasicAuth auth = new RestBasicAuth("api", "s3cret:with:colons");

    static String basic(String credentials) {
        return "Basic " + Base64.getEncoder().encodeToString(credentials.getBytes(StandardCharsets.UTF_8));
    }

    private boolean accepts(String authorization) {
        Exchange exchange = new DefaultExchange(new DefaultCamelContext());
        exchange.getIn().setHeader("Authorization", authorization);
        return auth.matches(exchange);
    }

    @Test
    void acceptsTheConfiguredUser() {
        assertThat(accepts(basic("api:s3cret:with:colons"))).isTrue();
    }

    @Test
    void schemeIsCaseInsensitive() {
        assertThat(accepts(basic("api:s3cret:with:colons").replace("Basic", "bAsIc"))).isTrue();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"Bearer abc", "Basic", "Basic not-base64!", "Basi"})
    void rejectsMissingOrMalformedHeaders(String authorization) {
        assertThat(accepts(authorization)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"api:wrong", "other:s3cret:with:colons", "api:", "api:s3cret:with:colons2", ""})
    void rejectsOtherCredentials(String credentials) {
        assertThat(accepts(basic(credentials))).isFalse();
    }

    @ParameterizedTest
    @CsvSource(value = {"NULL,pw", "' ',pw", "user,NULL", "user,' '"}, nullValues = "NULL")
    void refusesToStartWithoutCredentials(String username, String password) {
        assertThatThrownBy(() -> new RestBasicAuth(username, password))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("BASIC_AUTH_USERNAME and BASIC_AUTH_PASSWORD");
    }
}
