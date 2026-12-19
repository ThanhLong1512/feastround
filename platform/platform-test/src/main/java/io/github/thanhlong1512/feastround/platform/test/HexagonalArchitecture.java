package io.github.thanhlong1512.feastround.platform.test;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

/**
 * Architecture rules shared by every service. A service applies all of them with:
 *
 * <pre>{@code
 * @AnalyzeClasses(packages = "io.github.thanhlong1512.feastround.booking", importOptions = DoNotIncludeTests.class)
 * class ArchitectureTest {
 *     @ArchTest
 *     static final ArchTests hexagonal = ArchTests.in(HexagonalArchitecture.class);
 * }
 * }</pre>
 *
 * <p>Layers: {@code domain} holds the business rules in plain Java; {@code application} holds use cases and the
 * ports they need; {@code adapter.in} (web, messaging) calls the application; {@code adapter.out} (database, Kafka,
 * other services) implements its ports.
 */
public final class HexagonalArchitecture {

    @ArchTest
    public static final ArchRule DOMAIN_IS_PLAIN_JAVA = noClasses()
            .that()
            .resideInAPackage("..domain..")
            .should()
            .dependOnClassesThat()
            .resideInAnyPackage(
                    "org.springframework..",
                    "jakarta.persistence..",
                    "jakarta.servlet..",
                    "tools.jackson..",
                    "java.sql..")
            .because("business rules must not depend on a framework, so they stay easy to test and to move")
            .allowEmptyShould(true);

    @ArchTest
    public static final ArchRule DOMAIN_DEPENDS_ON_NOTHING_ELSE = noClasses()
            .that()
            .resideInAPackage("..domain..")
            .should()
            .dependOnClassesThat()
            .resideInAnyPackage("..application..", "..adapter..")
            .because("the domain is the centre: everything depends on it, it depends on nothing")
            .allowEmptyShould(true);

    @ArchTest
    public static final ArchRule APPLICATION_DOES_NOT_KNOW_ADAPTERS = noClasses()
            .that()
            .resideInAPackage("..application..")
            .should()
            .dependOnClassesThat()
            .resideInAPackage("..adapter..")
            .because("use cases talk to the outside world through ports, never through a concrete adapter")
            .allowEmptyShould(true);

    @ArchTest
    public static final ArchRule INBOUND_AND_OUTBOUND_ADAPTERS_ARE_SEPARATE = noClasses()
            .that()
            .resideInAPackage("..adapter.in..")
            .should()
            .dependOnClassesThat()
            .resideInAPackage("..adapter.out..")
            .because("a controller reaches the database only through a use case")
            .allowEmptyShould(true);

    @ArchTest
    public static final ArchRule NO_CYCLES_BETWEEN_PACKAGES = slices().matching(
                    "io.github.thanhlong1512.feastround.*.(**)")
            .should()
            .beFreeOfCycles()
            .allowEmptyShould(true);

    private HexagonalArchitecture() {}
}
