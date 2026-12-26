/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.lab.ca.all.pageUtil;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Uploads lab reports wrapped in XML under the types that the general reader handles.
 *
 * @since 2026-12-24
 */
@Tag("integration")
@Tag("lab")
@Tag("upload")
class InsideLabUploadXmlIntegrationTest extends LabUploadPageTestBase {

    private String message(int number, String version, String lineBreak) {
        return String.join(lineBreak,
                "<Message>MSH|^~\\&amp;|SYNTHETIC|QALAB|CARLOS|TEST|20260310080000||ORU^R01|" + number + fileName + "|P|" + version,
                "PID|1||9999999999||FAKE^UPLOAD||19800102|F",
                "OBR|1||FAKE" + number + "|CHEM^Synthetic panel|||20260310080000",
                "OBX|1|NM|QAGLU^Glucose||31.4|mmol/L|^4.0-6.0|HH|||F", "</Message>");
    }

    static Stream<Arguments> typesAndLineBreaks() {
        // XML turns a carriage return typed as itself into a line feed, but keeps an escaped one.
        return Stream.of("&#13;", "&#xD;", "&#13;&#10;", "&#10;", "\r", "\n", "\r\n").flatMap(lineBreak -> Stream.of(
                // The general reader files a report under the name of the page that sent it, as it does for plain text.
                Arguments.of("OTHER", "2.4", "InsideLabUpload2Action", lineBreak),
                Arguments.of("ALPHA", "2.2", "ALPHA", lineBreak)));
    }

    @ParameterizedTest
    @MethodSource("typesAndLineBreaks")
    void shouldFileEveryReport_forEveryLineBreak(String type, String version, String storedType, String lineBreak)
            throws Exception {
        assertThat(upload(type, "<Messages>" + message(1, version, lineBreak) + message(2, version, lineBreak) + "</Messages>"))
                .isEqualTo("COMPLETED");

        assertThat(storedMessages()).hasSize(2).allSatisfy(message -> {
            assertThat(message.getType()).isEqualTo(storedType);
            assertThat(new String(Base64.getDecoder().decode(message.getBase64EncodedeMessage()), StandardCharsets.UTF_8))
                    .startsWith("MSH|^~\\&|SYNTHETIC").contains("PID|1||9999999999||FAKE^UPLOAD");
        });
    }

    @Test
    void shouldFileEachReportOnce_whenTheFileHasFurtherElements() throws Exception {
        assertThat(upload("ALPHA", "<Export><Messages>" + message(1, "2.2", "&#13;") + message(2, "2.2", "&#10;")
                + "</Messages><Remark/></Export>")).isEqualTo("COMPLETED");

        assertThat(storedMessages()).hasSize(2);
    }

    @ParameterizedTest
    @ValueSource(strings = {"OTHER", "ALPHA"})
    void shouldLeaveNothingBehind_whenTheFileHoldsNoReport(String type) throws Exception {
        assertThat(upload(type, "<Messages><Message>FAKE text&#13;PIDGEON, not a lab report</Message></Messages>"))
                .isEqualTo("INVALID");
        assertNothingLeftBehind();
    }
}
