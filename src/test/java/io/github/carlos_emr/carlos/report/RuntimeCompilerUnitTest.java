/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.report;

import io.github.carlos_emr.carlos.drools.CompilerStartupListener;
import jakarta.servlet.ServletContextEvent;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockServletContext;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("unit")
class RuntimeCompilerUnitTest {
    @Test
    void reportsEveryBadClinicFileAndContinues(@TempDir Path work) throws Exception {
        Path report = work.resolve("clinic.jrxml");
        Path rule = work.resolve("clinic.drl");
        Files.writeString(report, """
                <jasperReport name="clinicLabel">
                    <import>no.such.packagehere.*</import>
                    <detail><band height="20">
                        <element kind="textField" x="0" y="0" width="100" height="20">
                            <expression>String.valueOf(42)</expression>
                        </element>
                    </band></detail>
                </jasperReport>
                """);
        Files.writeString(rule, "rule \"clinic\" when UnknownFact() then end");
        var bytes = new ByteArrayOutputStream();
        String valid = "src/main/resources/oscar/oscarDemographic/label.xml";
        int status = ClinicCompilerCheck.check(new String[]{report.toString(), rule.toString(), valid},
                new PrintStream(bytes, true, StandardCharsets.UTF_8));
        assertThat(status).isEqualTo(1);
        assertThat(bytes.toString(StandardCharsets.UTF_8)).contains("FAIL " + report, "clinicLabel",
                "no.such.packagehere", "FAIL " + rule, "UnknownFact", "OK " + valid);
    }

    @Test
    void rejectsRuntimeWithoutJdkCompiler(@TempDir Path work) throws Exception {
        Path log = work.resolve("startup.log");
        var process = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "--limit-modules", "java.se,jdk.unsupported", "-cp",
                System.getProperty("surefire.test.class.path", System.getProperty("java.class.path")),
                getClass().getName()).redirectErrorStream(true).redirectOutput(log.toFile()).start();
        try {
            assertThat(process.waitFor(30, TimeUnit.SECONDS)).isTrue();
            assertThat(process.exitValue()).isNotZero();
            assertThat(Files.readString(log)).contains("IllegalStateException: CARLOS", "jdk.compiler");
        } finally {
            process.destroyForcibly();
        }
    }

    public static void main(String[] args) {
        new CompilerStartupListener().contextInitialized(new ServletContextEvent(new MockServletContext()));
    }
}
