/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.demographic;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/** The page classes of the CDS import and export: every {@code *Controller} of their two web packages. */
final class CdsTransferPageClasses {

    private static final Path DEMOGRAPHIC = Path.of("src/main/java/io/github/carlos_emr/carlos/demographic");

    private CdsTransferPageClasses() {}

    /** Their source files, ordered by path. */
    static Stream<Path> sources() throws IOException {
        List<Path> files = new ArrayList<>();
        for (String direction : List.of("cdsimport", "cdsexport")) {
            try (Stream<Path> paths = Files.list(DEMOGRAPHIC.resolve(direction).resolve("web"))) {
                files.addAll(paths.filter(path -> path.getFileName().toString().endsWith("Controller.java"))
                        .filter(Files::isRegularFile).toList());
            }
        }
        if (files.isEmpty()) throw new IllegalStateException("No CDS page class found");
        return files.stream().sorted();
    }

    /** The compiled classes, in the same order and not initialised. */
    static List<Class<?>> all() throws IOException {
        try (Stream<Path> sources = sources()) {
            return sources.<Class<?>>map(CdsTransferPageClasses::load).toList();
        }
    }

    private static Class<?> load(Path source) {
        String name = DEMOGRAPHIC.relativize(source).toString().replaceAll("[/\\\\]", ".").replaceAll("\\.java$", "");
        try {
            return Class.forName(CdsTransferPageClasses.class.getPackageName() + "." + name, false,
                    CdsTransferPageClasses.class.getClassLoader());
        } catch (ClassNotFoundException missing) {
            throw new IllegalStateException("No class for " + source, missing);
        }
    }
}
