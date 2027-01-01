/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.casemgmt.print;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.casemgmt.dao.IssueDAO;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementPrintPdf;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.dao.DxresearchDAO;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.dao.PreventionDao;
import io.github.carlos_emr.carlos.commn.dao.RelationshipsDao;
import io.github.carlos_emr.carlos.commn.model.Allergy;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Dxresearch;
import io.github.carlos_emr.carlos.commn.model.Prevention;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.prevention.PreventionDateService;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import java.io.ByteArrayOutputStream;
import java.sql.Date;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** Synthetic PDF regressions for the two chart print routes (#7316). */
@Tag("unit")
@Tag("report")
class OscarChartPrinterClinicalSectionsUnitTest extends CarlosUnitTestBase {
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final Demographic patient = new Demographic();
    private ProviderDao providers;
    private OscarAppointmentDao appointments;
    private PreventionDao preventions;
    private TicklerManager ticklers;

    @BeforeEach
    void setUpPrinter() {
        patient.setDemographicNo(7316);
        providers = createAndRegisterMock(ProviderDao.class);
        createAndRegisterMock(DemographicCustDao.class);
        createAndRegisterMock(DemographicDao.class);
        createAndRegisterMock(DemographicExtDao.class);
        createAndRegisterMock(RelationshipsDao.class);
        appointments = createAndRegisterMock(OscarAppointmentDao.class);
        preventions = createAndRegisterMock(PreventionDao.class);
        ticklers = createAndRegisterMock(TicklerManager.class);
        registerMock(PreventionDateService.class, new PreventionDateService(mock(PartialDateDao.class)));
        Clinic clinic = new Clinic();
        clinic.setId(1);
        clinic.setClinicName("Synthetic clinic");
        when(createAndRegisterMock(ClinicDAO.class).getClinic()).thenReturn(clinic);
    }

    private static List<String> pages(ByteArrayOutputStream out) throws Exception {
        List<String> text = new ArrayList<>();
        try (var pdf = Loader.loadPDF(out.toByteArray())) {
            PDFTextStripper stripper = new PDFTextStripper();
            for (int index = 1; index <= pdf.getNumberOfPages(); index++) {
                stripper.setStartPage(index);
                stripper.setEndPage(index);
                text.add(stripper.getText(pdf));
            }
        }
        return text;
    }

    @Test
    void shouldWrapTheConfidentialityNoticeOnBothRoutes_whenItExceedsThePageWidth() throws Exception {
        String notice = "START-NOTICE " + "Synthetic confidential chart. ".repeat(15) + "END-NOTICE";
        var whole = new ByteArrayOutputStream();
        var chart = new ByteArrayOutputStream();
        try (var site = mockStatic(CarlosProperties.class, CALLS_REAL_METHODS)) {
            site.when(CarlosProperties::getConfidentialityStatement).thenReturn(notice);
            try (var printer = new OscarChartPrinter(request, whole)) {
                printer.setDemographic(patient);
                printer.printDocHeaderFooter();
            }
            var selected = new CaseManagementPrintPdf(request, chart);
            selected.printDocHeaderFooter();
            selected.finish();
        }
        for (var output : List.of(whole, chart)) {
            String page = pages(output).getFirst();
            assertThat(page.replaceAll("\\s+", " ")).contains(notice);
            assertThat(page.lines().filter(line -> line.contains("START-NOTICE")).findFirst().orElseThrow())
                    .doesNotContain("END-NOTICE");
        }
    }

    @Test
    void shouldExcludeArchivedAllergiesAndKeepHeadingWithFirstEntry_whenReactionCrossesPages() throws Exception {
        var archived = new Allergy();
        archived.setDescription("FAKE-ARCHIVED");
        archived.setArchived(true);
        var active = new Allergy();
        active.setDescription("FAKE-ACTIVE");
        active.setReaction("Long reaction\n".repeat(90) + "REACTION-END");
        active.setSeverityOfReaction("3");
        var output = new ByteArrayOutputStream();
        try (var printer = new OscarChartPrinter(request, output)) {
            var filler = new org.openpdf.text.Paragraph("Preceding section", printer.getFont());
            filler.setLeading(printer.getDocument().top() - printer.getDocument().bottom() - 40);
            printer.getDocument().add(filler);
            printer.printAllergies(List.of(archived, active));
        }
        List<String> text = pages(output);
        assertThat(text.getFirst()).contains("Preceding section").doesNotContain("Allergies");
        assertThat(text.get(1)).contains("Allergies", "FAKE-ACTIVE");
        assertThat(text.getLast()).contains("REACTION-END", "Severity: Severe");
        assertThat(String.join("", text)).doesNotContain("FAKE-ARCHIVED");
    }

    @Test
    void shouldKeepAvailableHistoryAndFollowingSections_whenLegacyFieldsOrProvidersAreMissing() throws Exception {
        var before = new Appointment();
        before.setAppointmentDate(Date.valueOf("2026-08-01"));
        before.setReason("VISIT-FIRST");
        before.setProviderNo("999996");
        var givenNameOnly = new Provider();
        givenNameOnly.setFirstName("DANA");
        when(providers.getProvider("999996")).thenReturn(givenNameOnly);
        var incomplete = new Appointment();
        incomplete.setProviderNo("999997");
        incomplete.setStartTime(java.sql.Time.valueOf("09:15:00"));
        incomplete.setNotes("VISIT-PARTIAL");
        var after = new Appointment();
        after.setAppointmentDate(Date.valueOf("2026-08-03"));
        after.setStartTime(java.sql.Time.valueOf("11:20:00"));
        after.setEndTime(java.sql.Time.valueOf("11:45:00"));
        after.setReason("VISIT-LAST");
        after.setProviderNo("999998");
        var provider = new Provider();
        provider.setLastName("DOCTOR");
        when(providers.getProvider("999998")).thenReturn(provider);
        when(appointments.getAppointmentHistory(7316)).thenReturn(List.of(before, incomplete, after));

        var legacy = new Tickler();
        legacy.setCreator("999997");
        legacy.setPriority(null);
        legacy.setStatus(null);
        legacy.setServiceDate(null);
        legacy.setMessage("TASK-PARTIAL");
        var next = new Tickler();
        next.setStatus(Tickler.STATUS.A);
        next.setMessage("TASK-LAST");
        when(ticklers.getTicklers(any(), any())).thenReturn(List.of(legacy, next));
        var diagnosis = new Dxresearch();
        diagnosis.setStartDate(null);
        diagnosis.setStatus('C');
        when(createAndRegisterMock(DxresearchDAO.class).getDxResearchItemsByPatient(7316))
                .thenReturn(List.of(diagnosis));
        createAndRegisterMock(IssueDAO.class);
        var note = new CaseManagementNote();
        note.setNote("CHART-END");

        var output = new ByteArrayOutputStream();
        try (var printer = new OscarChartPrinter(request, output)) {
            printer.setDemographic(patient);
            printer.printDocHeaderFooter();
            printer.printMasterRecord();
            printer.setNewPage(true);
            printer.printAppointmentHistory();
            printer.setNewPage(true);
            printer.printTicklers(new LoggedInInfo());
            printer.printDiseaseRegistry();
            printer.printNotes(List.of(note), true);
        }
        String chart = String.join("\n", pages(output));
        assertThat(chart.lines().map(String::strip).filter(line -> line.contains("VISIT-")))
                .containsExactly("2026-08-01 VISIT-FIRST DANA",
                        "09:15 VISIT-PARTIAL",
                        "2026-08-03 11:20 11:45 VISIT-LAST DOCTOR");
        assertThat(chart).contains("Priority: Unknown", "Status: Unknown", "Status: Active", "Status: Resolved")
                .containsSubsequence("VISIT-LAST", "TASK-PARTIAL", "TASK-LAST", "Disease Registry", "CHART-END")
                .doesNotContain("null");
    }

    @Test
    void shouldRepeatAppointmentHeadersOnEveryPage_andKeepLongNotes() throws Exception {
        var visit = new Appointment();
        visit.setAppointmentDate(Date.valueOf("2026-08-01"));
        visit.setStartTime(Date.valueOf("2026-08-01"));
        visit.setEndTime(Date.valueOf("2026-08-01"));
        visit.setProviderNo("999998");
        visit.setReason("FAKE-REASON");
        visit.setNotes("Continuation\n".repeat(110) + "VISIT-END");
        when(appointments.getAppointmentHistory(7316)).thenReturn(List.of(visit));
        var provider = new Provider();
        provider.setLastName("FAKE-DOCTOR");
        when(providers.getProvider("999998")).thenReturn(provider);
        var output = new ByteArrayOutputStream();
        try (var printer = new OscarChartPrinter(request, output)) {
            printer.setDemographic(patient);
            printer.printAppointmentHistory();
        }
        var text = pages(output);
        assertThat(text).hasSizeGreaterThan(1).allSatisfy(page ->
                assertThat(page).contains("Date", "From", "To", "Reason", "Provider", "Notes"));
        assertThat(text.getFirst()).contains("FAKE-REASON");
        assertThat(text.getLast()).contains("VISIT-END");
    }

    @Test
    void shouldExpandStatusCodesAndSkipEmptySections_whenNoVisibleEntriesRemain() throws Exception {
        patient.setRosterStatus("NR");
        patient.setPatientStatus("AC");
        var archived = new Allergy();
        archived.setDescription("FAKE-REMOVED");
        archived.setArchived(true);
        var task = new Tickler();
        task.setStatus(Tickler.STATUS.A);
        task.setMessage("Follow up");
        when(ticklers.getTicklers(any(), any())).thenReturn(List.of(task));
        var output = new ByteArrayOutputStream();
        try (var printer = new OscarChartPrinter(request, output)) {
            printer.setDemographic(patient);
            printer.printMasterRecord();
            printer.printAppointmentHistory();
            printer.printAllergies(List.of(archived));
            printer.printCurrentIssues(List.of());
            printer.printTicklers(new LoggedInInfo());
        }
        assertThat(String.join("", pages(output))).contains("Patient Status: Active", "Roster Status: Not rostered",
                "Status: Active", "Follow up").doesNotContain("FAKE-REMOVED", "Allergies", "Current Issues", "Reason");
    }

    @Test
    void shouldPrintPreventionOutcomesOnBothRoutes_andKeepHistoryAnswersDistinct() throws Exception {
        Prevention flu = new Prevention();
        flu.setPreventionType("Flu");
        flu.setRefused(true);
        Prevention td = new Prevention();
        td.setPreventionType("Td");
        td.setIneligible(true);
        Prevention mmr = new Prevention();
        mmr.setPreventionType("MMR");
        mmr.setCompletedExternally(true);
        Prevention smoking = new Prevention();
        smoking.setPreventionType("Smoking");
        smoking.setIneligible(true);
        Prevention given = new Prevention();
        given.setPreventionType("Polio");
        var rows = List.of(flu, td, mmr, smoking, given);
        when(preventions.findNotDeletedByDemographicId(7316)).thenReturn(rows);
        var whole = new ByteArrayOutputStream();
        try (var printer = new OscarChartPrinter(request, whole)) {
            printer.setDemographic(patient);
            printer.printPreventions();
        }
        var chart = new ByteArrayOutputStream();
        var selected = new CaseManagementPrintPdf(request, chart);
        selected.printDocHeaderFooter();
        selected.printPreventions(rows);
        selected.finish();
        assertThat(pages(whole).getFirst()).contains("Flu Unknown (Refused)", "Td Unknown (Ineligible)",
                "MMR Unknown (Completed externally)", "Smoking Unknown (Previous)", "Polio Unknown (Completed)");
        assertThat(pages(chart).getFirst()).contains("Flu (Refused)", "Td (Ineligible)",
                "MMR (Completed externally)", "Smoking (Previous)", "Polio (Completed)");
    }

    @Test
    void shouldDescribeEmptySelectionsWithoutHeadingOnlyPages_whenAllRowsAreExcluded() throws Exception {
        var deleted = new Prevention();
        deleted.setPreventionType("FAKE-DELETED");
        deleted.setDeleted(true);
        var expired = mock(RxPrescriptionData.Prescription.class);
        var archived = mock(RxPrescriptionData.Prescription.class);
        when(archived.isCurrent()).thenReturn(true);
        when(archived.isArchived()).thenReturn(true);
        var whole = new ByteArrayOutputStream();
        var chart = new ByteArrayOutputStream();
        try (var _ = mockConstruction(RxPrescriptionData.class, (dao, context) ->
                when(dao.getUniquePrescriptionsByPatient(7316)).thenReturn(
                        new RxPrescriptionData.Prescription[]{expired, archived}))) {
            try (var printer = new OscarChartPrinter(request, whole)) {
                printer.printRx("7316");
            }
            var selected = new CaseManagementPrintPdf(request, chart);
            selected.printDocHeaderFooter();
            selected.setNewPage(true);
            selected.printRx("7316");
            selected.printPreventions(List.of(deleted));
            selected.printAllergies(List.of());
            selected.finish();
        }
        assertThat(pages(whole)).singleElement().asString().contains("Current medications", "No current medications");
        assertThat(pages(chart)).singleElement().asString().contains("Current medications", "No current medications",
                "No preventions found", "No allergies found").doesNotContain("FAKE-DELETED", "Rx History");
    }
}
