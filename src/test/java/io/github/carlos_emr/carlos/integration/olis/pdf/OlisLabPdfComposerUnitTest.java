/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.olis.pdf;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.carlos_emr.carlos.documentManager.data.LabAttachmentReference;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.ConsentWarning;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.ObservationRecord;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.OrganizationInfo;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.PatientSnapshot;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.PractitionerInfo;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.ReportStatus;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.SourceTransport;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.TestRequestRecord;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.OlisHl7DisplayHandler;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.parser.PdfTextExtractor;

/**
 * Unit tests for {@link OlisLabPdfComposer} verifying OpenPDF 3.0.5 + {@code PdfFonts}
 * Unicode/French/CJK rendering, abnormal/critical sections, sensitive consent-override banner,
 * microbiology indentation, blocked-value masking, and {@code #857} consultation attachment parity.
 *
 * @since 2026-12-20
 */
@Tag("unit")
@Tag("olis")
@DisplayName("Track 2 Batch 10c — OlisLabPdfComposer OpenPDF 3.0.5 & Unicode Rendering")
class OlisLabPdfComposerUnitTest {

    private final OlisLabPdfComposer composer = new OlisLabPdfComposer();

    @Test
    void shouldComposeReadableUnicodeAndCjkPdf_withAllOntarioMdSections(@TempDir Path tempDir) throws Exception {
        OlisNormalizedReport report = buildRichSyntheticReport(true);
        Instant printedAt = Instant.parse("2026-12-20T15:30:00Z");

        byte[] pdfBytes = composer.compose(report, printedAt);

        assertThat(pdfBytes).startsWith("%PDF-".getBytes(StandardCharsets.US_ASCII));
        Path outputFile = tempDir.resolve("fake-olis-report.pdf");
        Files.write(outputFile, pdfBytes);
        assertThat(Files.size(outputFile)).isEqualTo(pdfBytes.length);

        try (PdfReader reader = new PdfReader(pdfBytes)) {
            assertThat(reader.getNumberOfPages()).isGreaterThanOrEqualTo(1);
            StringBuilder extracted = new StringBuilder();
            PdfTextExtractor extractor = new PdfTextExtractor(reader);
            for (int page = 1; page <= reader.getNumberOfPages(); page++) {
                extracted.append(extractor.getTextFromPage(page)).append('\n');
            }
            String text = extracted.toString().replaceAll("\\s+", " ");
            assertThat(text)
                    .contains("FAKE-TREMBLAY")
                    .contains("FAKE-PGN-PDF-001")
                    .contains("SENSITIVE CONSENT OVERRIDE")
                    .contains("TR10001-1")
                    .contains("6.9")
                    .contains("Escherichia coli")
                    .contains("Ampicillin");
        }

        byte[] unoverriddenPdf = composer.compose(buildRichSyntheticReport(false), printedAt);
        try (PdfReader reader = new PdfReader(unoverriddenPdf)) {
            StringBuilder extracted = new StringBuilder();
            PdfTextExtractor extractor = new PdfTextExtractor(reader);
            for (int page = 1; page <= reader.getNumberOfPages(); page++) {
                extracted.append(extractor.getTextFromPage(page)).append('\n');
            }
            String text = extracted.toString().replaceAll("\\s+", " ");
            assertThat(text)
                    .contains(OlisNormalizedReport.BLOCKED_RESULT_PLACEHOLDER)
                    .doesNotContain("FAKE-SECRET-BLOCKED-VAL")
                    .doesNotContain("SENSITIVE CONSENT OVERRIDE");
        }

        LabAttachmentReference attachmentRef = LabAttachmentReference.stored("HL7", 4242);
        assertThat(attachmentRef.source()).isEqualTo("HL7");
        assertThat(attachmentRef.id()).isEqualTo(4242);
        assertThat(attachmentRef.key()).isEqualTo("HL7:4242");
    }

