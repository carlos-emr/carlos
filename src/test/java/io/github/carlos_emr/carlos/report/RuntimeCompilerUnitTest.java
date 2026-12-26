/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.report;

import io.github.carlos_emr.carlos.drools.CompilerStartupListener;
import jakarta.servlet.ServletContext;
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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests for {@link ClinicCompilerCheck}, {@link JdkReportCompiler}, and
 * {@link CompilerStartupListener}.
 *
 * @since 2026-12-26
 */
@Tag("unit")
class RuntimeCompilerUnitTest {
    @Test
    void shouldReportEveryBadClinicFile_withMixedInputs(@TempDir Path work) throws Exception {
        Path report = work.resolve("clinic.jrxml");
        Path rule = work.resolve("clinic.drl");
        Path unsupported = work.resolve("notes.txt");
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
        Files.writeString(unsupported, "ignored");
        var bytes = new ByteArrayOutputStream();
        String validReport = "src/main/resources/oscar/oscarDemographic/label.xml";
        String validRule = "src/main/resources/oscar/prevention/prevention.drl";
        int status = ClinicCompilerCheck.check(
                new String[]{report.toString(), rule.toString(), unsupported.toString(), validReport, validRule},
                new PrintStream(bytes, true, StandardCharsets.UTF_8));
        assertThat(status).isEqualTo(1);
        assertThat(bytes.toString(StandardCharsets.UTF_8)).contains("FAIL " + report, "clinicLabel",
                "no.such.packagehere", "FAIL " + rule, "UnknownFact", "FAIL " + unsupported,
                "OK " + validReport, "OK " + validRule);

        var usage = new ByteArrayOutputStream();
        assertThat(ClinicCompilerCheck.check(new String[0], new PrintStream(usage, true, StandardCharsets.UTF_8)))
                .isEqualTo(2);
        assertThat(usage.toString(StandardCharsets.UTF_8)).contains("Usage:");
    }

    @Test
    void shouldInitializeAndCleanUp_withValidWebAppContext(@TempDir Path work) throws Exception {
        Path stale = Files.writeString(work.resolve("carlos-rules-stale.jar"), "old");
        Path outsideTarget = Files.writeString(work.resolve("keep.txt"), "keep");
        Path symlink = Files.createSymbolicLink(work.resolve("carlos-rules-link.jar"), outsideTarget);
        var context = new MockServletContext() {
            @Override
            public String getRealPath(String path) {
                return "/WEB-INF/classes".equals(path) ? Path.of("target/classes").toAbsolutePath().toString() : null;
            }
        };
        context.setAttribute(ServletContext.TEMPDIR, work.toFile());
        var event = new ServletContextEvent(context);
        var listener = new CompilerStartupListener();
        listener.contextInitialized(event);
        try {
            assertThat(stale).doesNotExist();
            assertThat(Files.isSymbolicLink(symlink)).isTrue();
            assertThat(outsideTarget).exists();
            try (var active = Files.newDirectoryStream(work, "carlos-rules-*.jar")) {
                assertThat(active).hasSize(2);
            }
        } finally {
            listener.contextDestroyed(event);
            listener.contextDestroyed(event);
        }
        try (var remaining = Files.newDirectoryStream(work, "carlos-rules-*.jar")) {
            assertThat(remaining).containsExactly(symlink);
        }
    }

    @Test
    void shouldFailStartup_whenWebAppDirectoriesMissing() {
        var noClasses = new MockServletContext() {
            @Override
            public String getRealPath(String path) {
                return null;
            }
        };
        assertThatThrownBy(() -> new CompilerStartupListener().contextInitialized(new ServletContextEvent(noClasses)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("jdk.compiler")
                .hasRootCauseMessage("CARLOS requires an unpacked WEB-INF/classes directory");

        var noTempDir = new MockServletContext() {
            @Override
            public String getRealPath(String path) {
                return Path.of("target/classes").toAbsolutePath().toString();
            }
        };
        noTempDir.removeAttribute(ServletContext.TEMPDIR);
        assertThatThrownBy(() -> new CompilerStartupListener().contextInitialized(new ServletContextEvent(noTempDir)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("jdk.compiler")
                .hasRootCauseMessage("ServletContext.TEMPDIR is missing");
    }

    @Test
    void shouldRejectStartup_withoutJdkCompiler(@TempDir Path work) throws Exception {
        Path log = work.resolve("startup.log");
        var process = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "--limit-modules", "java.se,jdk.unsupported", "-cp",
                System.getProperty("surefire.test.class.path", System.getProperty("java.class.path")),
                getClass().getName()).redirectErrorStream(true).redirectOutput(log.toFile()).start();
        try {
            assertThat(process.waitFor(2, TimeUnit.MINUTES)).isTrue();
            assertThat(process.exitValue()).isNotZero();
            assertThat(Files.readString(log)).contains("IllegalStateException: CARLOS", "jdk.compiler");
        } finally {
            process.destroyForcibly();
        }
    }

    /**
     * Child-JVM entrypoint invoked under {@code --limit-modules} without {@code jdk.compiler} to
     * confirm {@link CompilerStartupListener#contextInitialized(ServletContextEvent)} refuses startup.
     *
     * @param args unused command-line arguments
     */
    public static void main(String[] args) {
        new CompilerStartupListener().contextInitialized(new ServletContextEvent(new MockServletContext()));
    }
}
