package io.github.thanhlong1512.feastround.platform.error;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.thanhlong1512.feastround.platform.testapp.TestApplication;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

@SpringBootTest(classes = TestApplication.class)
@AutoConfigureMockMvc
@WithMockUser // The starter's security rules are tested in ResourceServerSecurityTest.
class ProblemDetailsHandlerTest {

    @Autowired
    MockMvcTester mvc;

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    @Test
    void validationErrorListsTheInvalidFields() {
        MvcTestResult result = mvc.post()
                .uri("/guests")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"\",\"partySize\":0}")
                .exchange();

        assertThat(result).hasStatus(400).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("FR-COMMON-001");
        assertThat(result).bodyJson().extractingPath("$.title").isEqualTo("Validation failed");
        assertThat(result).bodyJson().extractingPath("$.instance").isEqualTo("/guests");
        assertThat(result)
                .bodyJson()
                .extractingPath("$.errors[*].field")
                .asArray()
                .containsExactlyInAnyOrder("name", "partySize");
    }

    @Test
    void unreadableBodyIsABadRequest() {
        MvcTestResult result = mvc.post()
                .uri("/guests")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{not json")
                .exchange();

        assertThat(result).hasStatus(400);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("FR-COMMON-002");
    }

    @Test
    void unknownPathIsNotFound() {
        MvcTestResult result = mvc.get().uri("/nothing-here").exchange();

        assertThat(result).hasStatus(404);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("FR-COMMON-003");
    }

    @Test
    void wrongMethodIsNotAllowed() {
        MvcTestResult result = mvc.delete().uri("/guests").exchange();

        assertThat(result).hasStatus(405);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("FR-COMMON-004");
    }

    @Test
    void businessErrorKeepsItsCodeAndStatus() {
        MDC.put("traceId", "4bf92f3577b34da6a3ce929d0e0e4736");

        MvcTestResult result = mvc.get().uri("/taken").exchange();

        assertThat(result).hasStatus(409);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("FR-BOOKING-001");
        assertThat(result).bodyJson().extractingPath("$.title").isEqualTo("Table already taken");
        assertThat(result).bodyJson().extractingPath("$.detail").isEqualTo("Table 4 is taken at 19:00.");
        assertThat(result).bodyJson().extractingPath("$.traceId").isEqualTo("4bf92f3577b34da6a3ce929d0e0e4736");
    }

    @Test
    void unexpectedErrorHidesItsDetails() throws Exception {
        MvcTestResult result = mvc.get().uri("/boom").exchange();

        assertThat(result).hasStatus(500);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("FR-COMMON-099");
        assertThat(result.getResponse().getContentAsString())
                .doesNotContain("hunter2")
                .doesNotContain("IllegalStateException")
                .doesNotContain("trace\"");
    }
}
