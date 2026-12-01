package com.eadx.salesforce.common.web;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(
        classes = BasicAuthRestConfigTest.TestApp.class,
        properties = {"application.basic.auth.username=api-user", "application.basic.auth.password=s3cret"})
@AutoConfigureMockMvc
class BasicAuthRestConfigTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private static String basic(String user, String password) {
        return "Basic " + Base64.getEncoder().encodeToString((user + ":" + password).getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void apiRequiresAuthentication() throws Exception {
        mockMvc.perform(get("/api/ping")).andExpect(status().isUnauthorized());
    }

    @Test
    void apiAcceptsTheConfiguredUser() throws Exception {
        mockMvc.perform(get("/api/ping").header(HttpHeaders.AUTHORIZATION, basic("api-user", "s3cret")))
                .andExpect(status().isOk())
                .andExpect(content().string("pong"));
    }

    @Test
    void apiRejectsAWrongPassword() throws Exception {
        mockMvc.perform(get("/api/ping").header(HttpHeaders.AUTHORIZATION, basic("api-user", "wrong")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void csrfIsDisabledSoAuthenticatedPostsWorkWithoutAToken() throws Exception {
        mockMvc.perform(post("/api/ping").header(HttpHeaders.AUTHORIZATION, basic("api-user", "s3cret")))
                .andExpect(status().isOk());
    }

    @Test
    void everythingOutsideApiIsOpen() throws Exception {
        mockMvc.perform(get("/public")).andExpect(status().isOk()).andExpect(content().string("open"));
    }

    @Test
    void crossOriginRequestsAreRejectedWhenNoOriginIsConfigured() throws Exception {
        mockMvc.perform(options("/api/ping")
                        .header(HttpHeaders.ORIGIN, "https://example.org")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET"))
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
    }

    @Nested
    @TestPropertySource(properties = "application.cors.allowed-origins=https://app.example.org, https://ops.example.org")
    class WithAllowedOrigins {

        @Autowired
        private MockMvc mockMvc;

        @Test
        void configuredOriginMayCallTheApiWithCredentials() throws Exception {
            mockMvc.perform(options("/api/ping")
                            .header(HttpHeaders.ORIGIN, "https://ops.example.org")
                            .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET"))
                    .andExpect(status().isOk())
                    .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "https://ops.example.org"))
                    .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS, "true"));
        }

        @Test
        void otherOriginsAreRejected() throws Exception {
            mockMvc.perform(options("/api/ping")
                            .header(HttpHeaders.ORIGIN, "https://evil.example.com")
                            .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET"))
                    .andExpect(status().isForbidden());
        }
    }

    @Test
    void providesABcryptEncoder() {
        assertThat(passwordEncoder).isInstanceOf(BCryptPasswordEncoder.class);
        assertThat(passwordEncoder.matches("s3cret", passwordEncoder.encode("s3cret"))).isTrue();
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @Import({BasicAuthRestConfig.class, TestController.class})
    static class TestApp {
    }

    @RestController
    static class TestController {

        @GetMapping("/api/ping")
        String ping() {
            return "pong";
        }

        @PostMapping("/api/ping")
        String pingPost() {
            return "pong";
        }

        @GetMapping("/public")
        String open() {
            return "open";
        }
    }
}
