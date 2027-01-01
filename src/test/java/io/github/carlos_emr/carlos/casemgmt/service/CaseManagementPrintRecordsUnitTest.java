/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.casemgmt.service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.clinic.ClinicData;
import io.github.carlos_emr.carlos.commn.dao.AllergyDao;
import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.model.CtlDocument;
import io.github.carlos_emr.carlos.commn.model.CtlDocumentPK;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReport;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportParser;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import io.github.carlos_emr.carlos.managers.PreventionManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.List;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.openpdf.text.Paragraph;
import org.openpdf.text.pdf.PdfWriter;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Real notes, stored PDF copies, HRM binary rendering and final PDF assembly on synthetic charts. */
@Tag("unit")
@Tag("security")
class CaseManagementPrintRecordsUnitTest extends CarlosUnitTestBase {
    private static final LocalDate DAY = LocalDate.of(2026, 10, 15);
    @TempDir Path directory;
    private final LoggedInInfo login = mock(LoggedInInfo.class);
    private final ByteArrayOutputStream output = new ByteArrayOutputStream();
    private DocumentDao documents;
    private CtlDocumentDao owners;
    private PatientLabRoutingDao routes;
    private final List<CtlDocument> filedDocuments = new ArrayList<>();
    private HRMDocumentToDemographicDao links;
    private HRMDocumentDao reports;
    private SecurityInfoManager security;

    @BeforeEach
    void setUpChart() {
        documents = createAndRegisterMock(DocumentDao.class);
        owners = createAndRegisterMock(CtlDocumentDao.class);
        links = createAndRegisterMock(HRMDocumentToDemographicDao.class);
        reports = createAndRegisterMock(HRMDocumentDao.class);
        security = createAndRegisterMock(SecurityInfoManager.class);
        routes = createAndRegisterMock(PatientLabRoutingDao.class);
        createAndRegisterMock(QueueDocumentLinkDao.class);
        createAndRegisterMock(PreventionManager.class);
        createAndRegisterMock(AllergyDao.class);
        var manager = createAndRegisterMock(CaseManagementManager.class);
        when(owners.findDemographicLinksByDocumentNos(anyCollection())).thenReturn(filedDocuments);
        when(security.readOnlySnapshot(any(), any())).thenCallRealMethod();
        when(security.hasPrivilegeReadOnlyOrThrow(login, "_edoc", "r", null)).thenReturn(true);
        when(security.hasPrivilegeReadOnlyOrThrow(login, "_edoc", "r", "101")).thenReturn(true);
        when(login.getLoggedInProviderNo()).thenReturn("999999");
        when(security.isAllowedAccessToPatientRecord(login, 101)).thenReturn(true);
        for (String object : List.of("_demographic", "_hrm", "_edoc")) {
            when(security.hasPrivilege(login, object, "r", null)).thenReturn(true);
            when(security.hasPrivilege(login, object, "r", "101")).thenReturn(true);
            when(security.hasPrivilegeReadOnly(login, object, "r", "101")).thenReturn(true);
        }
        var note = new CaseManagementNote();
        note.setId(1L);
        note.setDemographic_no("101");
        note.setProviderNo("999999");
        note.setObservation_date(java.sql.Timestamp.valueOf(DAY.atStartOfDay()));
        note.setNote("FAKENOTE");
        when(manager.getDemoName("101")).thenReturn("FAKE Patient");
        when(manager.getNotes("101")).thenReturn(List.of(note));
        when(manager.getNotesInDateRange(eq("101"), any(), any())).thenReturn(List.of(note));
        when(manager.getNote("1")).thenReturn(note);
        when(manager.filterNotes(eq(login), eq("999999"), anyCollection(), any()))
                .thenAnswer(call -> new ArrayList<CaseManagementNote>(call.getArgument(2)));
    }

