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
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.form.engine.catalog.FormCatalog;
import io.github.carlos_emr.carlos.form.engine.lifecycle.CapturedReportService;
import io.github.carlos_emr.carlos.form.engine.store.RecordDirectory;

import io.github.carlos_emr.carlos.commn.dao.CdsExportPrintedFormReadDao;
import io.github.carlos_emr.carlos.commn.dto.CdsExportDemographicRowDto;
import io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportCapturedTableDto.ReportRendering;
import io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportCapturedTableDto.ReportRevision;
import io.github.carlos_emr.carlos.demographic.cds.contract.CdsCategory;
import io.github.carlos_emr.carlos.demographic.cds.contract.CdsLogicalProfile;
import io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportCapturedFieldDto;
import io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportCapturedTextRowDto;
import io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportLeaseDto;
import io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportPackageMemberDto;
import io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportPatientCaptureDto;
import io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportDateDto;
import io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportFieldAssessmentDto;
import io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportIdentityDto;
import io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportReportReferenceDto;
import io.github.carlos_emr.carlos.demographic.cdsexport.engine.CdsExportRunControl;
import io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportDataSummaryOccurrenceService.PrintOutcome;
import io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportDataSummaryOccurrenceService.PrintRefusal;
import io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportDataSummaryOccurrenceService.Printed;
import io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportDataSummaryOccurrenceService.Printer;
import io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportDataSummaryPlanner.Group;
import io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportDataSummaryPlanner.Row;
import io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportDataSummaryPlanner.Value;
import io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportDataSummaryRegistry.Kind;
import io.github.carlos_emr.carlos.demographic.cdsexport.validator.CdsExportXmlValidator;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.ConsultationLetterDto;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.ConsultationPDFCreator;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The printed form beside a data summary: written as its own schema-valid Reports entry, made
 * only for identities that may read the record, never holding the patient when it cannot be made
 * (the summary notes the reason category) and reproducible for an unchanged record.
 */
@Tag("unit")
@Tag("cds-export")
class CdsExportPrintedFormUnitTest {
    private static final String KEY = "a".repeat(64);

    private static Row row(String table, long id, String... columns) {
        var values = new LinkedHashMap<String, Value>();
        for (int i = 0; i < columns.length; i += 2)
            values.put(columns[i], columns[i + 1] == null ? Value.sqlNull() : Value.text(columns[i + 1]));
        return new Row(table, CdsExportPatientTableSourceReader.key(id), values);
    }

    private static Group request() {
        return new Group(
                Kind.CONSULTATION_REQUEST,
                "consultationRequests",
                "5",
                List.of(row("consultationRequests", 5, "requestId", "5", "referalDate", "2024-02-03",
                        "providerNo", "101")),
                0,
                0,
                new CdsExportDateDto(CdsExportDateDto.Precision.DATE, "2024-02-03"),
                false);
    }

    private static CdsExportRunControl control(boolean readable, List<String> asked) {
        return new CdsExportRunControl() {
            @Override
            public void checkpoint() {}

            @Override
            public void captureCheckpoint() {}

            @Override
            public void authorizePatient(int patient) {}

            @Override
            public void authorizeCategory(int patient, CdsCategory category, boolean sensitiveLaboratory) {}

            @Override
            public boolean recordReadable(int patient, String object) {
                asked.add(patient + object);
                return readable;
            }
        };
    }

    private static Printer printer(AtomicInteger calls, Printed printed, RuntimeException failure, String refusal) {
        return new Printer() {
            @Override
            public boolean prints(Group group) {
                return group.kind() == Kind.CONSULTATION_REQUEST;
            }

            @Override
            public String readObject() {
                return "_con";
            }

            @Override
            public Printed print(Group group, CdsExportDataSummaryOccurrenceService.Plan plan) throws IOException {
                calls.incrementAndGet();
                if (failure != null) throw failure;
                if (refusal != null) throw new PrintRefusal(refusal);
                return printed;
            }
        };
    }

    private static CdsExportDataSummaryOccurrenceService service(Printer printer) {
        return new CdsExportDataSummaryOccurrenceService(
                mock(CdsExportNativeCaptureService.class),
                mock(CdsExportStagingFactory.class),
                (group, patient) -> new byte[0],
                Map.of(),
                List.of(printer));
    }

