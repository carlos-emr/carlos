/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.test.xml;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Compares XML text with golden files frozen from the JDOM 2 output, byte for byte.
 *
 * <p>Goldens live in {@code src/test/resources/xml/tree-parity/} and are never edited by hand. With
 * {@code -Dcarlos.xmlGolden.write=true} a golden is written from the actual text and the test then
 * fails, so a write run can never pass.
 *
 * @since 2026-12-21
 */
public final class XmlGoldens {

    private static final String WRITE_PROPERTY = "carlos.xmlGolden.write";
    private static final String RESOURCE_DIRECTORY = "xml/tree-parity/";
    private static final String SOURCE_DIRECTORY = "src/test/resources/" + RESOURCE_DIRECTORY;
    private static final String RERUN = "golden written; rerun without the flag";

    private XmlGoldens() {
    }

    /**
     * Asserts that {@code actual} equals the golden file {@code goldenName}.
     *
     * @param goldenName file name under {@code xml/tree-parity/}
     * @param actual the text produced by the code under test
     */
    public static void assertMatches(String goldenName, String actual) {
        if (Boolean.getBoolean(WRITE_PROPERTY)) {
            write(goldenName, actual);
            fail(RERUN + ": " + goldenName);
        }
        try (InputStream in = XmlGoldens.class.getResourceAsStream("/" + RESOURCE_DIRECTORY + goldenName)) {
            if (in == null) {
                fail("missing golden " + goldenName + "; run once with -D" + WRITE_PROPERTY + "=true, then " + RERUN);
            }
            String expected = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            assertThat(actual).as("golden %s", goldenName).isEqualTo(expected);
        } catch (IOException e) {
            throw new IllegalStateException("cannot read golden " + goldenName, e);
        }
    }

    private static void write(String goldenName, String actual) {
        Path target = Path.of(SOURCE_DIRECTORY + goldenName);
        try {
            Files.createDirectories(target.getParent());
            Files.write(target, actual.getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException("cannot write golden " + goldenName, e);
        }
    }
}
