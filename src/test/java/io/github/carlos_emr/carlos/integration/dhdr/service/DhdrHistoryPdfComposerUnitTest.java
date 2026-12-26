/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.dhdr.service;

import io.github.carlos_emr.carlos.integration.dhdr.assembler.DhdrIdentityComparisons;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrPatientIdentity;
import io.github.carlos_emr.carlos.integration.dhdr.support.DhdrMessages;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrEventPatient;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrEventRow;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrNotice;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrFilterOptions;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrSearchResultViewModel;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.parser.PdfTextExtractor;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The DHDR printout (DHDR04.05): a landscape PDF whose every page carries both patients, the
 * time it was printed, the mandated disclaimer, the clinic's confidentiality statement and its
 * page number, with the record count at the end. Every patient and event is synthetic.
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("dhdr")
class DhdrHistoryPdfComposerUnitTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 8);
    private static final ResourceBundle EN = ResourceBundle.getBundle("oscarResources", Locale.ENGLISH);
    private static final DhdrPatientIdentity PATIENT = new DhdrPatientIdentity(List.of("Ann"), "FAKE-Patient",
            "9876543225", "female", LocalDate.of(1980, 6, 15));

    private static DhdrEventRow row(int n, boolean service) {
        return row(n, service, "", false);
    }

    private static DhdrEventRow row(int n, boolean service, String status, boolean notCompleted) {
        return row(n, service, status, notCompleted, null);
    }

    private static DhdrEventRow row(int n, boolean service, String status, boolean notCompleted,
            DhdrEventPatient patient) {
        String name = "FAKE-drug-" + n;
        return new DhdrEventRow("e" + n, "e" + n, service, "", status, notCompleted, "2026-11-01", "2026-11-01",
                20_000L, "",
                service ? "" : name, name, "FAKE-BRAND-" + n, service ? "" : "FAKE-ONE 1 %; FAKE-TWO", "5 mg", false, "TAB", "1 TAB", "once per day", "with water", "FAKE oral", "FAKE with food", "30 days",
                "30 TAB", "1", "30 TAB", "Test", "FAKE-Doctor", "FAKE-Doctor, Test", "555-0100", "FAKE Pharmacy",
                "555-0102", "02345678", "DIN", "", "RX-" + n, "", "12345",
                "College of Physicians and Surgeons of Ontario", "FAKE-Pharmacist", "555-0101",
                service ? "FAKE-Review" : "", service ? "FAKE service " + n : "", patient);
    }

    private static DhdrSearchResultViewModel view(int drugs, int services) {
        return view(drugs, services, List.of(), false);
    }

    private static DhdrSearchResultViewModel view(int drugs, int services, List<DhdrNotice> notices,
            boolean partial) {
        List<DhdrEventRow> drugRows = new ArrayList<>();
        for (int i = 0; i < drugs; i++) {
            drugRows.add(row(i, false));
        }
        List<DhdrEventRow> serviceRows = new ArrayList<>();
        for (int i = 0; i < services; i++) {
            serviceRows.add(row(1000 + i, true));
        }
        return view(drugRows, serviceRows, notices, partial);
    }

    private static DhdrSearchResultViewModel view(List<DhdrEventRow> drugRows, List<DhdrEventRow> serviceRows,
            List<DhdrNotice> notices, boolean partial) {
        return view(drugRows, serviceRows, notices, partial, PATIENT, PATIENT);
    }

    private static DhdrSearchResultViewModel view(List<DhdrEventRow> drugRows, List<DhdrEventRow> serviceRows,
            List<DhdrNotice> notices, boolean partial, DhdrPatientIdentity emr, DhdrPatientIdentity dhdr) {
        DhdrFilterOptions none = new DhdrFilterOptions(List.of(), List.of(), List.of());
        return new DhdrSearchResultViewModel("RESULTS", "SUCCESS", "DAYS_BACK", 120, "2026-08-10", "2026-12-08",
                "Last 120 days (2026-08-10 to 2026-12-08)", "2026-12-08 10:00", "FAKE Clinic", notices,
                DhdrIdentityComparisons.compare(emr, dhdr, EN, TODAY), drugRows, serviceRows, none, none,
                List.of(), drugRows.size(), serviceRows.size(), partial, false, false, false, "token", "", List.of());
    }

    private static String page(PdfReader reader, int page) throws Exception {
        return new PdfTextExtractor(reader).getTextFromPage(page).replaceAll("\\s+", " ");
    }

    /** Every page. A label and its value are two cells, and the extractor does not always put a space between them. */
    private static String withoutSpaces(PdfReader reader) throws Exception {
        StringBuilder text = new StringBuilder();
        for (int p = 1; p <= reader.getNumberOfPages(); p++) {
            text.append(page(reader, p).replace(" ", ""));
        }
        return text.toString();
    }

    @Test
    @DisplayName("should repeat the patients, disclaimer, statement and page number on every page")
    void shouldRepeatHeaderAndFooter_onEveryPage() throws Exception {
        DhdrHistoryPdfComposer composer = new DhdrHistoryPdfComposer(() -> "FAKE clinic confidentiality statement");

        byte[] pdf = composer.compose(view(30, 3), " https://fake.example/dhdr ", "2026-12-08 10:05", EN);

        assertThat(new String(pdf, 0, 5, StandardCharsets.US_ASCII)).isEqualTo("%PDF-");
        PdfReader reader = new PdfReader(pdf);
        try {
            int pages = reader.getNumberOfPages();
            assertThat(pages).isGreaterThan(1);
            assertThat(reader.getPageSize(1).getWidth()).isGreaterThan(reader.getPageSize(1).getHeight());
            for (int p = 1; p <= pages; p++) {
                String text = page(reader, p);
                assertThat(text).contains("Page " + p + " of " + pages);
                assertThat(text).contains("EMR patient: FAKE-Patient, Ann");
                assertThat(text).contains("DHDR patient: FAKE-Patient, Ann");
                assertThat(text).contains("Printed 2026-12-08 10:05");
                assertThat(text).contains("Warning: Limited to Drug and Pharmacy Service Information");
                assertThat(text).contains("fake.example");
                assertThat(text).contains("FAKE clinic confidentiality statement");
            }
            assertThat(page(reader, 1)).contains("DHDR drug and pharmacy service history")
                    .contains("Search period: Last 120 days").contains("Drug dispenses (30)");
            assertThat(withoutSpaces(reader)).contains("Pharmacyservices(3)");
            assertThat(page(reader, pages)).contains("Records: 33").doesNotContain("not counted");
        } finally {
            reader.close();
        }
    }

    /** The first page printed for a patient CARLOS records as the one and DHDR as the other. */
    private static String printedFor(DhdrPatientIdentity emr, DhdrPatientIdentity dhdr) throws Exception {
        byte[] pdf = new DhdrHistoryPdfComposer(() -> "FAKE clinic confidentiality statement").compose(
                view(List.of(row(1, false)), List.of(), List.of(), false, emr, dhdr), "https://fake.example/dhdr",
                "2026-12-08 10:05", EN);
        PdfReader reader = new PdfReader(pdf);
        try {
            return page(reader, 1);
        } finally {
            reader.close();
        }
    }

    @Test
    @DisplayName("should mark each patient detail that differs or is missing, as the page does")
    void shouldMarkDifferingDetails_besideEachItem() throws Exception {
        String differs = printedFor(PATIENT, new DhdrPatientIdentity(List.of("Ann", "FAKE-May"), "FAKE-Other",
                "1234567897", "male", LocalDate.of(1981, 6, 15)));
        String missing = printedFor(new DhdrPatientIdentity(List.of("Ann"), "FAKE-Patient", null, "female",
                LocalDate.of(1980, 6, 15)), new DhdrPatientIdentity(List.of(), "FAKE-Patient", "9876543225", null, null));

        assertThat(differs).contains("EMR patient: FAKE-Patient, Ann | Health card: 9876543225 | Gender: Female"
                        + " | Date of birth: 1980-06-15 | Age: 46")
                .contains("DHDR patient: FAKE-Other (Does not match), Ann FAKE-May | Health card: 1234567897"
                        + " (Does not match) | Gender: Male (Does not match) | Date of birth: 1981-06-15"
                        + " (Does not match) | Age: 45");
        assertThat(missing).contains("EMR patient: FAKE-Patient, Ann | Health card: Missing | Gender: Female")
                .contains("DHDR patient: FAKE-Patient, Missing | Health card: 9876543225 | Gender: Missing"
                        + " | Date of birth: Missing");
    }

    @Test
    @DisplayName("should shorten very long names visibly, so that the whole disclaimer and the print time stay")
    void shouldShortenLongNames_toKeepDisclaimer() throws Exception {
        String longName = "FAKE-" + "Name ".repeat(98) + "FAKE-END";
        DhdrPatientIdentity endless = new DhdrPatientIdentity(List.of(longName), longName, "1234567897", "female",
                LocalDate.of(1980, 6, 15));

        String page = printedFor(endless, new DhdrPatientIdentity(List.of(longName), longName + "S", "9876543225",
                "female", LocalDate.of(1980, 6, 15)));

        assertThat(page).contains("Printed 2026-12-08 10:05")
                .contains((DhdrMessages.disclaimerBeforeLink() + "https://fake.example/dhdr"
                        + DhdrMessages.disclaimerAfterLink()).replaceAll("\\s+", " ").trim())
                .contains("EMR patient: FAKE-Name Name", "Health card: 1234567897 | Gender: Female")
                .contains("\u2026 (Does not match), FAKE-Name", "Health card: 9876543225 (Does not match)")
                .contains("Records: 1").doesNotContain("FAKE-END");
        assertThat(printedFor(PATIENT, new DhdrPatientIdentity(List.of("Ann"), "FAKE-" + "Name ".repeat(20) + "FAKE-END",
                "9876543225", "female", LocalDate.of(1980, 6, 15)))).contains("FAKE-END (Does not match), Ann");
    }

    @Test
    @DisplayName("should print a long clinic statement in full on every page, growing the footer to hold it")
    void shouldPrintLongStatementInFull_onEveryPage() throws Exception {
        String statement = ("FAKE clinic confidentiality statement in two languages, repeated to make it long. ")
                .repeat(30) + "FAKE-END-OF-STATEMENT";
        DhdrHistoryPdfComposer composer = new DhdrHistoryPdfComposer(() -> statement);

        byte[] pdf = composer.compose(view(30, 3), null, "2026-12-08 10:05", EN);

        assertThat(statement.length()).isGreaterThan(2_000);
        PdfReader reader = new PdfReader(pdf);
        try {
            int pages = reader.getNumberOfPages();
            assertThat(pages).isGreaterThan(1);
            for (int p = 1; p <= pages; p++) {
                assertThat(page(reader, p)).contains("FAKE-END-OF-STATEMENT").contains("Page " + p + " of " + pages);
            }
        } finally {
            reader.close();
        }
        DhdrHistoryPdfComposer.Footer footer = DhdrHistoryPdfComposer.footer(statement);
        assertThat(footer.text()).isEqualTo(statement);
        assertThat(footer.height()).isGreaterThan(60f).isLessThanOrEqualTo(160f);
    }

    @Test
    @DisplayName("should keep the standard footer, and shorten visibly only a statement too long for any footer")
    void shouldShortenStatementVisibly_whenTooLongForFooter() throws Exception {
        DhdrHistoryPdfComposer.Footer standard = DhdrHistoryPdfComposer.footer("FAKE short statement");
        assertThat(standard.height()).isEqualTo(60f);
        assertThat(standard.fontSize()).isEqualTo(7.5f);

        String huge = "FAKE statement far too long for any footer. ".repeat(400);
        DhdrHistoryPdfComposer.Footer footer = DhdrHistoryPdfComposer.footer(huge);

        assertThat(footer.text()).endsWith("\u2026").hasSizeLessThan(huge.length());
        assertThat(huge).startsWith(footer.text().substring(0, footer.text().length() - 1));
        assertThat(footer.fontSize()).isEqualTo(6f);
        assertThat(footer.height()).isEqualTo(160f);
        byte[] pdf = new DhdrHistoryPdfComposer(() -> huge).compose(view(0, 0), null, "2026-12-08 10:05", EN);
        PdfReader reader = new PdfReader(pdf);
        try {
            assertThat(page(reader, 1)).contains("\u2026").contains("Records: 0").contains("Page 1 of 1");
        } finally {
            reader.close();
        }
    }

    @Test
    @DisplayName("should print the standard confidentiality statement when the clinic has none")
    void shouldPrintStandardStatement_whenClinicHasNone() throws Exception {
        DhdrHistoryPdfComposer composer = new DhdrHistoryPdfComposer(() -> "  ");

        byte[] pdf = composer.compose(view(0, 0), null, "2026-12-08 10:05", EN);

        PdfReader reader = new PdfReader(pdf);
        try {
            assertThat(reader.getNumberOfPages()).isEqualTo(1);
            assertThat(page(reader, 1)).contains("This document contains confidential personal health information")
                    .contains("Records: 0").contains("Page 1 of 1");
        } finally {
            reader.close();
        }
    }

    @Test
    @DisplayName("should mark a reversed dispense on its record and leave it out of the counts")
    void shouldMarkAndNotCount_whenDispenseWasReversed() throws Exception {
        DhdrHistoryPdfComposer composer = new DhdrHistoryPdfComposer(() -> "FAKE clinic confidentiality statement");
        List<DhdrEventRow> drugs = List.of(row(1, false, "FAKE reversed mark", true), row(2, false),
                row(3, false, "FAKE no-status mark", false));
        List<DhdrEventRow> services = List.of(row(4, true, "FAKE not-completed mark", true));

        byte[] pdf = composer.compose(view(drugs, services, List.of(), false), null, "2026-12-08 10:05", EN);

        PdfReader reader = new PdfReader(pdf);
        try {
            StringBuilder all = new StringBuilder();
            for (int p = 1; p <= reader.getNumberOfPages(); p++) {
                all.append(page(reader, p)).append(' ');
            }
            // Every event is printed, reversed or not (DHDR13.01), each mark at the head of its own record.
            // The PDF holds a page's headings and its records apart, so they are looked for apart.
            assertThat(all.toString()).containsSubsequence("FAKE reversed mark", "FAKE-drug-1", "FAKE-drug-2",
                    "FAKE no-status mark", "FAKE-drug-3", "FAKE not-completed mark", "FAKE service 4");
            assertThat(all.toString()).containsSubsequence("Drug dispenses (2)", "Pharmacy services (0)",
                    "Records: 2", "Reversed or not completed, not counted: 2");
            assertThat(all.toString()).containsOnlyOnce("FAKE reversed mark").containsOnlyOnce("FAKE no-status mark")
                    .containsOnlyOnce("FAKE not-completed mark");
        } finally {
            reader.close();
        }
    }

    @Test
    @DisplayName("should print the product name of every record, and a drug's ingredients, route and instruction")
    void shouldPrintProductName_onEveryRecord() throws Exception {
        DhdrHistoryPdfComposer composer = new DhdrHistoryPdfComposer(() -> "FAKE clinic confidentiality statement");

        byte[] pdf = composer.compose(view(1, 1), null, "2026-12-08 10:05", EN);

        PdfReader reader = new PdfReader(pdf);
        try {
            assertThat(withoutSpaces(reader)).contains("ProductnameFAKE-BRAND-0", "ProductnameFAKE-BRAND-1000",
                    "IngredientsFAKE-ONE1%;FAKE-TWO").containsOnlyOnce("Ingredients")
                    .containsOnlyOnce("RouteFAKEoral").containsOnlyOnce("PatientinstructionFAKEwithfood");
        } finally {
            reader.close();
        }
    }

    @Test
    @DisplayName("should print whose record an event is when it is not the chart's patient's")
    void shouldPrintEventPatient_whenItDiffers() throws Exception {
        DhdrHistoryPdfComposer composer = new DhdrHistoryPdfComposer(() -> "FAKE clinic confidentiality statement");
        DhdrEventPatient other = new DhdrEventPatient(DhdrNotice.DANGER, "FAKE check whose record this is.", List.of(
                new DhdrEventPatient.Item("Last name", "FAKE-Other", "FAKE differs"),
                new DhdrEventPatient.Item("Health card number", "8888888888", "FAKE differs"),
                new DhdrEventPatient.Item("Gender", "", "FAKE missing"),
                new DhdrEventPatient.Item("Date of birth", "1980-06-15", "")));

        byte[] pdf = composer.compose(view(List.of(row(1, false, "", false, other), row(2, false)), List.of(),
                List.of(), false), null, "2026-12-08 10:05", EN);

        PdfReader reader = new PdfReader(pdf);
        try {
            assertThat(page(reader, 1)).containsSubsequence("FAKE check whose record this is. Last name: FAKE-Other"
                    + " (FAKE differs) | Health card number: 8888888888 (FAKE differs) | Gender: FAKE missing"
                    + " | Date of birth: 1980-06-15", "FAKE-drug-1", "FAKE-drug-2")
                    .containsOnlyOnce("FAKE check whose record this is.");
            assertThat(withoutSpaces(reader)).contains("Records:2");
        } finally {
            reader.close();
        }
    }

    @Test
    @DisplayName("should print the partial, patients-differ and issue notices, and repeat partial at the count")
    void shouldPrintNotices_whenResultIsPartial() throws Exception {
        DhdrHistoryPdfComposer composer = new DhdrHistoryPdfComposer(() -> "FAKE clinic confidentiality statement");
        List<DhdrNotice> notices = List.of(
                new DhdrNotice("PARTIAL", DhdrNotice.WARNING, "FAKE partial: 30 events are shown.", "", "", "",
                        "2026-12-08 10:00", List.of("FAKE event limit reached."), List.of()),
                new DhdrNotice("PATIENTS_DIFFER", DhdrNotice.WARNING, "FAKE patients differ.", "", "", "",
                        "2026-12-08 10:00", List.of(), List.of()),
                new DhdrNotice("ISSUE", DhdrNotice.INFO, "FAKE issue reported by DHDR.", "FAKE-CODE", "information",
                        "", "2026-12-08 10:00", List.of(), List.of()));

        byte[] pdf = composer.compose(view(30, 0, notices, true), null, "2026-12-08 10:05", EN);

        PdfReader reader = new PdfReader(pdf);
        try {
            int pages = reader.getNumberOfPages();
            assertThat(page(reader, 1)).contains("FAKE partial: 30 events are shown. FAKE event limit reached.")
                    .contains("FAKE patients differ.").contains("FAKE issue reported by DHDR.");
            assertThat(page(reader, pages)).contains("Records: 30")
                    .contains("FAKE partial: 30 events are shown. FAKE event limit reached.");
        } finally {
            reader.close();
        }
    }

    @Test
    @DisplayName("should repeat at the count that records blocked by the patient are missing")
    void shouldRepeatBlockedNotice_atTheCount() throws Exception {
        DhdrHistoryPdfComposer composer = new DhdrHistoryPdfComposer(() -> "FAKE clinic confidentiality statement");
        List<DhdrNotice> notices = List.of(
                new DhdrNotice("CONSENT_BLOCKED", DhdrNotice.WARNING, "FAKE access blocked.", "", "", "",
                        "2026-12-08 10:00", List.of(), List.of()),
                new DhdrNotice("BLOCKED_PARTIAL", DhdrNotice.WARNING, "FAKE some records are blocked.", "", "", "",
                        "2026-12-08 10:00", List.of(), List.of()));

        PdfReader reader = new PdfReader(composer.compose(view(30, 0, notices, true), null, "2026-12-08 10:05", EN));
        try {
            assertThat(page(reader, 1)).contains("FAKE access blocked.").contains("FAKE some records are blocked.");
            assertThat(page(reader, reader.getNumberOfPages())).contains("Records: 30")
                    .contains("FAKE some records are blocked.").doesNotContain("FAKE access blocked.");
        } finally {
            reader.close();
        }
    }
}
