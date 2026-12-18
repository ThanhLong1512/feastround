package io.github.thanhlong1512.feastround.platform.error;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

class ErrorHandlingAutoConfigurationTest {

    private final AutoConfigurations starter = AutoConfigurations.of(ErrorHandlingAutoConfiguration.class);

    @Test
    void registersTheHandlerInWebApplications() {
        new WebApplicationContextRunner()
                .withConfiguration(starter)
                .run(context -> assertThat(context).hasSingleBean(ProblemDetailsHandler.class));
    }

    @Test
    void staysOutOfNonWebApplications() {
        new ApplicationContextRunner()
                .withConfiguration(starter)
                .run(context -> assertThat(context).doesNotHaveBean(ProblemDetailsHandler.class));
    }

    @Test
    void backsOffWhenTheServiceHasItsOwnHandler() {
        new WebApplicationContextRunner()
                .withConfiguration(starter)
                .withBean(CustomHandler.class)
                .run(context -> {
                    assertThat(context).hasSingleBean(ResponseEntityExceptionHandler.class);
                    assertThat(context).doesNotHaveBean(ProblemDetailsHandler.class);
                });
    }

    @Test
    void rejectsErrorCodesInTheWrongFormat() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new ErrorCode("BOOKING-1", HttpStatus.CONFLICT, "Taken"))
                .withMessageContaining("FR-AREA-123");
    }

    @RestControllerAdvice
    static class CustomHandler extends ResponseEntityExceptionHandler {}
}