    private static CdsExportDataSummaryOccurrenceService.Plan plan(Group group) {
        return new CdsExportDataSummaryOccurrenceService.Plan(
                List.of(group), CdsExportDataSummaryHtmlComposer.Patient.of(Map.of()), Map.of());
    }

    /** A real request-free consultation letter: OpenPDF writes a new date, ID and font tag each time. */
    private static byte[] letter() throws Exception {
        var letter = new ConsultationLetterDto(
                Locale.ENGLISH,
                new ConsultationLetterDto.Letterhead("Synthetic Clinic", "", "", "", "Synthetic Clinic", "1 Test St",
                        "Testville", "ON", "A1A 1A1", "555-0100", "555-0101"),
                new ConsultationLetterDto.Request("0", "2024-02-03", "2", "Service", "Reply", true, false),
                null,
                new ConsultationLetterDto.Patient("FIXTURE, SYNTHETIC", "", "", "", "", "", "", "", "", "", "", "", "",
                        "", "", ""),
                new ConsultationLetterDto.Clinical("Reason", "", "", "", "", "", ""),
                new ConsultationLetterDto.Footer(false, "", "", false, "", ""),
                new ConsultationLetterDto.Images(false, null, false, null, null));
        var output = new ByteArrayOutputStream();
        new ConsultationPDFCreator(letter, output).printLetter();
        return output.toByteArray();
    }

    private static Printed printed(byte[] pdf, List<String> notes) {
        return new Printed(
                pdf,
                "Consultation request letter",
                new CdsExportDateDto(CdsExportDateDto.Precision.DATE, "2024-02-03"),
                "DOCTOR, REFERRING",
                Map.of("referalDate", "Reports/EventDateTime", "providerNo", "Reports/SourceAuthorPhysician"),
                notes);
    }

    @Test
    void shouldWriteSchemaValidPrintedReports_besideTheDataSummary() throws Exception {
        var group = request();
        var printed = printed(letter(), List.of(CdsExportConsultationLetterComposer.SIGNATURE_NOTE));
        var outcome = new PrintOutcome(printed, null);
        var sections = new ArrayList<CdsExportXmlComposer.Section>();
        sections.add(demographicSection());
        String notes = CdsExportDataSummaryOccurrenceService.notes(group, outcome);
        sections.add(new CdsExportXmlComposer.Section(
                CdsExportDataSummaryOccurrenceService.identity(KEY, group),
                writer -> CdsExportDataSummaryOccurrenceService.write(group, "Reports/summary.pdf", notes, writer)));
        sections.add(new CdsExportXmlComposer.Section(
                CdsExportDataSummaryOccurrenceService.printedIdentity(KEY, group),
                writer -> CdsExportDataSummaryOccurrenceService.writePrinted(group, printed, "Reports/printed.pdf",
                        writer)));
        var output = new ByteArrayOutputStream();
        var selected = Set.of(CdsCategory.DEMOGRAPHICS, CdsCategory.REPORTS);
        new CdsExportXmlComposer().compose(output, "d".repeat(64), KEY, "2026.08.0-test",
                CdsLogicalProfile.ONTARIO_MD_5_2, selected, sections.iterator(), ignored -> {}, 1L << 20, () -> {});
        var references = new ArrayList<CdsExportReportReferenceDto>();
        var checked = new CdsExportXmlValidator().validate(new ByteArrayInputStream(output.toByteArray()), "27",
                selected, "2026.08.0-test", CdsLogicalProfile.ONTARIO_MD_5_2,
                references::add, () -> {});
        assertThat(checked.occurrences().get(CdsCategory.REPORTS)).isEqualTo(2L);
        assertThat(references).extracting(CdsExportReportReferenceDto::relativePath)
                .containsExactly("Reports/summary.pdf", "Reports/printed.pdf");
        String xml = output.toString(StandardCharsets.UTF_8);
        String second = xml.substring(xml.lastIndexOf("<Reports>"), xml.lastIndexOf("</Reports>"));
        assertThat(second).containsSubsequence(
                "<FilePath>Reports/printed.pdf</FilePath>",
                "<Class>Other Letter</Class>",
                "<SubClass>Consultation request letter</SubClass>",
                "FullDate>2024-02-03</",
                "<AuthorFreeText>DOCTOR, REFERRING</AuthorFreeText>",
                "<Notes>CARLOS printed form:",
                "(SIGNATURE_UNAVAILABLE).</Notes>");
        assertThat(notes).startsWith(CdsExportDataSummaryOccurrenceService.NOTES)
                .contains("exported as a separate Reports entry (Consultation request letter).",
                        "(SIGNATURE_UNAVAILABLE).");
        assertThat(CdsExportDataSummaryOccurrenceService.printedIdentity(KEY, group))
                .isNotEqualTo(CdsExportDataSummaryOccurrenceService.identity(KEY, group));
    }

