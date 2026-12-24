package io.github.thanhlong1512.feastround.platform.security;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings of the starter's security rules.
 *
 * @param publicPaths paths that need no token, as {@code /path/**} for any method or {@code GET /path/**} for one
 *     method; for example the payment notifications that VNPay sends
 */
@ConfigurationProperties("feastround.security")
public record FeastRoundSecurityProperties(@DefaultValue List<String> publicPaths) {}
