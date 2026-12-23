package io.github.thanhlong1512.feastround.platform.test;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.micrometer.metrics.test.autoconfigure.AutoConfigureMetrics;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

/**
 * What every deployable must prove, with or without a database: it starts, and it exposes the probes, its version
 * and commit, and metrics tagged with its name. Services with a database extend {@link ServiceBaselineTests}, which
 * adds the database checks; the gateway extends this class directly.
 */
@SpringBootTest
@AutoConfigureMockMvc
@AutoConfigureMetrics
public abstract class OperationsBaselineTests {

    /** The short name: {@code booking} for booking-service. */
    protected final String service;

    @Autowired
    protected MockMvcTester mvc;

    protected OperationsBaselineTests(String service) {
        this.service = service;
    }

    @Test
    void livenessAndReadinessAreUp() {
        for (String probe : new String[] {"liveness", "readiness"}) {
            assertThat(mvc.get().uri("/actuator/health/" + probe))
                    .hasStatusOk()
                    .bodyJson()
                    .extractingPath("$.status")
                    .isEqualTo("UP");
        }
    }

    @Test
    void infoTellsTheVersionAndTheCommit() {
        var info = assertThat(mvc.get().uri("/actuator/info")).hasStatusOk().bodyJson();

        info.extractingPath("$.build.artifact").isEqualTo(service + "-service");
        info.extractingPath("$.build.version").asString().isNotBlank();
        info.extractingPath("$.git.commit.id").asString().matches("[0-9a-f]{7,40}");
    }

    @Test
    void prometheusMetricsAreTaggedWithTheApplication() {
        assertThat(mvc.get().uri("/actuator/prometheus"))
                .hasStatusOk()
                .bodyText()
                .contains("jvm_threads_live_threads{application=\"" + service + "-service\"");
    }
}
