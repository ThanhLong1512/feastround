package io.github.thanhlong1512.feastround.platform.security;

import io.github.thanhlong1512.feastround.platform.tenant.Tenancy;
import io.github.thanhlong1512.feastround.platform.tenant.TenantContext;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextHolderStrategy;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Sets {@link TenantContext} for the rest of the request from the claims of the verified token. Runs right after the
 * token has been checked; a request without a token has no tenant.
 */
final class TenantFilter extends OncePerRequestFilter {

    private final SecurityContextHolderStrategy contexts = SecurityContextHolder.getContextHolderStrategy();
    private final AuthenticationEntryPoint entryPoint;

    TenantFilter(AuthenticationEntryPoint entryPoint) {
        this.entryPoint = entryPoint;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Tenancy tenancy;
        try {
            tenancy = tenancyOf(contexts.getContext().getAuthentication());
        } catch (TenantClaims.InvalidTenantClaimsException ex) {
            // Real tokens never get here (the decoder rejects them); tokens built in tests can.
            contexts.clearContext();
            entryPoint.commence(request, response, new InvalidBearerTokenException("Invalid tenant claims", ex));
            return;
        }
        try {
            TenantContext.callAs(tenancy, () -> {
                chain.doFilter(request, response);
                return null;
            });
        } catch (ServletException | IOException | RuntimeException | Error ex) {
            throw ex;
        } catch (Exception ex) {
            throw new ServletException(ex);
        }
    }

    private static Tenancy tenancyOf(Authentication authentication) {
        return authentication instanceof JwtAuthenticationToken token
                ? TenantClaims.from(token.getToken().getClaims())
                : Tenancy.NONE;
    }
}
