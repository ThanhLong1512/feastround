package io.github.thanhlong1512.feastround.platform.testapp;

import io.github.thanhlong1512.feastround.platform.error.ErrorCode;
import io.github.thanhlong1512.feastround.platform.error.FeastRoundException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
class TestController {

    static final ErrorCode TABLE_TAKEN = new ErrorCode("FR-BOOKING-001", HttpStatus.CONFLICT, "Table already taken");

    record Guest(@NotBlank String name, @Min(1) int partySize) {}

    @PostMapping("/guests")
    Guest create(@Valid @RequestBody Guest guest) {
        return guest;
    }

    @GetMapping("/taken")
    void taken() {
        throw new FeastRoundException(TABLE_TAKEN, "Table 4 is taken at 19:00.");
    }

    @GetMapping("/boom")
    void boom() {
        throw new IllegalStateException("database password is hunter2");
    }
}