    @Test
    void shouldAssessTheMetadataThePrintedFormUses_asMappedToItsReportsElements() {
        var assessments = CdsExportDataSummaryOccurrenceService.printedAssessments(
                request(), printed(new byte[] {1}, List.of()));

        assertThat(assessments).hasSize(2);
        assertThat(assessments.values()).allSatisfy(assessment -> {
            assertThat(assessment.outcome()).isEqualTo(CdsExportFieldAssessmentDto.Outcome.MAPPED);
            assertThat(assessment.presence()).isEqualTo(CdsExportFieldAssessmentDto.Presence.VALUE);
            assertThat(assessment.rule()).isEqualTo(CdsExportDataSummaryOccurrenceService.PRINTED_METADATA_RULE);
        });
        assertThat(assessments.entrySet()).extracting(entry -> entry.getKey().column() + "=" + entry.getValue().destination())
                .containsExactly("providerNo=Reports/SourceAuthorPhysician", "referalDate=Reports/EventDateTime");
    }

    @Test
    void shouldLeaveTheRecordToItsSummary_whenTheIdentitiesMayNotReadIt() {
        var calls = new AtomicInteger();
        var asked = new ArrayList<String>();
        var outcome = service(printer(calls, null, null, null))
                .printed(request(), plan(request()), 27, control(false, asked));

        assertThat(outcome.printed()).isNull();
        assertThat(outcome.reason()).isEqualTo("NOT_AUTHORIZED");
        assertThat(asked).containsExactly("27_con");
        assertThat(calls).hasValue(0);
        assertThat(CdsExportDataSummaryOccurrenceService.notes(request(), outcome))
                .endsWith("could not be produced (NOT_AUTHORIZED); this summary carries every stored value.");
    }

    @Test
    void shouldRecordTheReasonCategory_whenThePrintedFormCannotBeMade() {
        var refused = service(printer(new AtomicInteger(), null, null, "TEXT_OVERFLOW"))
                .printed(request(), plan(request()), 27, control(true, new ArrayList<>()));
        var failed = service(printer(new AtomicInteger(), null, new IllegalStateException("x"), null))
                .printed(request(), plan(request()), 27, control(true, new ArrayList<>()));
        var notPdf = service(printer(new AtomicInteger(), printed("no".getBytes(StandardCharsets.US_ASCII), List.of()),
                        null, null))
                .printed(request(), plan(request()), 27, control(true, new ArrayList<>()));

        assertThat(refused.reason()).isEqualTo("TEXT_OVERFLOW");
        assertThat(failed.reason()).isEqualTo("RENDER_FAILED");
        assertThat(notPdf.reason()).isEqualTo("RENDER_FAILED");
        assertThat(CdsExportDataSummaryOccurrenceService.notes(request(), refused)).contains("(TEXT_OVERFLOW)");
    }

    @Test
    void shouldGiveTheSameBytes_forTheSameRecordPrintedTwice() throws Exception {
        byte[] first = letter();
        byte[] second = letter();
        var asked = new ArrayList<String>();
        var one = service(printer(new AtomicInteger(), printed(first, List.of()), null, null))
                .printed(request(), plan(request()), 27, control(true, asked));
        var two = service(printer(new AtomicInteger(), printed(second, List.of()), null, null))
                .printed(request(), plan(request()), 27, control(true, asked));

        assertThat(one.printed().pdf()).isEqualTo(two.printed().pdf());
        assertThat(CdsExportPrintedPdf.tags(one.printed().pdf())).isNotEmpty().allMatch(tag -> tag.startsWith("AAAA"));
        assertThat(CdsExportPrintedPdf.tag(27)).isEqualTo("AAAABB");
    }

