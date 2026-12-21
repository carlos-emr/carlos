/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.test.support;

import java.nio.file.Files;
import java.nio.file.Path;

/** Locates checked-in fixture directories when tests run from Maven or an IDE. */
public final class ProjectTestPaths {
    private ProjectTestPaths() {}

    public static Path directory(String relativePath) {
        Path start = Path.of(System.getProperty("basedir", System.getProperty("user.dir"))).toAbsolutePath().normalize();
        Path current = start;
        for (int checked = 0; current != null && checked < 6; checked++) {
            Path candidate = current.resolve(relativePath);
            if (Files.isRegularFile(current.resolve("pom.xml")) && Files.isDirectory(candidate)) return candidate;
            current = current.getParent();
        }
        throw new IllegalStateException("Cannot locate project directory " + relativePath + " from " + start);
    }
}
