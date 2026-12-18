package io.github.thanhlong1512.feastround.platform.json;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.cfg.DateTimeFeature;

/**
 * JSON rules for every service, stated explicitly so that a change of library default cannot change the API:
 *
 * <ul>
 *   <li>Dates, times and durations are ISO-8601 strings, never numbers.
 *   <li>Unknown properties are ignored (tolerant reader), so adding a field is never a breaking change. Request
 *       validation is the job of Bean Validation and the OpenAPI contract.
 * </ul>
 */
@AutoConfiguration(before = JacksonAutoConfiguration.class)
public class JsonAutoConfiguration {

    @Bean
    JsonMapperBuilderCustomizer feastRoundJsonDefaults() {
        return builder -> builder.disable(
                        DateTimeFeature.WRITE_DATES_AS_TIMESTAMPS, DateTimeFeature.WRITE_DURATIONS_AS_TIMESTAMPS)
                .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
    }
}