    @Test
    void shouldKeepRourkeSummaries_andExplainRefusalsOnlyOnEachLatestRevision() {
        var printer = new CdsExportEncounterFormComposer(mock(CdsExportPrintedFormReadDao.class),
                CdsExportEngineFormComposerUnitTest.engine());
        var summaries = service(printer);
        var asked = new ArrayList<String>();
        var identities = new java.util.HashSet<CdsExportIdentityDto>();
        for (String table : List.of("formRourke2017", "formRourke2020", "formInvoice")) {
            var first = new Group(Kind.ENCOUNTER_FORM, table, "11",
                    List.of(row(table, 11, "ID", "11", "demographic_no", "27")), 1, 2, null, false);
            var last = new Group(Kind.ENCOUNTER_FORM, table, "12",
                    List.of(row(table, 12, "ID", "12", "demographic_no", "27")), 2, 2, null, false);
            var visit = new ReportRevision(27, table, 12, null, null, null, ReportRendering.refused("FORM_PACKAGE_NOT_INSTALLED"));
            var plan = new CdsExportDataSummaryOccurrenceService.Plan(List.of(first, last),
                    CdsExportDataSummaryHtmlComposer.Patient.of(Map.of()), List.of(), Map.of(), Map.of("demographic_no", "27"),
                    null, Map.of(table, visit));
            assertThat(summaries.printed(first, plan, 27, control(true, asked))).isNull();
            var refused = summaries.printed(last, plan, 27, control(true, asked));
            assertThat(refused.printed()).isNull();
            assertThat(CdsExportDataSummaryOccurrenceService.notes(last, refused))
                    .contains("Revision 2 of 2", "(FORM_PACKAGE_NOT_INSTALLED)");
            assertThat(summaries.printed(last, plan, 27, control(false, asked)).reason()).isEqualTo("NOT_AUTHORIZED");
            identities.add(CdsExportDataSummaryOccurrenceService.identity(KEY, first));
            identities.add(CdsExportDataSummaryOccurrenceService.identity(KEY, last));
            identities.add(CdsExportDataSummaryOccurrenceService.printedIdentity(KEY, last));
        }
        assertThat(asked).containsExactly("27_form", "27_form", "27_form", "27_form", "27_form", "27_form");
        assertThat(identities).hasSize(9);
    }

    @Test
    void shouldLabelEachSummaryRevision_withItsNumberAndSaveTime() {
        var revision = new Group(Kind.ENCOUNTER_FORM, "formRourke2020", "12",
                List.of(row("formRourke2020", 12, "ID", "12", "formEdited", "2024-05-06 07:08:09")), 2, 3, null, false);

        assertThat(CdsExportDataSummaryOccurrenceService.notes(revision, null))
                .isEqualTo(CdsExportDataSummaryOccurrenceService.NOTES + " Revision 2 of 3, saved 2024-05-06 07:08:09.");
        assertThat(revision.subClass()).isEqualTo("formRourke2020 revision 2 of 3");
    }