    @ParameterizedTest
    @CsvSource({"false,false", "true,false", "false,true", "true,true"})
    void shouldPrintOnlyAuthorizedRecordsOnce_whenSelectingIndependentSections(boolean docs, boolean hrm)
            throws Exception {
        if (docs) {
            Document own = document(1, 101, DAY);
            Files.write(directory.resolve("1.PDF"), pdf("FAKEDOCUMENT"));
            // Missing files would fail the print if these filtered rows were ever opened.
            var candidates = List.of(own, own,
                    document(2, 202, DAY), document(3, 101, DAY.minusDays(1)), document(4, 101, DAY.plusDays(1)));
            when(documents.findActiveByDemographicId(101)).thenReturn(candidates);
        }
        try (var parser = mockStatic(HRMReportParser.class)) {
            if (hrm) {
                var old = report(10, DAY);
                var current = report(11, DAY);
                current.setParentReport(10);
                var row = link(11, 101);
                var filed = List.of(row, row, link(10, 101), link(12, 101), link(13, 101));
                when(links.findByDemographicNo("101")).thenReturn(filed);
                when(links.findByHrmDocumentIds(anyCollection())).thenReturn(List.of(row, link(10, 101),
                        link(12, 101), link(13, 101), link(13, 202)));
                when(links.findByHrmDocumentId(11)).thenReturn(List.of(row));
                when(reports.findByIds(anyCollection())).thenReturn(List.of(current, old,
                        report(12, DAY.plusDays(1)), report(13, DAY)));
                when(reports.findById(11)).thenReturn(List.of(current));
                HRMReport binary = mock(HRMReport.class);
                when(binary.isBinary()).thenReturn(true);
                when(binary.getFileExtension()).thenReturn("pdf");
                when(binary.getBinaryContent()).thenReturn(pdf("FAKEHOSPITAL"));
                parser.when(() -> HRMReportParser.parseReport(login, "11.xml")).thenReturn(binary);
                parser.when(() -> HRMReportParser.parseReport(login, "10.xml")).thenReturn(mock(HRMReport.class));
            }
            print(new ChartPrintRecords(docs, hrm), true);
        }
        try (var result = Loader.loadPDF(output.toByteArray())) {
            assertThat(result.getNumberOfPages()).isEqualTo(1 + (docs ? 1 : 0) + (hrm ? 1 : 0));
            String text = new PDFTextStripper().getText(result);
            assertThat(text).containsOnlyOnce("FAKENOTE");
            if (docs) assertThat(text).containsOnlyOnce("FAKEDOCUMENT");
            else verifyNoInteractions(documents, owners);
            if (hrm) assertThat(text).containsOnlyOnce("FAKEHOSPITAL");
            else verifyNoInteractions(reports, links);
            if (docs && hrm) assertThat(text).containsSubsequence("FAKENOTE", "FAKEDOCUMENT", "FAKEHOSPITAL");
        }
        if (docs) assertThat(directory.resolve("1.PDF")).isRegularFile();
    }

    @Test
    void shouldWithholdTheEntirePrint_whenAnAuthorizedFileIsMissingOrCorrupt() throws Exception {
        Document missing = document(1, 101, DAY.minusDays(1));
        when(documents.findActiveByDemographicId(101)).thenReturn(List.of(missing));
        var selection = new ChartPrintRecords(true, false);
        assertThatThrownBy(() -> print(selection, false)).isInstanceOf(IOException.class);
        Files.writeString(directory.resolve("1.PDF"), "FAKE damaged content");
        assertThatThrownBy(() -> print(selection, false)).isInstanceOf(IOException.class);
        missing.setContenttype("application/pdf");
        missing.setDocfilename(null);
        assertThatThrownBy(() -> print(selection, false)).isInstanceOf(IOException.class);
        assertThat(output.size()).isZero();
        assertThat(directory.resolve("1.PDF")).isRegularFile();
    }

    @Test
    void shouldRequireALiveChartLink_evenWhenBothPatientsAreReadable() throws Exception {
        when(security.isAllowedAccessToPatientRecord(login, 202)).thenReturn(true);
        when(security.hasPrivilegeReadOnlyOrThrow(login, "_edoc", "r", "202")).thenReturn(true);
        Document other = document(1, 202, DAY);
        Document removed = document(2, 101, DAY);
        filedDocuments.getLast().setStatus("D");
        Document removedLowercase = document(5, 101, DAY);
        filedDocuments.getLast().setStatus("d");
        Document own = document(3, 101, DAY);
        Document undated = document(4, 101, null);
        when(documents.findActiveByDemographicId(101)).thenReturn(List.of(other, removed, removedLowercase, undated, own));
        Files.write(directory.resolve("3.PDF"), pdf("FAKEDATED"));
        Files.write(directory.resolve("4.PDF"), pdf("FAKEUNDATED"));
        print(new ChartPrintRecords(true, false), false);
        try (var result = Loader.loadPDF(output.toByteArray())) {
            assertThat(result.getNumberOfPages()).isEqualTo(3);
            assertThat(new PDFTextStripper().getText(result)).containsSubsequence("FAKENOTE", "FAKEDATED", "FAKEUNDATED");
        }
    }

