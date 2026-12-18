package io.github.thanhlong1512.feastround.platform.json;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.thanhlong1512.feastround.platform.testapp.TestApplication;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(classes = TestApplication.class)
class JsonDefaultsTest {

    record Slot(Instant createdAt, LocalDate day, LocalTime startsAt, Duration seated) {}

    record Guest(String name) {}

    @Autowired
    JsonMapper mapper;

    @Test
    void writesDatesTimesAndDurationsAsIsoStrings() {
        Slot slot = new Slot(
                Instant.parse("2027-01-15T12:30:00Z"),
                LocalDate.of(2027, 1, 15),
                LocalTime.of(19, 0),
                Duration.ofMinutes(90));

        String json = mapper.writeValueAsString(slot);

        assertThat(json)
                .isEqualTo("{\"createdAt\":\"2027-01-15T12:30:00Z\",\"day\":\"2027-01-15\","
                        + "\"startsAt\":\"19:00:00\",\"seated\":\"PT1H30M\"}");
    }

    @Test
    void ignoresUnknownProperties() {
        Guest guest = mapper.readValue("{\"name\":\"An\",\"addedLater\":true}", Guest.class);

        assertThat(guest.name()).isEqualTo("An");
    }
}
