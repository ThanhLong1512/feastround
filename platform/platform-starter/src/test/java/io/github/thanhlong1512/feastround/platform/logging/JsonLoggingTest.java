package io.github.thanhlong1512.feastround.platform.logging;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.thanhlong1512.feastround.platform.testapp.TestApplication;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(classes = TestApplication.class)
@ExtendWith(OutputCaptureExtension.class)
class JsonLoggingTest {

    @Autowired
    JsonMapper mapper;

    @Test
    void logsOneJsonObjectPerLineWithTheTraceId(CapturedOutput output) {
        MDC.put("traceId", "4bf92f3577b34da6a3ce929d0e0e4736");
        try {
            LoggerFactory.getLogger(JsonLoggingTest.class).info("table held");
        } finally {
            MDC.clear();
        }

        String line = output.getOut()
                .lines()
                .filter(l -> l.contains("table held"))
                .findFirst()
                .orElseThrow();
        JsonNode log = mapper.readTree(line);

        assertThat(log.path("message").asString()).isEqualTo("table held");
        assertThat(log.path("log").path("level").asString()).isEqualTo("INFO");
        assertThat(log.path("service").path("name").asString()).isEqualTo("test-service");
        assertThat(line).contains("4bf92f3577b34da6a3ce929d0e0e4736");
    }
}
