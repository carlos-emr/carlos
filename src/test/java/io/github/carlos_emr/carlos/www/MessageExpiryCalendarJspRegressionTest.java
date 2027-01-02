/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.www;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies the {@code calendar/oscarCalendarPopup} date picker looks up the opener's form and
 * field without {@code eval(...)}.
 */
@DisplayName("Calendar popup field setter regression")
@Tag("unit")
@Tag("regression")
class MessageExpiryCalendarJspRegressionTest {

    private static final Path POPUP_JS = Path.of("src/main/webapp/js/calendar/carlosCalendarPopup.js");

    @Test
    @DisplayName("should look the opener's field up and set its value in the popup")
    void shouldSetFieldValue_inCalendarPopup() throws IOException {
        String script = Files.readString(POPUP_JS, StandardCharsets.UTF_8);
        int start = script.indexOf("function typeCaisiDate(");
        int end = script.indexOf("carlosPage.start(", start);
        String function = script.substring(start, end);

        assertThat(function).contains("doc.forms.namedItem(formName)")
                .contains("form.elements.namedItem(elementName)")
                .contains("field.value = year1 + '-' + month1 + '-' + day1;")
                .doesNotContain("eval(");
    }
}
