/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.lab.ca.all.pageUtil;

import java.nio.file.Files;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Uploads the same file twice from the HL7 Lab Upload page, first under a wrong lab type, so the
 * second attempt meets exactly what the first one left behind.
 *
 * @since 2026-12-24
 */
@Tag("integration")
@Tag("lab")
@Tag("upload")
class InsideLabUploadWrongTypeIntegrationTest extends LabUploadPageTestBase {
    /** One order with two results, which the MDS reader does not find in any HL7 version. */
    private String report(String version) {
        return "MSH|^~\\&|SYNTHETIC|QALAB|CARLOS|TEST|20260310080000||ORU^R01|" + fileName + "|P|" + version + "\r\n"
                + "PID|1||9999999999||FAKE^UPLOAD||19800102|F\r\n"
                + "OBR|1||FAKE1|CHEM^Synthetic panel|||20260310080000\r\n"
                + "OBX|1|NM|QAGLU^Glucose||31.4|mmol/L|^4.0-6.0|HH|||F\r\n"
                + "OBX|2|ST|QANOTE^Remark||FAKE remark||||||F\r\n";
    }

    @ParameterizedTest
    @CsvSource({"2.2,MDS,ALPHA", "2.4,MDS,CML"})
    void shouldFileTheReport_whenItIsSentAgainUnderTheRightType(String version, String wrongType, String rightType)
            throws Exception {
        assertThat(upload(wrongType, report(version))).as("a reader that finds no result").isEqualTo("INVALID");
        assertNothingLeftBehind();

        assertThat(upload(rightType, report(version))).as("the same file under the right type").isEqualTo("COMPLETED");
        assertThat(storedMessages()).singleElement()
                .satisfies(message -> assertThat(message.getType()).isEqualTo(rightType));
        assertThat(recordedFiles()).isEqualTo(1);
        try (var copies = Files.list(documentDir)) {
            assertThat(copies).as("the original stays in the document folder").singleElement()
                    .satisfies(copy -> assertThat(Files.readString(copy)).isEqualTo(report(version)));
        }
    }

    @Test
    void shouldAcceptTheReport_whenItsTestsAreStillPending() throws Exception {
        String pending = report("2.4").replace("31.4", "").replace("FAKE remark", " ");
        assertThat(upload("ALPHA", pending)).as("there is no value to lose").isEqualTo("COMPLETED");
    }

    @ParameterizedTest
    @ValueSource(strings = {"<Messages><Message>FAKE text, not a lab report</Message></Messages>",
            "FAKE text, not a lab report", " \n", "PID|1||9999999999||FAKE^UPLOAD||19800102|F\r\n"})
    void shouldRefuseTheFile_whenItHoldsNoLabMessage(String content) throws Exception {
        assertThat(upload("OTHER", content)).isEqualTo("INVALID");
        assertNothingLeftBehind();
    }

    @Test
    void shouldNameTheFirstUpload_whenTheFileIsAlreadyStored() throws Exception {
        assertThat(upload("ALPHA", report("2.2"))).isEqualTo("COMPLETED");
        assertThat(result.first()).as("a new file has no first upload").isNull();

        assertThat(upload("MEDITECH", report("2.2"))).as("a stored report is not replaced").isEqualTo("EXISTS");
        assertThat(result.first().labType()).isEqualTo("ALPHA");
        assertThat(storedMessages()).singleElement()
                .satisfies(message -> assertThat(message.getType()).isEqualTo("ALPHA"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"EXCELLERIS", "SIOUX", "OTHER"})
    void shouldNameOnlyTheDate_whenTheFirstTypeHasNoReaderOfItsOwn(String firstType) throws Exception {
        assertThat(upload(firstType, report("2.4"))).isEqualTo("COMPLETED");

        assertThat(upload("CML", report("2.4"))).isEqualTo("EXISTS");
        assertThat(result.first().uploadedOn()).isNotNull();
        assertThat(result.first().labType()).as("the chosen type is not stored, so none is named").isNull();
    }
}
