package io.github.thanhlong1512.feastround.notification;

import com.tngtech.archunit.core.importer.ImportOption.DoNotIncludeTests;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.junit.ArchTests;
import io.github.thanhlong1512.feastround.platform.test.HexagonalArchitecture;

@AnalyzeClasses(packages = "io.github.thanhlong1512.feastround.notification", importOptions = DoNotIncludeTests.class)
class ArchitectureTest {

    @ArchTest
    static final ArchTests hexagonal = ArchTests.in(HexagonalArchitecture.class);
}
