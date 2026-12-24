package io.github.thanhlong1512.feastround.gateway;

import org.springframework.boot.http.client.HttpComponentsClientHttpRequestFactoryBuilder;
import org.springframework.boot.http.client.autoconfigure.ClientHttpRequestFactoryBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The HTTP client the gateway calls the services with: Apache HttpClient 5.
 *
 * <p>Not the JDK client, which Spring picks when no other is present: on a reused HTTP/1.1 connection it sometimes
 * fails inside the JDK with a NullPointerException in {@code Http1Exchange.requestMoreBody}, and the client got a
 * 500 for a healthy service.
 *
 * <p>Apache HttpClient keeps at most 5 connections per service by default, too few for a gateway on virtual threads:
 * the sixth concurrent request would wait for a free connection. The limits below are per gateway instance.
 */
@Configuration(proxyBeanMethods = false)
class GatewayHttpClientConfiguration {

    static final int MAX_CONNECTIONS_PER_SERVICE = 200;
    static final int MAX_CONNECTIONS = 800;

    @Bean
    ClientHttpRequestFactoryBuilderCustomizer<HttpComponentsClientHttpRequestFactoryBuilder> connectionPool() {
        return builder -> builder.withConnectionManagerCustomizer(
                pool -> pool.setMaxConnPerRoute(MAX_CONNECTIONS_PER_SERVICE).setMaxConnTotal(MAX_CONNECTIONS));
    }
}