    @Test
    void shouldAttachCapturedFields_onlyForAnAuthorizedUnclaimedRecord() throws Exception {
        var catalog = mock(FormCatalog.class);
        var engine = CdsExportEngineFormComposerUnitTest.engine(
                mock(CapturedReportService.class), catalog, mock(RecordDirectory.class));
        var printer = new CdsExportEncounterFormComposer(mock(CdsExportPrintedFormReadDao.class), engine);
        var summaries = service(printer);
        String table = "formInvoice";
        var group = new Group(Kind.ENCOUNTER_FORM, table, "12",
                List.of(row(table, 12, "ID", "12", "demographic_no", "27", "answer", "Stored & unchanged")), 1, 1, null, false);
        var visit = new ReportRevision(27, table, 12, null, null, null);
        var captured = visit.withRendering(engine.resolve(visit));
        var plan = new CdsExportDataSummaryOccurrenceService.Plan(List.of(group),
                CdsExportDataSummaryHtmlComposer.Patient.of(Map.of()), List.of(), Map.of(), Map.of("demographic_no", "27"),
                null, Map.of(table, captured));
        var control = mock(CdsExportRunControl.class);
        var pdf = letter();
        assertThat(summaries.attachAnswers(pdf, printer, group, plan, 27, control).pdf()).isSameAs(pdf);
        when(control.recordReadable(27, "_form")).thenReturn(true);
        var result = summaries.attachAnswers(pdf, printer, group, plan, 27, control);
        assertThat(result.notice()).contains("FORM_PACKAGE_NOT_INSTALLED", "saved-form.xml");
        var attachments = CdsExportDataSummaryPdfService.attachments(result.pdf());
        assertThat(attachments).containsOnlyKeys("saved-form.xml");
        assertThat(new String(attachments.get("saved-form.xml"), java.nio.charset.StandardCharsets.UTF_8))
                .contains("urn:carlos-emr:saved-form:1", "Stored &amp; unchanged");
        when(catalog.generation()).thenThrow(new IllegalStateException("synthetic private detail"));
        var changed = summaries.attachAnswers(pdf, printer, group, plan, 27, control);
        assertThat(changed.pdf()).isSameAs(pdf);
        assertThat(changed.notice()).contains("FORM_RELEASE_UNAVAILABLE").doesNotContain("private detail");
    }

    @Test
    void shouldKeepBothFormats_onSuccessAndNeverBypassARefusal() throws Exception {
        var printer = mock(Printer.class);
        var summaries = service(printer);
        var group = new Group(Kind.ENCOUNTER_FORM, "formInvoice", "12",
                List.of(row("formInvoice", 12, "ID", "12", "demographic_no", "27")), 1, 1, null, false);
        var plan = plan(group);
        var control = mock(CdsExportRunControl.class);
        when(printer.readObject()).thenReturn("_form");
        when(control.recordReadable(27, "_form")).thenReturn(true);
        var pdf = letter();
        byte[] fhir = "{}".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        when(printer.answers(group, plan, null)).thenReturn(java.util.Optional.of(fhir))
                .thenThrow(new PrintRefusal("FORM_PACKAGE_NOT_INSTALLED"))
                .thenThrow(new PrintRefusal("FORM_RELEASE_UNAVAILABLE"))
                .thenThrow(new SecurityException("synthetic private detail"));
        var result = summaries.attachAnswers(pdf, printer, group, plan, 27, control);
        var files = CdsExportDataSummaryPdfService.attachments(result.pdf());
        assertThat(files).containsOnlyKeys("answers.fhir.json", "saved-form.xml");
        assertThat(files.get("answers.fhir.json")).isEqualTo(fhir);
        assertThat(summaries.attachAnswers(pdf, printer, group, plan, 27, control).pdf()).isSameAs(pdf);
        assertThat(summaries.attachAnswers(pdf, printer, group, plan, 27, control).pdf()).isSameAs(pdf);
        assertThat(summaries.attachAnswers(pdf, printer, group, plan, 27, control).pdf()).isSameAs(pdf);
    }

    private static CdsExportXmlComposer.Section demographicSection() {
        var patient = new LinkedHashMap<String, String>();
        CdsExportDemographicRowDto.COLUMNS.forEach(column -> patient.put(column, null));
        patient.putAll(Map.of("first_name", "Synthetic", "last_name", "Fixture", "year_of_birth", "1980",
                "month_of_birth", "01", "date_of_birth", "01", "patient_status", "AC", "sex", "U"));
        var demographics = new CdsExportDemographicMapper().map(new CdsExportDemographicRowDto(27, patient));
        return new CdsExportXmlComposer.Section(
                new CdsExportIdentityDto(KEY, CdsCategory.DEMOGRAPHICS, "b".repeat(64)),
                writer -> new CdsExportDemographicXmlWriter().write(demographics, writer));
    }

