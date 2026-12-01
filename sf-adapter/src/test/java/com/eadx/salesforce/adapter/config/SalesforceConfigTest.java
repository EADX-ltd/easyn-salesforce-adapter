package com.eadx.salesforce.adapter.config;

import org.apache.camel.CamelContext;
import org.apache.camel.component.netty.http.NettyHttpComponent;
import org.apache.camel.component.salesforce.AuthenticationType;
import org.apache.camel.component.salesforce.SalesforceComponent;
import org.apache.camel.impl.DefaultCamelContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;

/** Configures the camel-salesforce component from Spring properties. Nothing is started, so no login happens. */
class SalesforceConfigTest {

    private final CamelContext camel = new DefaultCamelContext();

    @AfterEach
    void tearDown() throws Exception {
        camel.close();
    }

    @Test
    void configuresTheSalesforceComponentForClientCredentialsLogin() {
        SalesforceConfig config = new SalesforceConfig(camel);
        ReflectionTestUtils.setField(config, "clientId", "client-id");
        ReflectionTestUtils.setField(config, "clientSecret", "client-secret");
        ReflectionTestUtils.setField(config, "username", "user@example.com");
        ReflectionTestUtils.setField(config, "password", "secret");
        ReflectionTestUtils.setField(config, "loginUrl", "https://login.example.com");
        ReflectionTestUtils.setField(config, "apiVersion", "59.0");

        config.init();

        SalesforceComponent sf = camel.getComponent("salesforce", SalesforceComponent.class);
        assertThat(sf.getClientId()).isEqualTo("client-id");
        assertThat(sf.getClientSecret()).isEqualTo("client-secret");
        assertThat(sf.getUserName()).isEqualTo("user@example.com");
        assertThat(sf.getPassword()).isEqualTo("secret");
        assertThat(sf.getLoginUrl()).isEqualTo("https://login.example.com");
        assertThat(sf.getAuthenticationType()).isEqualTo(AuthenticationType.CLIENT_CREDENTIALS);
        assertThat(sf.getConfig().getApiVersion()).isEqualTo("59.0");
        assertThat(sf.getConfig().getHttpClient().getMaxContentLength()).isEqualTo(8 * 1024 * 1024);
        assertThat(sf.getHttpRequestTimeout()).isEqualTo(180_000);
        assertThat(sf.getHttpClientConnectionTimeout()).isEqualTo(180_000);
        assertThat(sf.getHttpClientIdleTimeout()).isEqualTo(180_000);
        // Note: this package does not contain the generated DTOs (they live in org.apache.camel.salesforce.dto)
        assertThat(sf.getPackages()).isEqualTo("org.apache.camel.salesforce.dto");
        assertThat(sf.getCamelContext()).isSameAs(camel);
        assertThat(camel.getComponent("netty-http")).isInstanceOf(NettyHttpComponent.class);
    }
}
