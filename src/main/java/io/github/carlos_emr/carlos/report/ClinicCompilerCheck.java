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
     * reports or firing rules, writing {@code OK} or {@code FAIL} diagnostics to {@code System.err}.
     * Exits {@code 0} when every file compiles, {@code 1} when any file fails or has an unsupported
     * extension, and {@code 2} when no paths are given or {@code jdk.compiler} is unavailable.
     *
     * @param args file paths to check
     */
    public static void main(String[] args) {
        System.exit(check(args, System.err));
    }

    static int check(String[] files, PrintStream output) {
        if (files.length == 0) {
            output.println("Usage: ClinicCompilerCheck FILE.jrxml|FILE.xml|FILE.drl ...");
            return 2;
        }
        if (ToolProvider.getSystemJavaCompiler() == null) {
            output.println("CARLOS requires Java 25 with jdk.compiler");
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
                output.println("OK " + file);
            } catch (Exception | LinkageError failure) {
                output.println("FAIL " + file + ": " + failure.getMessage());
                for (Throwable cause = failure.getCause(); cause != null; cause = cause.getCause()) {
                    output.println("  " + cause);
                }
                status = 1;
            }
        }
        return status;
    }
}