    /** The real chart writer and protected attachment store, with a synthetic in-memory capture. */
    private static final class Chart implements CdsExportClinicalOccurrenceService.Receipts {
        final CdsExportStagingService store;
        final CdsExportLeaseDto lease = mock(CdsExportLeaseDto.class, RETURNS_DEEP_STUBS);
        final CdsExportPatientCaptureDto source = mock(CdsExportPatientCaptureDto.class, RETURNS_DEEP_STUBS);
        final CdsExportCohortService.Patient patient = mock(CdsExportCohortService.Patient.class);
        final CdsExportNativeCaptureService captures = mock(CdsExportNativeCaptureService.class);
        final CdsExportStagingFactory stores = mock(CdsExportStagingFactory.class);
        final CdsExportRunControl control = mock(CdsExportRunControl.class);
        final List<CdsExportClinicalOccurrenceService.Receipt> receipts = new ArrayList<>();
        final Map<CdsExportIdentityDto, CdsExportPackageMemberDto> files = new LinkedHashMap<>();
        final Map<CdsExportIdentityDto, CdsExportIdentityDto> companions = new LinkedHashMap<>();

        Chart(Path root) throws Exception {
            Files.setPosixFilePermissions(root, PosixFilePermissions.fromString("rwx------"));
            store = new CdsExportStagingService(root, java.util.UUID.randomUUID().toString(), 1,
                    new javax.crypto.spec.SecretKeySpec(new byte[32], "AES"), 0, () -> {});
            when(stores.openExisting(any(), anyLong(), any(), any())).thenReturn(store);
            when(lease.document().command().categories()).thenReturn(Set.of(CdsCategory.DEMOGRAPHICS, CdsCategory.REPORTS));
            when(patient.patient()).thenReturn(27);
            when(source.manifest().plaintextSha256()).thenReturn(KEY);
            when(control.recordReadable(27, "_con")).thenReturn(true);
            when(control.recordReadable(27, "_form")).thenReturn(true);
        }

        @Override
        public void accept(CdsExportClinicalOccurrenceService.Receipt receipt) {
            receipts.add(receipt);
        }

        @Override
        public void attachment(CdsExportIdentityDto report, CdsExportPackageMemberDto member) {
            assertThat(files.put(report, member)).isNull();
        }

        @Override
        public void companion(CdsExportIdentityDto parent, CdsExportIdentityDto companion) {
            assertThat(companions.put(parent, companion)).isNull();
        }

        byte[] pdf(CdsExportIdentityDto id) throws IOException {
            try (var input = store.open(files.get(id).file())) {
                return input.readAllBytes();
            }
        }

        String export(CdsExportDataSummaryOccurrenceService.Plan plan, Printer printer, byte[] summary) throws IOException {
            var service = new CdsExportDataSummaryOccurrenceService(captures, stores,
                    (group, header) -> summary.clone(), Map.of(), List.of(printer));
            var tables = Set.of(plan.groups().getFirst().table());
            var output = new ByteArrayOutputStream();
            var categories = lease.document().command().categories();
            new CdsExportXmlComposer().composeFromSource(output, "d".repeat(64), KEY, "2026.08.0-test",
                    CdsLogicalProfile.ONTARIO_MD_5_2, categories, emitter -> {
                        emitter.emit(demographicSection());
                        long emitted = service.append(lease, patient, KEY, tables, source, control, emitter, this, plan);
                        assertThat(emitted).isEqualTo(receipts.size());
                    }, ignored -> {}, 16L << 20, () -> {});
            verify(captures).authorizeSources(lease, patient, tables, control);
            return output.toString(StandardCharsets.UTF_8);
        }
    }

    @Test
    void shouldStageAndReceiptThePrintedFormSeparately(@TempDir Path root) throws Exception {
        var chart = new Chart(root);
        var group = request();
        var summary = CdsExportDataSummaryOccurrenceService.identity(KEY, group);
        var separate = CdsExportDataSummaryOccurrenceService.printedIdentity(KEY, group);
        var print = printed(letter(), List.of());
        var pdf = letter();
        String xml = chart.export(plan(group), printer(new AtomicInteger(), print, null, null), pdf);
        assertThat(chart.files.keySet()).containsExactly(summary, separate);
        assertThat(chart.pdf(summary)).isEqualTo(pdf);
        CdsExportDataSummaryPdfService.requirePdf(chart.pdf(separate));
        assertThat(chart.receipts).extracting(CdsExportClinicalOccurrenceService.Receipt::identity)
                .containsExactly(summary, separate);
        assertThat(chart.receipts.getLast().fields())
                .isEqualTo(CdsExportDataSummaryOccurrenceService.printedAssessments(group, print));
        assertThat(xml).containsSubsequence(chart.files.get(summary).relativePath(), "separate Reports entry",
                chart.files.get(separate).relativePath(), "CARLOS printed form");
    }