    @Test
    void shouldComposePdfFromInitializedHandler_andRejectUninitializedHandler() throws Exception {
        OlisHl7DisplayHandler uninitialized = new OlisHl7DisplayHandler();
        assertThatThrownBy(() -> composer.composeFromHandler(uninitialized, Instant.now()))
                .isInstanceOf(IllegalArgumentException.class);

        String hl7 = "MSH|^~\\&|OLIS|FAKE-LAB|CARLOS|FAKE-CLINIC|20261220100000-0500||ORU^R01|FAKE-PDF-H-1|P|2.5.1\r"
                + "PID|1||9999999988^ON^^JHN^ON||FAKE-HANDLER^FAKE-PT||19800101|F\r"
                + "ORC|RE|FAKE-P1|FAKE-F1|FAKE-PGN-H1||CM\r"
                + "OBR|1|FAKE-P1|FAKE-F1|TR10001-1^Glucose^HL79901|||20261220080000-0500|||||||||||||||20261220090000-0500||CH|F\r"
                + "OBX|1|NM|14749-6^Glucose^LN|1|5.1|mmol/L|3.6 - 6.0|N|||F\r";
        OlisHl7DisplayHandler handler = new OlisHl7DisplayHandler();
        handler.init(hl7);

        byte[] pdfBytes = composer.composeFromHandler(handler, Instant.parse("2026-12-20T16:00:00Z"));
        assertThat(pdfBytes).startsWith("%PDF-".getBytes(StandardCharsets.US_ASCII));
        try (PdfReader reader = new PdfReader(pdfBytes)) {
            assertThat(reader.getNumberOfPages()).isEqualTo(1);
        }
    }

    @Test
    void shouldMaskChildObservationsUnderBlockedTestRequestOrPatient_whenNoOverrideApplied() throws Exception {
        PatientSnapshot normalPatient = new PatientSnapshot(
                "9999999902", "ON", "FAKE-MRN-2", "FAKE-HOSP",
                "FAKE-PARENTBLK", "FAKE-PT", "", "1986-04-12", "F", false, List.of());
        PatientSnapshot blockedPatient = new PatientSnapshot(
                "9999999903", "ON", "FAKE-MRN-3", "FAKE-HOSP",
                "FAKE-PTBLK", "FAKE-PT", "", "1986-04-12", "F", true, List.of());

        ObservationRecord unflaggedChild = new ObservationRecord(
                "2823-3", "Potassium", "LN", "1", "NM", "FAKE-LEAK-CHILD-VAL", "mmol/L",
                "3.5 - 5.1", "HH", "F", "2026-12-20T09:00:00Z", "FAKE-LAB",
                false, false, List.of(), List.of());

        TestRequestRecord blockedReq = new TestRequestRecord(
                "TR10001-1", "Blocked Panel", "HL79901", "FAKE-F-BLK", "FAKE-P-BLK",
                "2026-12-20T08:00:00Z", "2026-12-20T09:00:00Z", "Serum", "", "F", "R",
                true, "FAKE-LAB", "FAKE-LAB", List.of(unflaggedChild), List.of());
        TestRequestRecord unblockedReq = new TestRequestRecord(
                "TR10002-1", "Unblocked Panel Under Blocked Patient", "HL79901", "FAKE-F-PTBLK", "FAKE-P-PTBLK",
                "2026-12-20T08:00:00Z", "2026-12-20T09:00:00Z", "Serum", "", "F", "R",
                false, "FAKE-LAB", "FAKE-LAB", List.of(unflaggedChild), List.of());

        OlisNormalizedReport reqBlockedReport = new OlisNormalizedReport(
                "FAKE-PGN-REQBLK", "FAKE-F-BLK", "FAKE-PGN-REQBLK", ReportStatus.FINAL,
                "2026-12-20T10:00:00Z", "2026-12-20T10:00:00Z", SourceTransport.FHIR_R4, "CH",
                normalPatient, null, null, null, List.of(), null, null, null, null, null,
                List.of(blockedReq), List.of(new ConsentWarning("320", "Blocked test request")),
                true, false, null);

        OlisNormalizedReport patientBlockedReport = new OlisNormalizedReport(
                "FAKE-PGN-PTBLK", "FAKE-F-PTBLK", "FAKE-PGN-PTBLK", ReportStatus.FINAL,
                "2026-12-20T10:00:00Z", "2026-12-20T10:00:00Z", SourceTransport.FHIR_R4, "CH",
                blockedPatient, null, null, null, List.of(), null, null, null, null, null,
                List.of(unblockedReq), List.of(new ConsentWarning("920", "Patient-level block")),
                true, false, null);

        Instant now = Instant.parse("2026-12-20T17:00:00Z");
        for (OlisNormalizedReport report : List.of(reqBlockedReport, patientBlockedReport)) {
            byte[] pdfBytes = composer.compose(report, now);
            try (PdfReader reader = new PdfReader(pdfBytes)) {
                StringBuilder extracted = new StringBuilder();
                PdfTextExtractor extractor = new PdfTextExtractor(reader);
                for (int page = 1; page <= reader.getNumberOfPages(); page++) {
                    extracted.append(extractor.getTextFromPage(page)).append('\n');
                }
                String text = extracted.toString().replaceAll("\\s+", " ");
                assertThat(text)
                        .contains(OlisNormalizedReport.BLOCKED_RESULT_PLACEHOLDER)
                        .doesNotContain("FAKE-LEAK-CHILD-VAL");
            }
        }
    }

