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

    private static final Path POPUP = Path.of("src/main/webapp/WEB-INF/jsp/calendar/oscarCalendarPopup.jsp");

    @Test
    @DisplayName("should look the opener's field up and set its value in the popup")
    void shouldSetFieldValue_inCalendarPopup() throws IOException {
        String popup = Files.readString(POPUP, StandardCharsets.UTF_8);
        int start = popup.indexOf("function typeCaisiDate(");
        String function = popup.substring(start, popup.indexOf("//-->", start));

        assertThat(function).contains("doc.forms.namedItem(form_name)")
                .contains("form.elements.namedItem(element_name)")
                .contains("field.value = year1 + \"-\" + month1 + \"-\" + day1;")
                .doesNotContain("eval(");
    }
}
