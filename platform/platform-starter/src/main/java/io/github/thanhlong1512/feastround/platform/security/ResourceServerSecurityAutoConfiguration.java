package io.github.thanhlong1512.feastround.platform.security;

import jakarta.servlet.DispatcherType;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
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
 *   <li>401 and 403 are problem details with {@code FR-AUTH-001} and {@code FR-AUTH-002}.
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
                .oauth2ResourceServer(server -> server.jwt(jwt -> jwt.jwtAuthenticationConverter(tokens))
                        .authenticationEntryPoint(problems)
                        .accessDeniedHandler(problems))
                .exceptionHandling(
                        errors -> errors.authenticationEntryPoint(problems).accessDeniedHandler(problems))
                .addFilterAfter(new TenantFilter(problems), BearerTokenAuthenticationFilter.class)
                .build();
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