    @Test
    void shouldPrintWhatTheRequisitionSaidApart_afterTheLaboratorysResults() throws Exception {
        OlisHl7DisplayHandler handler = new OlisHl7DisplayHandler();
        handler.init("MSH|^~\\&|OLIS|FAKE-LAB|CARLOS|FAKE-CLINIC|20261220100000-0500||ORU^R01|FAKE-PDF-Z-1|P|2.5.1\r"
                + "PID|1||9999999988^ON^^JHN^ON||FAKE-HANDLER^FAKE-PT||19800101|F\r"
                + "ORC|RE|FAKE-P1|FAKE-F1|FAKE-PGN-Z1||CM\r"
                + "OBR|1|FAKE-P1|FAKE-F1|TR10001-1^FAKE Panel^HL79901|||20261220080000-0500|||||||||||||||20261220090000-0500||CH|F\r"
                + "OBX|1|NM|3142-7^FAKE Weight stated^LN|1|70|kg||N|||Z\r"
                + "OBX|2|NM|14749-6^FAKE Glucose^LN|1|5.1|mmol/L|3.6 - 6.0|N|||F\r");

        try (PdfReader reader = new PdfReader(composer.composeFromHandler(handler, Instant.parse("2026-12-20T16:00:00Z")))) {
            assertThat(new PdfTextExtractor(reader).getTextFromPage(1).replaceAll("\\s+", " ")).containsSubsequence(
                    "FAKE Glucose", "Information given with the order", "FAKE Weight stated");
        }
    }

