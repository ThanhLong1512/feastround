package io.github.thanhlong1512.feastround.platform.security;

import jakarta.servlet.DispatcherType;
import java.time.Duration;
import java.util.List;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.security.oauth2.server.resource.autoconfigure.JwkSetUriJwtDecoderBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.security.config.ObjectPostProcessor;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.servlet.HandlerExceptionResolver;

/**
 * The security rules every FeastRound service follows, applied when the service depends on
 * {@code spring-boot-starter-security-oauth2-resource-server}:
 *
 * <ul>
 *   <li>every request needs a Keycloak access token whose audience is the gateway, except the operational endpoints
 *       and the paths in {@code feastround.security.public-paths};
 *   <li>the realm roles become {@code ROLE_DINER}, {@code ROLE_HOST}, {@code ROLE_MANAGER} and
 *       {@code ROLE_PLATFORM_ADMIN}, usable with {@code @PreAuthorize};
 *   <li>{@link io.github.thanhlong1512.feastround.platform.tenant.TenantContext} holds the tenant from the token;
 *   <li>401 and 403 are problem details with {@code FR-AUTH-001} and {@code FR-AUTH-002}; a Keycloak that does not
 *       answer within the JWKS timeouts gives 503 {@code FR-AUTH-003};
 *   <li>browsers may call only from {@code feastround.security.cors.allowed-origins}.
 * </ul>
 *
 * <p>A service that declares its own {@link SecurityFilterChain} replaces the rules, not the token checks.
 */
@AutoConfiguration(
        beforeName = {
            "org.springframework.boot.security.autoconfigure.web.servlet.ServletWebSecurityAutoConfiguration",
            "org.springframework.boot.security.autoconfigure.actuate.web.servlet.ManagementWebSecurityAutoConfiguration",
            "org.springframework.boot.security.oauth2.server.resource.autoconfigure.web.OAuth2ResourceServerWebSecurityAutoConfiguration",
            "org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration"
        })
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnClass({JwtAuthenticationToken.class, SecurityFilterChain.class, HandlerExceptionResolver.class})
@EnableConfigurationProperties(FeastRoundSecurityProperties.class)
@EnableMethodSecurity
public class ResourceServerSecurityAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean(SecurityFilterChain.class)
    SecurityFilterChain feastRoundSecurityFilterChain(
            HttpSecurity http,
            FeastRoundSecurityProperties properties,
            @Qualifier("handlerExceptionResolver") HandlerExceptionResolver resolver)
            throws Exception {
        ProblemDetailsAuthHandlers problems = new ProblemDetailsAuthHandlers(resolver);
        JwtAuthenticationConverter tokens = new JwtAuthenticationConverter();
        tokens.setJwtGrantedAuthoritiesConverter(new RealmRoleConverter());
        RequestMatcher[] declared =
                PublicPaths.declared(properties.publicPaths()).toArray(RequestMatcher[]::new);

        return http
                // Bearer tokens only: no session, no cookies, so no CSRF to defend against.
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .csrf(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .authorizeHttpRequests(requests -> {
                    requests.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll();
                    requests.requestMatchers(PublicPaths.operations()).permitAll();
                    if (declared.length > 0) {
                        requests.requestMatchers(declared).permitAll();
                    }
                    requests.anyRequest().authenticated();
                })
                .cors(cors -> cors.configurationSource(corsSource(properties.cors())))
                .oauth2ResourceServer(server -> server.jwt(jwt -> jwt.jwtAuthenticationConverter(tokens))
                        .authenticationEntryPoint(problems)
                        .accessDeniedHandler(problems)
                        .withObjectPostProcessor(new ObjectPostProcessor<BearerTokenAuthenticationFilter>() {
                            @Override
                            public <O extends BearerTokenAuthenticationFilter> O postProcess(O filter) {
                                // Without this, Keycloak not answering ends as a 500.
                                filter.setAuthenticationFailureHandler(problems);
                                return filter;
                            }
                        }))
                .exceptionHandling(
                        errors -> errors.authenticationEntryPoint(problems).accessDeniedHandler(problems))
                .addFilterAfter(new TenantFilter(problems), BearerTokenAuthenticationFilter.class)
                .build();
    }

    /** Limits how long fetching the signing keys may take; see {@link FeastRoundSecurityProperties.Jwks}. */
    @Bean
    JwkSetUriJwtDecoderBuilderCustomizer feastRoundJwksTimeouts(FeastRoundSecurityProperties properties) {
        SimpleClientHttpRequestFactory requests = new SimpleClientHttpRequestFactory();
        requests.setConnectTimeout(properties.jwks().connectTimeout());
        requests.setReadTimeout(properties.jwks().readTimeout());
        RestTemplate client = new RestTemplate(requests);
        return builder -> builder.restOperations(client);
    }

    /**
     * Browsers may call from the listed origins only, without cookies: the token travels in a header. With no origin
     * listed, there is no CORS configuration and a browser's cross-origin call fails.
     */
    static CorsConfigurationSource corsSource(FeastRoundSecurityProperties.Cors cors) {
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        if (!cors.allowedOrigins().isEmpty()) {
            CorsConfiguration browsers = new CorsConfiguration();
            browsers.setAllowedOrigins(cors.allowedOrigins());
            browsers.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE"));
            browsers.setAllowedHeaders(List.of("Authorization", "Content-Type", "Idempotency-Key", "traceparent"));
            browsers.setExposedHeaders(List.of("Location", "Retry-After"));
            browsers.setAllowCredentials(false);
            browsers.setMaxAge(Duration.ofHours(1));
            source.registerCorsConfiguration("/**", browsers);
        }
        return source;
    }

    /** Added by Spring Boot to the checks of the token decoder, next to signature, expiry, issuer and audience. */
    @Bean
    OAuth2TokenValidator<Jwt> feastRoundTenantClaimsValidator() {
        return TenantClaims.validator();
    }

    @Bean
    SecurityExceptionsPassThrough feastRoundSecurityExceptionsPassThrough() {
        return new SecurityExceptionsPassThrough();
    }
}