    @Test
    void shouldRecognizeOnlyAsciiMediaTypes_whenTheFilenameHasNoPdfExtension() throws Exception {
        Document pdf = document(1, 101, DAY);
        pdf.setDocfilename("scan");
        pdf.setContenttype("ApPlIcAtIoN/PdF");
        Document lookalike = document(2, 101, DAY);
        lookalike.setDocfilename("other");
        // A dotless i compares equal to ASCII i under Java's Unicode case folding.
        lookalike.setContenttype("appl\u0131cation/pdf");
        when(documents.findActiveByDemographicId(101)).thenReturn(List.of(pdf, lookalike));
        Files.write(directory.resolve("scan"), pdf("FAKESCAN"));
        Files.write(directory.resolve("other"), pdf("FAKEOTHER"));
        print(new ChartPrintRecords(true, false), true);
        try (var result = Loader.loadPDF(output.toByteArray())) {
            assertThat(result.getNumberOfPages()).isEqualTo(2);
            assertThat(new PDFTextStripper().getText(result)).containsOnlyOnce("FAKESCAN").doesNotContain("FAKEOTHER");
        }
    }

    @Test
    void shouldIncludeOnlyLivePdfs_whenTheChartOwnsDocumentsByRoutingAlone() throws Exception {
        Document routed = document(1, 101, DAY);
        routed.setDocfilename("scan");
        routed.setContenttype("application/pdf");
        Document image = document(2, 101, DAY);
        image.setDocfilename("image.png");
        Document deleted = document(3, 101, DAY);
        deleted.setStatus(Document.STATUS_DELETED);
        Document shared = document(4, 101, DAY);
        filedDocuments.clear();
        when(documents.findActiveByDemographicId(101)).thenReturn(List.of(routed, image, deleted, shared));
        when(routes.findDocRoutesByDocumentNos(anyCollection())).thenReturn(List.of(
                new PatientLabRouting(1, "DOC", 101), new PatientLabRouting(2, "DOC", 101),
                new PatientLabRouting(3, "DOC", 101), new PatientLabRouting(4, "DOC", 101),
                new PatientLabRouting(4, "DOC", 202)));
        Files.write(directory.resolve("scan"), pdf("FAKEROUTED"));
        print(new ChartPrintRecords(true, false), false);
        try (var result = Loader.loadPDF(output.toByteArray())) {
            assertThat(result.getNumberOfPages()).isEqualTo(2);
            assertThat(new PDFTextStripper().getText(result)).containsOnlyOnce("FAKEROUTED");
        }
    }

    @Test
    void shouldStopBeforeReadingLinks_whenHospitalReportAccessIsRevokedDuringAPrint() {
        when(security.hasPrivilege(login, "_hrm", "r", "101")).thenReturn(false);
        assertThatThrownBy(() -> print(new ChartPrintRecords(false, true), false)).isInstanceOf(IOException.class);
        verifyNoInteractions(links, reports);
        assertThat(output.size()).isZero();
    }

    @Test
    void shouldStopBeforeDisclosure_whenAnAuthorizedHospitalReportIsUnreadable() {
        var filed = List.of(link(11, 101));
        when(links.findByDemographicNo("101")).thenReturn(filed);
        when(links.findByHrmDocumentIds(anyCollection())).thenReturn(filed);
        when(reports.findByIds(anyCollection())).thenReturn(List.of(report(11, DAY)));
        try (var parser = mockStatic(HRMReportParser.class)) {
            assertThatThrownBy(() -> print(new ChartPrintRecords(false, true), true)).isInstanceOf(IOException.class);
            parser.verify(() -> HRMReportParser.parseReport(login, "11.xml"));
        }
        assertThat(output.size()).isZero();
    }

