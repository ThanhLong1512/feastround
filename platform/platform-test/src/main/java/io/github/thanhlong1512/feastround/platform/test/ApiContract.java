package io.github.thanhlong1512.feastround.platform.test;

import static org.assertj.core.api.Assertions.assertThat;

import com.atlassian.oai.validator.OpenApiInteractionValidator;
import com.atlassian.oai.validator.model.Request;
import com.atlassian.oai.validator.model.Response;
import com.atlassian.oai.validator.model.SimpleRequest;
import com.atlassian.oai.validator.model.SimpleResponse;
import com.atlassian.oai.validator.report.ValidationReport;
import java.io.UnsupportedEncodingException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * Checks a real request and response against the service's OpenAPI spec in api/openapi: path, method, parameters,
 * status, content type and every field of the body. The generated interface keeps the Java signatures in line with
 * the spec; this checks what actually goes over the wire, after JSON serialisation and error handling.
 *
 * <pre>{@code
 * private static final ApiContract CONTRACT = ApiContract.of("restaurant");
 *
 * var result = mvc.get().uri("/api/v1/restaurants/{id}", id).exchange();
 * CONTRACT.assertFollowed(result);
 * }</pre>
 */
public final class ApiContract {

    private final String api;
    private final OpenApiInteractionValidator validator;

    private ApiContract(String api, OpenApiInteractionValidator validator) {
        this.api = api;
        this.validator = validator;
    }

    /** @param api the spec's name: {@code restaurant} for api/openapi/restaurant.yaml */
    public static ApiContract of(String api) {
        // Relative to the module, which is where Maven runs tests: the spec parser fails on a space in an absolute
        // path, and a developer's checkout may well have one.
        Path spec = Path.of("..", "..", "api", "openapi", api + ".yaml");
        if (!Files.isRegularFile(spec)) {
            throw new IllegalStateException(
                    "No spec at " + spec.toAbsolutePath().normalize());
        }
        return new ApiContract(
                api, OpenApiInteractionValidator.createFor(spec.toString()).build());
    }

    /** Fails with every difference between the exchange and the spec. */
    public void assertFollowed(MvcTestResult result) {
        ValidationReport report = validator.validate(
                request(result.getMvcResult().getRequest()),
                response(result.getMvcResult().getResponse()));
        assertThat(report.getMessages().stream().map(ApiContract::describe).toList())
                .as("differences from api/openapi/%s.yaml", api)
                .isEmpty();
    }

    private static Request request(MockHttpServletRequest request) {
        var builder = new SimpleRequest.Builder(request.getMethod(), request.getRequestURI());
        request.getParameterMap().forEach((name, values) -> builder.withQueryParam(name, List.of(values)));
        for (String header : Collections.list(request.getHeaderNames())) {
            builder.withHeader(header, Collections.list(request.getHeaders(header)));
        }
        if (request.getContentAsByteArray() != null) {
            builder.withBody(request.getContentAsByteArray());
        }
        return builder.build();
    }

    private static Response response(MockHttpServletResponse response) {
        var builder = SimpleResponse.Builder.status(response.getStatus());
        for (String header : response.getHeaderNames()) {
            builder.withHeader(header, response.getHeaders(header));
        }
        try {
            return builder.withBody(response.getContentAsString()).build();
        } catch (UnsupportedEncodingException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static String describe(ValidationReport.Message message) {
        String context = message.getContext()
                .map(c -> c.getRequestMethod().map(Enum::name).orElse("") + " "
                        + c.getRequestPath().orElse(""))
                .orElse("");
        String details = message.getNestedMessages().stream()
                .map(ValidationReport.Message::getMessage)
                .collect(Collectors.joining("; "));
        return "[" + message.getKey() + "] " + context.strip() + ": " + message.getMessage()
                + (details.isEmpty() ? "" : " (" + details + ")");
    }
}
