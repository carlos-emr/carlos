/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.demographic.cdsexport.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportDataSummaryPlanner.Group;
import io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportDataSummaryPlanner.Row;
import io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportDataSummaryPlanner.Storage;
import io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportDataSummaryPlanner.Value;
import io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportDataSummaryRegistry.Kind;
import io.github.carlos_emr.carlos.demographic.cdsexport.support.CdsExportMappingReviewException;
import io.github.carlos_emr.carlos.documentManager.htmlpdf.service.HtmlPdfTestServices;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The data-summary document: exact, encoded, distinct NULL/empty, whole long text, binaries. */
@Tag("unit")
@Tag("cds-export")
class CdsExportDataSummaryHtmlComposerUnitTest {
    private static final byte[] PNG =
            Base64.getDecoder()
                    .decode(
                            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==");

    private static final CdsExportDataSummaryHtmlComposer.Patient PATIENT =
            CdsExportDataSummaryHtmlComposer.Patient.of(
                    Map.of(
                            "demographic_no", "27",
                            "last_name", "Fixture",
                            "first_name", "Synthetic <b>",
                            "year_of_birth", "1980",
                            "month_of_birth", "02",
                            "date_of_birth", "29",
                            "sex", "F",
                            "hin", "9876543217",
                            "ver", "AB",
                            "hc_type", "ON"));

    private static Value binary(byte[] bytes) throws Exception {
        return new Value(
                Storage.BINARY,
                null,
                bytes.length,
                HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)),
                bytes);
    }

    private static Group group(String table, Kind kind, Map<String, Value> values) {
        return new Group(kind, table, "5", List.of(new Row(table, "00000000000000000005", values)), 0, 0, null, false);
    }

    @Test
    void shouldEncodeEveryValue_andKeepSqlNullDistinctFromEmptyAndFromStoredMarkerText() {
        var values = new LinkedHashMap<String, Value>();
        values.put("message", Value.text("<script>alert('x')</script> & \"quoted\"\r\nline two"));
        values.put("priority", Value.sqlNull());
        values.put("status", Value.text(""));
        values.put("task_assigned_to", Value.text("no value (SQL NULL)"));
        values.put("tickler_no", Value.text("5"));
        String html = new CdsExportDataSummaryHtmlComposer().compose(group("tickler", Kind.TICKLER, values), PATIENT);
        assertThat(html)
                .contains("<title>CARLOS data summary: Tickler</title>")
                .contains("not an original document")
                .contains("&lt;script&gt;alert('x')&lt;/script&gt; &amp; \"quoted\"\r\nline two")
                .doesNotContain("<script>")
                .contains("Synthetic &lt;b&gt;")
                .contains("1980-02-29")
                .contains("9876543217 version AB (ON)")
                .contains("<span class=\"name\">priority</span> <span class=\"state\">no value (SQL NULL)</span>")
                .contains("<span class=\"name\">status</span> <span class=\"state\">empty</span>")
                // Stored text that reads like a marker is still a value with its own length.
                .contains("<span class=\"name\">task_assigned_to</span> <span class=\"state\">19 characters</span>");
        assertThat(new CdsExportDataSummaryHtmlComposer().compose(group("tickler", Kind.TICKLER, values), PATIENT))
                .isEqualTo(html);
    }

    /** The page prints a value exactly as stored, so a UTC value has to say that it is one. */
    @Test
    void shouldSayThatAnEReferralTimeIsUtc_besideTheStoredValue() {
        for (var column : Map.of(
                "ereferral_request", "created_at",
                "ereferral_communication", "sent_at",
                "ereferral_questionnaire_response", "authored_at").entrySet()) {
            var values = new LinkedHashMap<String, Value>();
            values.put(column.getValue(), Value.text("2026-12-25 01:30:00.123"));
            values.put("status", Value.text("active"));
            assertThat(new CdsExportDataSummaryHtmlComposer()
                            .compose(group(column.getKey(), Kind.EREFERRAL, values), PATIENT))
                    .as(column.getKey())
                    .contains("<span class=\"name\">" + column.getValue()
                            + "</span> <span class=\"state\">23 characters, date and time in UTC</span>"
                            + "<div class=\"value\">2026-12-25 01:30:00.123</div>")
                    .contains("<span class=\"name\">status</span> <span class=\"state\">6 characters</span>");
        }
        var local = new LinkedHashMap<String, Value>();
        local.put("service_date", Value.text("2024-03-10 09:30:00"));
        assertThat(new CdsExportDataSummaryHtmlComposer().compose(group("tickler", Kind.TICKLER, local), PATIENT))
                .contains("<span class=\"state\">19 characters</span>")
                .doesNotContain("UTC");
    }

    @Test
    void shouldPrintLongTextWhole_andEmbedOnlyRealImages() throws Exception {
        String longText = "Whole clinical narrative 😀 ".repeat(20_000) + "END-OF-TEXT";
        var values = new LinkedHashMap<String, Value>();
        values.put("contents", binary(Base64.getEncoder().encode(PNG)));
        values.put("image_data", Value.text(longText));
        values.put("image_id", Value.text("5"));
        String html = new CdsExportDataSummaryHtmlComposer().compose(group("client_image", Kind.PATIENT_PHOTO, values), PATIENT);
        assertThat(html)
                .contains("END-OF-TEXT")
                .contains(longText.substring(0, 1000))
                .contains("Image (decoded from the stored Base64):")
                .contains("src=\"data:image/png;base64," + Base64.getEncoder().encodeToString(PNG) + "\"");
        var opaque = new LinkedHashMap<String, Value>();
        byte[] serialized = "not an image".getBytes(StandardCharsets.UTF_8);
        opaque.put("allergies", binary(serialized));
        opaque.put("id", Value.text("5"));
        String bpmh = new CdsExportDataSummaryHtmlComposer().compose(group("formBPMH", Kind.ENCOUNTER_FORM, opaque), PATIENT);
        assertThat(bpmh)
                .contains("binary, 12 bytes, SHA-256 " + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(serialized)))
                .doesNotContain("<img");
    }

    @Test
    void shouldDecodeAStoredBase64EmailBody_whenItIsText() throws Exception {
        var values = new LinkedHashMap<String, Value>();
        values.put("body", binary(Base64.getEncoder().encode("Café results <ok>".getBytes(StandardCharsets.UTF_8))));
        values.put("encryptedMessage", new Value(Storage.BINARY, null, 0, HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(new byte[0])), null));
        values.put("id", Value.text("5"));
        String html = new CdsExportDataSummaryHtmlComposer().compose(group("emailLog", Kind.EMAIL, values), PATIENT);
        assertThat(html)
                .contains("Text decoded from the stored Base64 (17 characters):")
                .contains("Café results &lt;ok&gt;")
                .contains("<span class=\"name\">encryptedMessage</span> <span class=\"state\">empty (binary, 0 bytes)</span>");
    }

    @Test
    void shouldWithholdEmailCredentials_whileStatingThatAValueIsHeld() {
        var values = new LinkedHashMap<String, Value>();
        values.put("subject", Value.text("Your results"));
        values.put("password", Value.text("S3cret-Pa55"));
        values.put("passwordClue", Value.text("Your clinic hint 4417"));

        String html =
                new CdsExportDataSummaryHtmlComposer()
                        .compose(group("emailLog", Kind.EMAIL, values), PATIENT);

        assertThat(html)
                .contains("Your results")
                .doesNotContain("S3cret-Pa55", "hint 4417", "11 characters")
                .containsSubsequence(
                        "password",
                        "value withheld: an e-mail access credential is not exported",
                        "passwordClue",
                        "value withheld: an e-mail access credential is not exported");
    }

    @Test
    void shouldStateAnEmptyCredential_asItDoesAnyEmptyField() {
        var values = new LinkedHashMap<String, Value>();
        values.put("password", Value.sqlNull());
        values.put("passwordClue", Value.text(""));

        String html =
                new CdsExportDataSummaryHtmlComposer()
                        .compose(group("emailLog", Kind.EMAIL, values), PATIENT);

        assertThat(html).contains("no value (SQL NULL)", "empty").doesNotContain("withheld");
    }

    /** Runs {@code body} with a fresh signature key, restoring the key and its cached spec. */
    private static void withSignatureKey(String key, ThrowingRunnable body) throws Exception {
        var props = io.github.carlos_emr.CarlosProperties.getInstance();
        String name = io.github.carlos_emr.carlos.utility.EncryptionUtils.SECRET_KEY_ENV_VAR;
        boolean had = props.containsKey(name);
        Object previousKey = props.get(name);
        var specField =
                io.github.carlos_emr.carlos.utility.EncryptionUtils.class.getDeclaredField("SECRET_KEY_SPEC");
        specField.setAccessible(true);
        Object previousSpec = specField.get(null);
        try {
            props.setProperty(name, key);
            io.github.carlos_emr.carlos.utility.EncryptionUtils.prepareSecretKeySpec();
            body.run();
        } finally {
            if (had) props.put(name, previousKey);
            else props.remove(name);
            specField.set(null, previousSpec);
        }
    }

    @FunctionalInterface
    private interface ThrowingRunnable {
        void run() throws Exception;
    }

    private static Map<String, Value> signatureRow(byte[] stored) throws Exception {
        var values = new LinkedHashMap<String, Value>();
        values.put("ModuleType", Value.text("CONSULTATION"));
        values.put("id", Value.text("5"));
        values.put("signatureImage", binary(stored));
        return values;
    }

    @Test
    void shouldShowTheDecryptedImage_whenTheStoredSignatureIsEncrypted() throws Exception {
        withSignatureKey(io.github.carlos_emr.carlos.utility.EncryptionUtils.generateSecretKey(), () -> {
            byte[] encrypted = io.github.carlos_emr.carlos.utility.EncryptionUtils.encrypt(PNG);
            String html = new CdsExportDataSummaryHtmlComposer()
                    .compose(group("DigitalSignature", Kind.DIGITAL_SIGNATURE, signatureRow(encrypted)), PATIENT);
            // The stored value is accounted for exactly; only the decrypted image is shown.
            assertThat(html)
                    .contains("binary, " + encrypted.length + " bytes, SHA-256 "
                            + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(encrypted)))
                    .contains("Stored encrypted. The signature image, decrypted as CARLOS EMR prints it:")
                    .contains("src=\"data:image/png;base64," + Base64.getEncoder().encodeToString(PNG) + "\"")
                    .doesNotContain(Base64.getEncoder().encodeToString(encrypted));
        });
    }

    @Test
    void shouldNameTheSignatureUnavailable_whenTheStoredSignatureCannotBeDecrypted() throws Exception {
        byte[][] encrypted = new byte[1][];
        withSignatureKey(io.github.carlos_emr.carlos.utility.EncryptionUtils.generateSecretKey(),
                () -> encrypted[0] = io.github.carlos_emr.carlos.utility.EncryptionUtils.encrypt(PNG));
        withSignatureKey(io.github.carlos_emr.carlos.utility.EncryptionUtils.generateSecretKey(), () -> {
            String html = new CdsExportDataSummaryHtmlComposer()
                    .compose(group("DigitalSignature", Kind.DIGITAL_SIGNATURE, signatureRow(encrypted[0])), PATIENT);
            assertThat(html)
                    .contains(CdsExportDataSummaryHtmlComposer.SIGNATURE_UNDECRYPTABLE)
                    .contains("SIGNATURE_UNAVAILABLE")
                    .doesNotContain("<img");
        });
    }

    @Test
    void shouldNeverShowUndecryptableBytesAsAnImage_whenTheyOnlyStartLikeOne() throws Exception {
        // Not ciphertext of this key, and starting with a JPEG signature: not a readable image.
        byte[] lookalike = new byte[64];
        lookalike[0] = (byte) 0xFF;
        lookalike[1] = (byte) 0xD8;
        lookalike[2] = (byte) 0xFF;
        withSignatureKey(io.github.carlos_emr.carlos.utility.EncryptionUtils.generateSecretKey(), () -> {
            String html = new CdsExportDataSummaryHtmlComposer()
                    .compose(group("DigitalSignature", Kind.DIGITAL_SIGNATURE, signatureRow(lookalike)), PATIENT);
            assertThat(html).contains("SIGNATURE_UNAVAILABLE").doesNotContain("<img");
            // A legacy row stored unencrypted that is a real image is shown, and labelled so.
            String legacy = new CdsExportDataSummaryHtmlComposer()
                    .compose(group("DigitalSignature", Kind.DIGITAL_SIGNATURE, signatureRow(PNG)), PATIENT);
            assertThat(legacy)
                    .contains("Stored unencrypted by an earlier release. The signature image as stored:")
                    .contains("src=\"data:image/png;base64," + Base64.getEncoder().encodeToString(PNG) + "\"");
        });
    }

    @Test
    void shouldHoldTheRecordToItsImage_whenTheSignatureIsEmbedded() throws Exception {
        var group = group("DigitalSignature", Kind.DIGITAL_SIGNATURE, signatureRow(new byte[] {1, 2, 3}));
        // A captured signature counts as an image, so losing it in the render holds the patient.
        assertThat(group.hasImage()).isTrue();
    }

    @Test
    void shouldRenderAValidatedPdf_throughTheBundledFontRenderer() throws Exception {
        var values = new LinkedHashMap<String, Value>();
        values.put("contents", binary(PNG));
        values.put("image_id", Value.text("5"));
        values.put("image_type", Value.text("png"));
        values.put("update_date", Value.text("2024-01-02 03:04:05"));
        var service = new CdsExportDataSummaryPdfService(HtmlPdfTestServices.newService());
        byte[] pdf = service.render(group("client_image", Kind.PATIENT_PHOTO, values), PATIENT);
        assertThat(new String(pdf, 0, 5, StandardCharsets.US_ASCII)).isEqualTo("%PDF-");
        try (var document = Loader.loadPDF(pdf)) {
            assertThat(document.getNumberOfPages()).isPositive();
            String text = new PDFTextStripper().getText(document);
            assertThat(text).contains("CARLOS data summary: Patient photo").contains("not an original");
        }
        // A check of the exporter's own output: every caller answers it with the next rung of
        // the render (the notice page, then HTML), never with a hold.
        assertThatThrownBy(() -> CdsExportDataSummaryPdfService.requirePdf("<html>".getBytes(StandardCharsets.US_ASCII)))
                .isInstanceOf(java.io.IOException.class)
                .isNotInstanceOf(CdsExportMappingReviewException.class)
                .hasMessage("CDS_EXPORT_DATA_SUMMARY_PDF_INVALID");
        assertThatThrownBy(() -> CdsExportDataSummaryPdfService.requirePdf("%PDF-1.7 truncated".getBytes(StandardCharsets.US_ASCII)))
                .hasMessage("CDS_EXPORT_DATA_SUMMARY_PDF_INVALID");
    }
}
