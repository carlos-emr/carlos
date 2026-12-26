/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.report;

import java.io.File;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies report and rule compilation when neither CARLOS nor {@code WEB-INF/lib} jars are on the
 * container's {@code java.class.path}.
 *
 * @since 2026-12-26
 */
@Tag("integration")
class WebAppCompilationIntegrationTest {
    @Test
    void shouldCompileReportsAndRules_withWebAppClassLoader(@TempDir Path work) throws Exception {
        var paths = work.resolve("classpath");
        Files.writeString(paths, System.getProperty("surefire.test.class.path", System.getProperty("java.class.path")));
        var log = work.resolve("output.log");
        var process = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-Xmx2g", "-Djava.awt.headless=true", "-Duser.timezone=UTC", "-Duser.language=en", "-Duser.country=CA",
                "-Djava.io.tmpdir=" + work, "-cp", "target/test-classes", getClass().getName(), paths.toString())
                .redirectErrorStream(true).redirectOutput(log.toFile()).start();
        try {
            assertThat(process.waitFor(5, TimeUnit.MINUTES)).isTrue();
            if (process.exitValue() != 0) throw new AssertionError(Files.readString(log));
        } finally {
            process.destroyForcibly();
        }
    }

    /**
     * Child-JVM entrypoint that loads {@link WebAppCompilationProbe} inside a parent-platform
     * {@link URLClassLoader} built from the path list file in {@code args[0]} and exits nonzero
     * after printing the cause when the probe fails.
     *
     * @param args single-element array containing the file path of the serialized classpath string
     * @throws Exception if the classpath file cannot be read or the probe class cannot be invoked
     */
    public static void main(String[] args) throws Exception {
        var urls = new ArrayList<URL>();
        for (String path : Files.readString(Path.of(args[0])).split(File.pathSeparator)) {
            urls.add(Path.of(path).toUri().toURL());
        }
        try (var loader = new URLClassLoader(urls.toArray(URL[]::new), ClassLoader.getPlatformClassLoader())) {
            Thread.currentThread().setContextClassLoader(loader);
            try {
                loader.loadClass("io.github.carlos_emr.carlos.report.WebAppCompilationProbe")
                        .getMethod("run").invoke(null);
            } catch (java.lang.reflect.InvocationTargetException failure) {
                // Format Jasper and KIE exceptions while their resource bundles are still available.
                failure.getCause().printStackTrace();
                System.exit(1);
            }
        }
    }
}
