/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The consultation form shows the patient address as plain text with one line per part (#6946). All
 * of it is HTML-encoded first and only then are its line endings turned into line breaks, so markup
 * typed into an address stays text. The line breaks are made in one pass over every kind of line
 * ending; the browser check consultation-correctness asserts the rendered lines.
 *
 * @since 2026-12-08
 */
@DisplayName("Consultation form patient address")
@Tag("unit")
@Tag("consultation")
class ConsultationAddressJspRegressionTest {

    private static final Path PAGE =
            Path.of("src/main/webapp/WEB-INF/jsp/encounter/oscarConsultationRequest/ConsultationFormRequest.jsp");

    @Test
    @DisplayName("should encode the whole address before breaking every line, whatever its line ending")
    void shouldEncodeThenBreakEveryLine_forTheDisplayedAddress() throws IOException {
        String source = Files.readString(PAGE, StandardCharsets.UTF_8);

        assertThat(source)
                .contains("${carlos:forHtmlContentWithBreaks(page.patientAddress)}")
                .doesNotContainPattern("getPatientAddress\\(\\)\\s*\\)?\\.replace\\(");
        assertThat(io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlContentWithBreaks(
                "12 Main St\r\nApt 4\rSt. John's <tag>\nNL"))
                .isEqualTo("12 Main St<br/>Apt 4<br/>St. John's &lt;tag&gt;<br/>NL");
    }
}
