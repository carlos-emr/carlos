/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.lab;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The lab value history popup (DisplayLabValue.jsp) reads the rows {@code CommonLabTestValues.findValuesForTest}
 * returns. BCP results are Hashtables; the page cast every row to HashMap, so a BCP history failed with a
 * ClassCastException (CodeRabbit on #7019).
 *
 * @since 2026-12-08
 */
@DisplayName("Lab value history rows")
@Tag("unit")
@Tag("lab")
class DisplayLabValueJspRegressionTest {

    @Test
    @DisplayName("should read each history row as a Map, whatever Map the lab type returns")
    void shouldReadRowsAsMaps_forHashtableBackedBcpResults() throws IOException {
        String source = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/lab/DisplayLabValue.jsp"), StandardCharsets.UTF_8);

        assertThat(source).doesNotContainPattern("\\(\\s*HashMap\\s*\\)\\s*list\\.get");
        assertThat(source).contains("ArrayList<Map<String, Serializable>> list = CommonLabTestValues.findValuesForTest(");
        assertThat(source).contains("Map<String, Serializable> hMap = list.get(k);");
    }
}