    @Test
    void shouldKeepTheExactRecordAndReason_whenNeitherPdfCanBeMade(@TempDir Path root) throws Exception {
        var chart = new Chart(root);
        var group = request();
        String xml = chart.export(plan(group), printer(new AtomicInteger(), null, null, "TEXT_OVERFLOW"), new byte[0]);
        assertThat(chart.files).isEmpty();
        assertThat(chart.companions).containsOnlyKeys(CdsExportDataSummaryOccurrenceService.identity(KEY, group));
        assertThat(chart.companions.values()).containsExactly(CdsExportDataSummaryOccurrenceService.recordIdentity(KEY, group));
        assertThat(chart.receipts).hasSize(2);
        assertThat(chart.receipts.getFirst().fields().values())
                .allMatch(field -> "Reports/Content".equals(field.destination()));
        assertThat(chart.receipts.getLast().fields()).isEmpty();
        assertThat(xml).containsSubsequence(">html<", "TEXT_OVERFLOW", ">json<", "referalDate", "2024-02-03");
    }

    @Test
    void shouldAttachOneWholeRecordAcrossParts_withoutAnInstalledPackage(@TempDir Path root) throws Exception {
        var chart = new Chart(root);
        var parent = row("formInvoice", 12, "ID", "12", "answer", "Parent & value");
        var child = row("syntheticChild", 1, "longText", "abc".repeat(5000), "optional", null);
        var first = new Group(Kind.ENCOUNTER_FORM, parent.table(), "12", List.of(parent),
                1, 1, null, false, null, 1, 2);
        var last = new Group(Kind.ENCOUNTER_FORM, parent.table(), "12", List.of(parent, child),
                1, 1, null, false, null, 2, 2);
        var plan = new CdsExportDataSummaryOccurrenceService.Plan(List.of(first, last),
                CdsExportDataSummaryHtmlComposer.Patient.of(Map.of()));
        var printer = mock(Printer.class);
        when(printer.readObject()).thenReturn("_form");
        when(printer.suppliesAnswers(first)).thenReturn(true);
        when(printer.answers(plan.whole(first), plan, null)).thenReturn(java.util.Optional.empty());
        var xml = chart.export(plan, printer, letter());
        assertThat(xml).containsOnlyOnce("saved-form.xml").contains("FORM_PACKAGE_NOT_INSTALLED");
        assertThat(chart.files).hasSize(2);
        var files = CdsExportDataSummaryPdfService.attachments(chart.pdf(CdsExportDataSummaryOccurrenceService.identity(KEY, first)));
        assertThat(files).containsOnlyKeys("saved-form.xml");
        assertThat(new String(files.get("saved-form.xml"), StandardCharsets.UTF_8))
                .containsOnlyOnce("Parent &amp; value").containsSubsequence("syntheticChild", "abc".repeat(5000), "<null/>");
        assertThat(CdsExportDataSummaryPdfService.attachments(chart.pdf(CdsExportDataSummaryOccurrenceService.identity(KEY, last))))
                .isEmpty();
    }

    @Test
    void shouldEraseBothFiles_whenFinalAuthorizationFails(@TempDir Path root) throws Exception {
        var chart = new Chart(root);
        var print = printed(letter(), List.of());
        var summary = letter();
        org.mockito.Mockito.doThrow(new SecurityException("ACCESS_DENIED")).when(chart.captures)
                .authorizeSources(chart.lease, chart.patient, Set.of(request().table()), chart.control);

        assertThatThrownBy(() -> chart.export(plan(request()), printer(new AtomicInteger(), print, null, null), summary))
                .isInstanceOf(SecurityException.class).hasMessage("ACCESS_DENIED");
        assertThat(chart.files).hasSize(2);
        assertThat(root).isEmptyDirectory();
    }

