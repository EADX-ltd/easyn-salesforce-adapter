package com.eadx.salesforce.adapter.config;

import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.apache.camel.CamelContext;
import org.apache.camel.component.netty.http.NettyHttpComponent;
import org.apache.camel.component.salesforce.AuthenticationType;
import org.apache.camel.component.salesforce.SalesforceComponent;
import org.apache.camel.component.salesforce.SalesforceEndpointConfig;
import org.apache.camel.component.salesforce.SalesforceHttpClient;
import org.eclipse.jetty.util.ssl.SslContextFactory;
import org.springframework.beans.factory.annotation.Value;
import com.eadx.salesforce.adapter.salesforce.SalesforceQueryProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(SalesforceQueryProperties.class)
@RequiredArgsConstructor
public class SalesforceConfig {

    @Value("${camel.component.salesforce.client-id}")
    private String clientId;

    @Value("${camel.component.salesforce.client-secret}")
    private String clientSecret;

    @Value("${camel.component.salesforce.username}")
    private String username;

    @Value("${camel.component.salesforce.password}")
    private String password;

    @Value("${camel.component.salesforce.login-url}")
    private String loginUrl;

    @Value("${camel.component.salesforce.api-version}")
    private String apiVersion;


    private final CamelContext camelContext;

    @PostConstruct
    public void init() {
        SalesforceComponent sf = camelContext.getComponent("salesforce", SalesforceComponent.class);
        SalesforceHttpClient httpClient = new SalesforceHttpClient(new SslContextFactory.Client());
        httpClient.setMaxContentLength(8 * 1024 * 1024); // Increase to 8MB
        sf.setHttpRequestTimeout(180000);         // Whole HTTP call
        sf.setHttpClientConnectionTimeout(180000); // TCP handshake
        sf.setHttpClientIdleTimeout(180000);
        sf.setClientId(clientId);
        sf.setClientSecret(clientSecret);
        sf.setUserName(username);
        sf.setPassword(password);
        sf.setLoginUrl(loginUrl);
        SalesforceEndpointConfig config = new SalesforceEndpointConfig();
        config.setApiVersion(apiVersion);
        config.setHttpClient(httpClient);
        sf.setConfig(config);
        sf.setPackages("org.apache.camel.salesforce.dto"); // the generated DTOs (sf-models)
        sf.setAuthenticationType(AuthenticationType.CLIENT_CREDENTIALS);
        camelContext.addComponent("netty-http", new NettyHttpComponent());
        sf.setCamelContext(camelContext);
    }
}