    @Test
    void shouldNotPrintAnUnmarkedResult_whenACancellationCannotBeOrdered() {
        var filed = List.of(link(10, 101), link(11, 101));
        when(links.findByDemographicNo("101")).thenReturn(filed);
        when(links.findByHrmDocumentIds(anyCollection())).thenReturn(filed);
        var current = report(11, DAY);
        current.setParentReport(10);
        when(reports.findByIds(anyCollection())).thenReturn(List.of(report(10, DAY), current));
        HRMReport cancelled = mock(HRMReport.class);
        when(cancelled.getResultStatus()).thenReturn("X");
        try (var parser = mockStatic(HRMReportParser.class)) {
            parser.when(() -> HRMReportParser.parseReport(login, "10.xml")).thenReturn(cancelled);
            parser.when(() -> HRMReportParser.parseReport(login, "11.xml")).thenReturn(mock(HRMReport.class));
            assertThatThrownBy(() -> print(new ChartPrintRecords(false, true), true)).isInstanceOf(IOException.class);
            org.mockito.Mockito.verify(links, org.mockito.Mockito.never()).findByHrmDocumentId(11);
        }
        assertThat(output.size()).isZero();
    }

    @Test
    void shouldWithholdThePrint_whenHospitalReportRenderingFails() {
        var filed = List.of(link(11, 101));
        when(links.findByDemographicNo("101")).thenReturn(filed);
        when(links.findByHrmDocumentIds(anyCollection())).thenReturn(filed);
        when(links.findByHrmDocumentId(11)).thenReturn(filed);
        var current = report(11, DAY);
        when(reports.findByIds(anyCollection())).thenReturn(List.of(current));
        when(reports.findById(11)).thenReturn(List.of(current));
        var emptyAttachment = mock(HRMReport.class);
        when(emptyAttachment.isBinary()).thenReturn(true);
        try (var parser = mockStatic(HRMReportParser.class)) {
            parser.when(() -> HRMReportParser.parseReport(login, "11.xml")).thenReturn(emptyAttachment);
            assertThatThrownBy(() -> print(new ChartPrintRecords(false, true), false)).isInstanceOf(IOException.class);
            org.mockito.Mockito.verify(reports).findById(11);
        }
        assertThat(output.size()).isZero();
    }

    private void print(ChartPrintRecords selection, boolean range) throws Exception {
        var request = new MockHttpServletRequest();
        request.setParameter("demographicNo", "101");
        ChartProgramContext.remember(request, "0");
        var day = GregorianCalendar.from(DAY.atStartOfDay(ZoneId.systemDefault()));
        var properties = mock(CarlosProperties.class);
        when(properties.getProperty("DOCUMENT_DIR")).thenReturn(directory.toString());
        when(properties.getProperty("CMESort", "")).thenReturn("");
        when(properties.isOntarioBillingRegion()).thenReturn(selection.hrm());
        try (var config = mockStatic(CarlosProperties.class); var clinic = mockConstruction(ClinicData.class)) {
            config.when(CarlosProperties::getInstance).thenReturn(properties);
            new CaseManagementPrint(selection).doPrint(login, 101, true, new String[0], false, false,
                    false, false, false, range, day, day, request, output);
        }
    }

    private Document document(int id, int patient, LocalDate date) {
        var document = new Document(id);
        document.setDocfilename(id + ".PDF");
        if (date != null) document.setObservationdate(java.sql.Date.valueOf(date));
        var owner = new CtlDocument();
        owner.setId(new CtlDocumentPK("demographic", patient, id));
        filedDocuments.add(owner);
        return document;
    }

    private static HRMDocumentToDemographic link(int id, int patient) {
        var link = new HRMDocumentToDemographic();
        link.setHrmDocumentId(id);
        link.setDemographicNo(patient);
        return link;
    }

    private static HRMDocument report(int id, LocalDate day) {
        var report = new HRMDocument();
        report.setId(id);
        report.setReportFile(id + ".xml");
        report.setTimeReceived(Date.from(day.atStartOfDay(ZoneId.systemDefault()).toInstant()));
        return report;
    }

    private static byte[] pdf(String marker) throws Exception {
        var bytes = new ByteArrayOutputStream();
        try (var pdf = new org.openpdf.text.Document()) {
            PdfWriter.getInstance(pdf, bytes);
            pdf.open();
            pdf.add(new Paragraph(marker));
        }
        return bytes.toByteArray();
    }
}
