# platform-starter

What every FeastRound service gets by adding this dependency. Nothing has to be configured.

## Errors: RFC 9457 problem details

Every error response is `application/problem+json` with two extra members:

| Member | Meaning |
|---|---|
| `code` | A stable FeastRound error code, `FR-<AREA>-<NNN>`. Clients act on this, never on the text. |
| `traceId` | The trace of the request, when tracing is active. Quote it when reporting a problem. |

Validation errors also have `errors`: a list of `{field, message}`.

- Common codes are in `CommonErrors` (`FR-COMMON-001` validation, `003` not found, `099` internal error, …).
- A service defines its own codes as `ErrorCode` constants and throws `FeastRoundException`:

  ```java
  static final ErrorCode TABLE_TAKEN = new ErrorCode("FR-BOOKING-001", HttpStatus.CONFLICT, "Table already taken");

  throw new FeastRoundException(TABLE_TAKEN, "Table 4 is taken at 19:00.");
  ```

- Unexpected errors are logged with the stack trace and answered with a generic 500. Nothing internal reaches the client.
- A service that needs different handling declares its own `ResponseEntityExceptionHandler` bean, and the starter steps aside.

## Logs: JSON, one object per line

Console logs use the Elastic Common Schema (ECS), with `service.name` from `spring.application.name` and the trace id from the MDC. For plain text while debugging locally, set `LOGGING_STRUCTURED_FORMAT_CONSOLE=` (empty).

**Never log personal data:** names, phone numbers, email addresses, payment details, tokens or full request bodies. Log ids instead (reservation id, restaurant id). The detail of a `FeastRoundException` is sent to the client, so the same rule applies to it.

## Operations: health, info and metrics

A service with `spring-boot-starter-actuator` gets, without any configuration:

| Endpoint | What it gives |
|---|---|
| `/actuator/health/liveness`, `/actuator/health/readiness` | The probes Kubernetes uses |
| `/actuator/info` | `build.version` and `git.commit.id`: which code the running process is |
| `/actuator/prometheus` | Every metric, tagged with `application=<spring.application.name>` |

The version and the commit come from the build: `platform/service-parent` runs `build-info` and `git-commit-id-maven-plugin`. A service can override any default in its `application.yaml`.

## JSON

- Dates, times and durations are ISO-8601 strings: `"2027-01-15T12:30:00Z"`, `"19:00:00"`, `"PT1H30M"`.
- Unknown properties are ignored, so adding a field is never a breaking change. Input is checked by Bean Validation and the OpenAPI contract.