    private static Group eform(int id, String status) {
        var number = Integer.toString(id);
        var root = row("eform_data", id, "fdid", number, "demographic_no", "27", "patient_independent", "0",
                "status", status, "form_name", "Synthetic letter " + id, "form_data", "<p>Example</p>");
        return new Group(Kind.EFORM, "eform_data", number, List.of(root), 0, 0, null, false);
    }

    @Test
    void shouldOnlyAttachListedEformsThatRenderedAtCapture(@TempDir Path root) throws Exception {
        var chart = new Chart(root);
        var pdf = letter();
        var values = chart.store.stage("CAPTURE_VALUES", output -> output.write(pdf));
        when(chart.source.capture().values()).thenReturn(values);
        String table = CdsExportEformRenderingSourceReader.TABLE;
        String key = CdsExportPatientTableSourceReader.key(1);
        var field = new CdsExportCapturedFieldDto(table, key, "content", CdsExportCapturedFieldDto.Kind.BINARY,
                0, values.plaintextBytes(), values.plaintextSha256());
        var rendered = new CdsExportEformRenderings.Rendering("1", null, "", "", field,
                new CdsExportCapturedTextRowDto(table, key, Map.of(
                        "fdid", "1", "outcome", "RENDERED", "content", "sha256:" + values.plaintextSha256())));
        var refused = new CdsExportEformRenderings.Rendering("2", CdsExportEformRenderService.Reason.TIMEOUT,
                "", "", null, new CdsExportCapturedTextRowDto(table, CdsExportPatientTableSourceReader.key(2),
                Map.of("fdid", "2", "outcome", "UNAVAILABLE", "reason", "TIMEOUT")));
        var removed = new CdsExportDataSummaryOccurrenceService.Hidden(eform(3, "0"),
                CdsExportDataSummaryOccurrenceService.Withheld.REMOVED_EFORM);
        var plan = new CdsExportDataSummaryOccurrenceService.Plan(List.of(eform(1, "1"), eform(2, "1")),
                CdsExportDataSummaryHtmlComposer.Patient.of(Map.of()), List.of(removed),
                Map.of("1", rendered, "2", refused));

        String xml = chart.export(plan, mock(Printer.class), letter());
        assertThat(chart.files).hasSize(3);
        assertThat(chart.pdf(CdsExportDataSummaryOccurrenceService.renderedIdentity(KEY, "1"))).isEqualTo(pdf);
        assertThat(chart.receipts).extracting(CdsExportClinicalOccurrenceService.Receipt::table)
                .containsExactly("eform_data", table, "eform_data");
        assertThat(xml).contains("Synthetic letter 1", "rendering timed out").doesNotContain("Synthetic letter 3");
    }

    @Test
    void shouldKeepTheFirstAttachmentAndExplainConflicts_withoutReplacingSavedData() throws Exception {
        var group = request();
        var plan = plan(group);
        var printer = mock(Printer.class);
        var service = service(printer);
        var control = mock(CdsExportRunControl.class);
        when(printer.readObject()).thenReturn("_form");
        when(control.recordReadable(27, "_form")).thenReturn(true);
        byte[] fhir = "{}".getBytes(StandardCharsets.UTF_8);
        when(printer.answers(group, plan, null)).thenReturn(java.util.Optional.of(fhir));
        var original = "<savedForm/>".getBytes(StandardCharsets.UTF_8);
        var summary = CdsExportDataSummaryPdfService.withSavedForm(letter(), original);
        var result = service.attachAnswers(summary, printer, group, plan, 27, control);
        assertThat(result.notice()).contains("FORM_XML_FAILED", "answers.fhir.json");
        var files = CdsExportDataSummaryPdfService.attachments(result.pdf());
        assertThat(files.get("saved-form.xml")).isEqualTo(original);
        assertThat(files.get("answers.fhir.json")).isEqualTo(fhir);
        var retry = service.attachAnswers(result.pdf(), printer, group, plan, 27, control);
        assertThat(retry.notice()).contains("RENDER_FAILED");
        assertThat(retry.pdf()).isSameAs(result.pdf());
    }
}
