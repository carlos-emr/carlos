/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.report;

import io.github.carlos_emr.carlos.drools.DroolsHelper;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;
import net.sf.jasperreports.engine.JasperCompileManager;

/**
 * Offline pre-upgrade check for trusted site templates and DRL files in an unpacked CARLOS WAR.
 *
 * @since 2026-12-26
 */
public final class ClinicCompilerCheck {
    private ClinicCompilerCheck() {
    }

    /**
     * Compiles each supplied {@code .jrxml}, {@code .xml}, or {@code .drl} file without filling
     * reports or firing rules, writing {@code OK} lines to {@code System.out} and {@code FAIL} or
     * usage diagnostics to {@code System.err}. Exits {@code 0} when every file compiles, {@code 1}
     * when any file fails or has an unsupported extension, and {@code 2} when no paths are given or
     * {@code jdk.compiler} is unavailable.
     *
     * @param args file paths to check
     */
    // CLI entrypoint intentionally writes operator results and diagnostics to standard streams.
    @SuppressWarnings("java:S106")
    public static void main(String[] args) {
        System.exit(check(args, System.out, System.err));
    }

    static int check(String[] files, PrintStream out, PrintStream err) {
        return check(files, out, err, ToolProvider.getSystemJavaCompiler());
    }

    static int check(String[] files, PrintStream out, PrintStream err, JavaCompiler compiler) {
        if (files.length == 0) {
            err.println("Usage: ClinicCompilerCheck FILE.jrxml|FILE.xml|FILE.drl ...");
            return 2;
        }
        if (compiler == null) {
            err.println("CARLOS requires Java 25 with jdk.compiler");
            return 2;
        }
        int status = 0;
        for (String file : files) {
            try (var stream = Files.newInputStream(Path.of(file))) {
                String name = file.toLowerCase(Locale.ROOT);
                if (name.endsWith(".drl")) {
                    DroolsHelper.loadFromInputStream(stream);
                } else if (name.endsWith(".jrxml") || name.endsWith(".xml")) {
                    JasperCompileManager.compileReport(stream);
                } else {
                    throw new IllegalArgumentException("Expected a .drl, .jrxml or .xml file");
                }
                out.println("OK " + file);
            } catch (Exception | LinkageError failure) {
                err.println("FAIL " + file + ": " + failure.getMessage());
                for (Throwable cause = failure.getCause(); cause != null; cause = cause.getCause()) {
                    err.println("  " + cause);
                }
                status = 1;
            }
        }
        return status;
    }
}