    @Test
    void shouldPrintClinicTimes_whenTheReportStatesUtc() throws Exception {
        TestRequestRecord timed = new TestRequestRecord(
                "TR10001-1", "FAKE Timed", "HL79901", "FAKE-F-1", "FAKE-P-1",
                "2026-12-18T02:15:00Z", "2026-12-18T04:45:00Z", "Serum", "", "F", "R",
                false, "FAKE-LAB", "FAKE-LAB", List.of(), List.of());
        OlisNormalizedReport report = new OlisNormalizedReport(
                "FAKE-PGN-UTC", "FAKE-F-1", "FAKE-PGN-UTC", ReportStatus.FINAL,
                "2026-12-18T13:00:00Z", "2026-12-18T13:00:00Z", SourceTransport.FHIR_R4, "CH",
                PatientSnapshot.EMPTY, null, null, null, List.of(), null, null, null, null, null,
                List.of(timed), List.of(), false, false, null);

        try (PdfReader reader = new PdfReader(composer.compose(report, Instant.parse("2026-12-20T17:00:00Z")))) {
            DateTimeFormatter clinic =
                    DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault());
            assertThat(new PdfTextExtractor(reader).getTextFromPage(1).replaceAll("\\s+", " "))
                    .contains("Issued: " + clinic.format(Instant.parse("2026-12-18T13:00:00Z")))
                    .contains("Collected: " + clinic.format(Instant.parse("2026-12-18T02:15:00Z")))
                    .contains("Received: " + clinic.format(Instant.parse("2026-12-18T04:45:00Z")));
        }
    }

    @Test
    void shouldLeaveOutAnAttachedPdf_whenTheResultIsBlocked() throws Exception {
        byte[] printed = composer.compose(
                attachmentReport(true, composer.compose(buildRichSyntheticReport(true), Instant.now())), Instant.now());

        try (PdfReader reader = new PdfReader(printed)) {
            assertThat(reader.getNumberOfPages()).isEqualTo(1);
            assertThat(new PdfTextExtractor(reader).getTextFromPage(1).replaceAll("\\s+", " "))
                    .contains(OlisNormalizedReport.BLOCKED_RESULT_PLACEHOLDER)
                    .doesNotContain("appended", "FAKE-TREMBLAY");
        }
    }

    @Test
    void shouldPrintTheReportAndSayWhatIsMissing_whenAnAttachmentCannotBePrinted() throws Exception {
        for (byte[] content : List.of(
                "%PDF-1.7 FAKE damaged file".getBytes(StandardCharsets.US_ASCII),
                "FAKE image bytes".getBytes(StandardCharsets.US_ASCII))) {
            byte[] printed = composer.compose(attachmentReport(false, content), Instant.now());

            try (PdfReader reader = new PdfReader(printed)) {
                assertThat(reader.getNumberOfPages()).isEqualTo(1);
                assertThat(new PdfTextExtractor(reader).getTextFromPage(1).replaceAll("\\s+", " "))
                        .contains("FAKE-PATHOLOGY", "attached document could not be printed")
                        .doesNotContain("appended");
            }
        }
    }

    @Test
    void shouldPrintEachReportOnItsOwnPages_withItsAttachmentBehindIt() throws Exception {
        OlisNormalizedReport plain = buildRichSyntheticReport(true);
        OlisNormalizedReport withDocument = attachmentReport(false, composer.compose(plain, Instant.now()));

        byte[] printed = composer.compose(List.of(plain, withDocument, plain, plain, withDocument), false, Instant.now());

        try (PdfReader reader = new PdfReader(printed)) {
            List<String> pages = new ArrayList<>();
            for (int page = 1; page <= reader.getNumberOfPages(); page++) {
                String text = new PdfTextExtractor(reader).getTextFromPage(page);
                pages.add(text.contains("FAKE-PGN-ED") ? "with document"
                        : text.contains("FAKE-PGN-PDF-001") ? "plain" : "unknown");
            }
            // The attached document of the example is a print of the plain report.
            assertThat(pages).containsExactly(
                    "plain", "with document", "plain", "plain", "plain", "with document", "plain");
        }
    }

    @Test
    void shouldSayWhoseReportItIs_onEveryPage() throws Exception {
        PatientSnapshot anna = new PatientSnapshot(
                "9999999905", "AB", "FAKE-MRN-5", "FAKE-HOSP",
                "FAKE-ÉLAN", "FAKE-Anna", "", "1986-04-12", "F", false, List.of());
        PatientSnapshot mei = new PatientSnapshot(
                "9999999906", "", "FAKE-MRN-6", "FAKE-HOSP",
                "FAKE-Li", "FAKE-美", "", "1991-10-03", "F", false, List.of());

        byte[] printed = composer.compose(
                List.of(longReport("FAKE-PGN-ANNA", anna), longReport("FAKE-PGN-MEI", mei)), false,
                Instant.now());

        try (PdfReader reader = new PdfReader(printed)) {
            List<String> pages = new ArrayList<>();
            for (int page = 1; page <= reader.getNumberOfPages(); page++) {
                pages.add(new PdfTextExtractor(reader).getTextFromPage(page).replaceAll("\\s+", " "));
            }
            assertThat(pages).hasSize(6);
            assertThat(pages.subList(0, 3)).allSatisfy(text -> assertThat(text)
                    .contains("FAKE-Anna FAKE-ÉLAN", "1986-04-12", "9999999905 AB", "FAKE-PGN-ANNA", "2026-12-18 08:00:00")
                    .doesNotContain("FAKE-PGN-MEI", "9999999906"));
            assertThat(pages.subList(3, 6)).allSatisfy(text -> assertThat(text)
                    .contains("美 FAKE-Li", "1991-10-03", "9999999906", "FAKE-PGN-MEI", "2026-12-18 08:00:00")
                    .doesNotContain("FAKE-PGN-ANNA", "9999999905"));
            // Each report counts its own pages; its first page has the whole block about the patient instead.
            assertThat(pages).extracting(text -> text.replaceAll(".*(Page \\d+ of this report).*", "$1"))
                    .satisfies(lines -> assertThat(List.of(lines.get(1), lines.get(2), lines.get(4), lines.get(5)))
                            .containsExactly("Page 2 of this report", "Page 3 of this report",
                                    "Page 2 of this report", "Page 3 of this report"));
            assertThat(List.of(pages.get(0), pages.get(3)))
                    .allSatisfy(text -> assertThat(text).doesNotContain("of this report"));
        }
    }

    @Test
    void shouldSayOnTheFirstPage_thatTheListIsIncomplete() throws Exception {
        OlisNormalizedReport plain = buildRichSyntheticReport(true);
        OlisNormalizedReport withDocument = attachmentReport(false, composer.compose(plain, Instant.now()));

        byte[] printed = composer.compose(List.of(withDocument, plain, plain), true, Instant.now());

        try (PdfReader reader = new PdfReader(printed)) {
            List<Boolean> said = new ArrayList<>();
            for (int page = 1; page <= reader.getNumberOfPages(); page++) {
                said.add(new PdfTextExtractor(reader).getTextFromPage(page).contains("INCOMPLETE LIST"));
            }
            assertThat(said).containsExactly(true, false, false, false);
            assertThat(new PdfTextExtractor(reader).getTextFromPage(1)).contains("FAKE-PGN-ED");
        }
    }

    @Test
    void shouldNotCopyTheFonts_forEveryReport() {
        OlisNormalizedReport report = buildRichSyntheticReport(true);

        int one = composer.compose(report, Instant.now()).length;
        int twenty = composer.compose(Collections.nCopies(20, report), false, Instant.now()).length;

        // One search can return 2000 reports, so the size of a print must follow the text and not the fonts.
        assertThat(twenty).isLessThan(2 * one);
    }

    @Test
    void shouldRefuseAPrint_withoutAnyReport() {
        assertThatThrownBy(() -> composer.compose(List.of(), false, Instant.now()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    /** A report with more results than two pages hold. */
    private static OlisNormalizedReport longReport(String number, PatientSnapshot patient) {
        List<ObservationRecord> results = IntStream.rangeClosed(1, 75).mapToObj(line -> new ObservationRecord(
                "FAKE-" + line, "FAKE Count", "LN", "1", "NM", "4.5", "g/L", "3.5 - 5.5", "", "F",
                "2026-12-18 08:00:00", "FAKE-LAB", false, false, List.of(), List.of())).toList();
        TestRequestRecord request = new TestRequestRecord(
                "TR10004-1", "FAKE Blood count", "HL79901", "FAKE-F-LONG", "FAKE-P-LONG",
                "2026-12-18 07:00:00", "2026-12-18 07:30:00", "Blood", "", "F", "R",
                false, "FAKE-LAB", "FAKE-LAB", results, List.of());
        return new OlisNormalizedReport(
                number, "FAKE-F-LONG", number, ReportStatus.FINAL,
                "2026-12-18 08:00:00", "2026-12-18 08:00:00", SourceTransport.FHIR_R4, "HEM",
                patient, null, null, null, List.of(), null, null, null, null, null,
                List.of(request), List.of(), false, false, null);
    }

    private static OlisNormalizedReport attachmentReport(boolean blocked, byte[] content) {
        ObservationRecord attached = new ObservationRecord(
                "60567-5", "FAKE-PATHOLOGY", "LN", "1", "ED",
                "^TEXT^PDF^Base64^" + Base64.getEncoder().encodeToString(content), "", "", "", "F",
                "2026-12-20T09:00:00Z", "FAKE-LAB", blocked, false, List.of(), List.of());
        TestRequestRecord request = new TestRequestRecord(
                "TR10003-1", "FAKE Pathology", "HL79901", "FAKE-F-ED", "FAKE-P-ED",
                "2026-12-20T08:00:00Z", "2026-12-20T09:00:00Z", "Tissue", "", "F", "R",
                false, "FAKE-LAB", "FAKE-LAB", List.of(attached), List.of());
        PatientSnapshot patient = new PatientSnapshot(
                "9999999904", "ON", "FAKE-MRN-4", "FAKE-HOSP",
                "FAKE-ATTACHED", "FAKE-PT", "", "1986-04-12", "F", false, List.of());
        return new OlisNormalizedReport(
                "FAKE-PGN-ED", "FAKE-F-ED", "FAKE-PGN-ED", ReportStatus.FINAL,
                "2026-12-20T10:00:00Z", "2026-12-20T10:00:00Z", SourceTransport.FHIR_R4, "SP",
                patient, null, null, null, List.of(), null, null, null, null, null,
                List.of(request), List.of(), blocked, false, null);
    }

    private static OlisNormalizedReport buildRichSyntheticReport(boolean overrideApplied) {
        PatientSnapshot patient = new PatientSnapshot(
                "9999999901", "ON", "FAKE-MRN-1", "FAKE-HOSP",
                "FAKE-TREMBLAY", "FAKE-ÉLODIE", "", "1984-05-14", "F", false,
                List.of("FAKE-PID-NOTE: Multilingual note — Évaluation / 臨床メモ"));
        PractitionerInfo ordering = new PractitionerInfo(
                "FAKE-1001", "MDL", "FAKE-DR-ORDER", "FAKE-ALEX", "", "Dr.", "", "MD", "", "ON");
        OrganizationInfo reportingLab = new OrganizationInfo("5003", "FAKE-ONTARIO-REF-LAB", "REPORTING");

        ObservationRecord abnormalObs = new ObservationRecord(
                "14749-6", "Glucose — Résultat / 検査", "LN", "1", "NM", "12.8", "mmol/L",
                "3.6 - 6.0", "H", "F", "2026-12-18T09:15:00Z", "FAKE-ONTARIO-REF-LAB",
                false, false, List.of(), List.of("FAKE-NOTE: Fasting — Résultat confirmé / 検査結果"));
        ObservationRecord criticalObs = new ObservationRecord(
                "2823-3", "Potassium", "LN", "2", "NM", "6.9", "mmol/L",
                "3.5 - 5.1", "HH", "F", "2026-12-18T09:15:00Z", "FAKE-ONTARIO-REF-LAB",
                false, false, List.of(), List.of());
        ObservationRecord blockedObs = new ObservationRecord(
                "99999-9", "Sensitive Assay", "LN", "3", "ST", "FAKE-SECRET-BLOCKED-VAL", "",
                "", "", "F", "2026-12-18T09:15:00Z", "FAKE-ONTARIO-REF-LAB",
                true, false, List.of(), List.of());

        ObservationRecord microChild = new ObservationRecord(
                "18864-9", "Ampicillin [Susceptibility]", "LN", "1.1", "ST", "R (Resistant)", "",
                "", "A", "F", "2026-12-18T10:00:00Z", "FAKE-ONTARIO-REF-LAB",
                false, false, List.of(), List.of());
        ObservationRecord microParent = new ObservationRecord(
                "630-4", "Urine Culture", "LN", "1", "ST", "FAKE-Organism Escherichia coli", "",
                "", "", "F", "2026-12-18T10:00:00Z", "FAKE-ONTARIO-REF-LAB",
                false, false, List.of(microChild), List.of());

        TestRequestRecord chemReq = new TestRequestRecord(
                "TR10001-1", "Electrolytes & Glucose", "HL79901", "FAKE-FILLER-1", "FAKE-PLACER-1",
                "2026-12-18T09:15:00Z", "2026-12-18T10:00:00Z", "Serum", "Venipuncture",
                "F", "R", false, "FAKE-ONTARIO-REF-LAB", "FAKE-COLLECT-LAB",
                List.of(abnormalObs, criticalObs, blockedObs),
                List.of("FAKE-OBR-NOTE: Amended display check"));
        TestRequestRecord microReq = new TestRequestRecord(
                "TR20010-5", "Urine Culture & Susceptibility", "HL79901", "FAKE-FILLER-2", "FAKE-PLACER-2",
                "2026-12-18T10:00:00Z", "2026-12-18T10:30:00Z", "Urine", "Midstream",
                "C", "R", false, "FAKE-ONTARIO-REF-LAB", "FAKE-COLLECT-LAB",
                List.of(microParent), List.of());

        return new OlisNormalizedReport(
                "FAKE-PGN-PDF-001",
                "FAKE-FILLER-1",
                "FAKE-PGN-PDF-001",
                ReportStatus.AMENDED,
                "2026-12-18T11:30:00Z",
                "2026-12-18T11:30:00Z",
                SourceTransport.FHIR_R4,
                "CH",
                patient,
                ordering,
                null,
                null,
                List.of(),
                reportingLab,
                reportingLab,
                reportingLab,
                null,
                null,
                List.of(chemReq, microReq),
                List.of(new ConsentWarning("320", "One or more test requests are blocked by consent directive.")),
                true,
                overrideApplied,
                null);
    }
}
