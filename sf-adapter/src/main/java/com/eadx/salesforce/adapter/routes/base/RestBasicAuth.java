package com.eadx.salesforce.adapter.routes.base;

import org.apache.camel.Exchange;
import org.apache.camel.Predicate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;

/**
 * HTTP basic auth for the Camel REST endpoints (netty-http, port 8088), with the same user as the Spring endpoints
 * on {@code /api/**}: {@code application.basic.auth.username} / {@code application.basic.auth.password}.
 * Matches an exchange whose {@code Authorization} header carries these credentials.
 */
@Component
public class RestBasicAuth implements Predicate {

    static final String AUTHORIZATION = "Authorization";
    private static final String SCHEME = "Basic ";

    private final byte[] expected;

    public RestBasicAuth(@Value("${application.basic.auth.username:}") String username,
                         @Value("${application.basic.auth.password:}") String password) {
        if (username == null || username.isBlank() || password == null || password.isBlank()) {
            throw new IllegalStateException("The Camel REST endpoints need application.basic.auth.username and "
                    + "application.basic.auth.password (environment variables BASIC_AUTH_USERNAME and BASIC_AUTH_PASSWORD)");
        }
        this.expected = (username + ":" + password).getBytes(StandardCharsets.UTF_8);
    }

    @Override
    public boolean matches(Exchange exchange) {
        String header = exchange.getIn().getHeader(AUTHORIZATION, String.class);
        if (header == null || !header.regionMatches(true, 0, SCHEME, 0, SCHEME.length())) {
            return false;
        }
        byte[] credentials;
        try {
            credentials = Base64.getDecoder().decode(header.substring(SCHEME.length()).trim());
        } catch (IllegalArgumentException notBase64) {
            return false;
        }
        return MessageDigest.isEqual(expected, credentials);
    }
}
