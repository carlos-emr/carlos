/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.commn.web;

import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.db.LegacyJdbcQuery;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.data.ReportBusyNotice;
import io.github.carlos_emr.carlos.test.base.CarlosWebTestBase;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.support.ReportLoginCounter;
import io.github.carlos_emr.carlos.utility.ReportCapacityException;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.sf.jasperreports.engine.*;
import net.sf.jasperreports.engine.data.JRMapCollectionDataSource;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.openpdf.text.Document;
import org.openpdf.text.Paragraph;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.PdfWriter;
import org.openpdf.text.pdf.parser.PdfTextExtractor;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Tests referral-label PDF content, atomic failure handling, authorization and request limits.
 * @since 2026-09-19
 */
@Tag("unit")
class ReferralLabelUnitTest extends CarlosWebTestBase {
    private PrintReferralLabel2Action action() throws Exception {
        replaceSpringUtilsBean(SecurityInfoManager.class, mockSecurityInfoManager);
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_demographic"), eq("r"), isNull())).thenReturn(true);
        PrintReferralLabel2Action action = spy(new PrintReferralLabel2Action());
        doReturn(mock(JasperReport.class)).when(action).loadTemplate();
        return action;
    }

    private byte[] pdf(String text) throws Exception {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        Document document = new Document();
        PdfWriter.getInstance(document, output);
        document.open();
        document.add(new Paragraph(text));
        document.close();
        return output.toByteArray();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"Dr."})
    void shouldRenderNameAndAddress_whenSalutationIsOptional(String salutation) throws Exception {
        assertLabel(salutation, "TestGiven", "TestFamily");
    }

    @Test
    void shouldKeepNameAndAddressOnOneLabel_whenClinicianNameIsLong() throws Exception {
        assertLabel(null, "LabelOne", "FAKE-PWf5b5452cd8a26196");
    }

    private void assertLabel(String salutation, String firstName, String lastName) throws Exception {
        try (var template = getClass().getResourceAsStream("/org/oscarehr/common/web/reflabel.xml")) {
            JasperReport report = JasperCompileManager.compileReport(template);
            assertThat(report.getQuery().getText()).contains("$P{billingreferral_no}");
            Map<String, Object> row = new HashMap<>();
            row.put("salutation", salutation);
            row.put("fName", firstName);
            row.put("lName", lastName);
            row.put("address", "123 Fixture Street");
            JasperPrint print = JasperFillManager.fillReport(report, new HashMap<>(),
                    new JRMapCollectionDataSource(List.of(row)));
            try (PdfReader reader = new PdfReader(JasperExportManager.exportReportToPdf(print))) {
                assertThat(reader.getNumberOfPages()).isEqualTo(1);
                assertThat(new PdfTextExtractor(reader).getTextFromPage(1))
                        .contains(firstName, lastName, "123 Fixture Street").doesNotContain("null");
            }
        }
    }

    @Test
    void shouldReturnCompleteBatch_whenAllLabelsRender() throws Exception {
        PrintReferralLabel2Action action = action();
        mockRequest.setParameter("ids", "1,2");
        doReturn(pdf("First label")).when(action).renderLabel(any(), eq("1"));
        doReturn(pdf("Second label")).when(action).renderLabel(any(), eq("2"));
        assertThat(action.execute()).isEqualTo("none");
        assertThat(mockResponse.getContentType()).isEqualTo("application/pdf");
        try (PdfReader reader = new PdfReader(mockResponse.getContentAsByteArray())) {
            assertThat(reader.getNumberOfPages()).isEqualTo(2);
            assertThat(new PdfTextExtractor(reader).getTextFromPage(1)).contains("First label");
            assertThat(new PdfTextExtractor(reader).getTextFromPage(2)).contains("Second label");
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldConsumeOnlyThePrintedSnapshot_whenAnotherTabChangesTheChecklist(boolean changed) throws Exception {
        var action = action();
        var original = mock(ProfessionalSpecialist.class);
        when(original.getId()).thenReturn(7);
        var next = mock(ProfessionalSpecialist.class);
        when(next.getId()).thenReturn(8);
        var session = mockRequest.getSession();
        session.setAttribute("billingReferralAdminCheckList", List.of(original));
        mockRequest.setParameter("useCheckList", "true");
        mockRequest.setParameter("revision", "0");
        doAnswer(invocation -> {
            if (changed) ReferralLabelChecklist.publish(session, List.of(next));
            return pdf("Printed selection");
        }).when(action).renderLabel(any(), eq("7"));

        assertThat(action.execute()).isEqualTo("none");
        assertThat(mockResponse.getContentType()).isEqualTo("application/pdf");
        assertThat(session.getAttribute("billingReferralAdminCheckList"))
                .isEqualTo(changed ? List.of(next) : List.of());
    }

    @Test
    void shouldRejectAStaleChecklistBeforeRendering_withoutConsumingTheNewSelection() throws Exception {
        var action = action();
        var session = mockRequest.getSession();
        var selected = List.of(mock(ProfessionalSpecialist.class));
        long latest = ReferralLabelChecklist.publish(session, selected);
        mockRequest.setParameter("useCheckList", "true");
        mockRequest.setParameter("revision", "0");

        action.execute();

        assertThat(mockResponse.getStatus()).isEqualTo(409);
        assertThat(mockResponse.getHeader(ReferralLabelChecklist.REVISION_HEADER)).isEqualTo(Long.toString(latest));
        assertThat(mockResponse.getContentAsByteArray()).isEmpty();
        assertThat(session.getAttribute(ReferralLabelChecklist.SELECTION)).isSameAs(selected);
        verify(action, never()).loadTemplate();
    }

    @Test
    void shouldPreserveChecklistAndReturnError_whenLaterLabelFails() throws Exception {
        PrintReferralLabel2Action action = action();
        ProfessionalSpecialist first = mock(ProfessionalSpecialist.class);
        ProfessionalSpecialist second = mock(ProfessionalSpecialist.class);
        when(first.getId()).thenReturn(1);
        when(second.getId()).thenReturn(2);
        List<ProfessionalSpecialist> selected = new ArrayList<>(List.of(first, second));
        mockRequest.getSession().setAttribute("billingReferralAdminCheckList", selected);
        mockRequest.setParameter("useCheckList", "true");
        mockRequest.setParameter("revision", "0");
        doReturn(pdf("First label")).when(action).renderLabel(any(), eq("1"));
        doThrow(new JRException("sensitive template detail")).when(action).renderLabel(any(), eq("2"));
        assertThat(action.execute()).isEqualTo("none");
        assertThat(mockResponse.getStatus()).isEqualTo(500);
        assertThat(mockResponse.getContentAsByteArray()).isEmpty();
        assertThat(mockResponse.getErrorMessage()).doesNotContain("sensitive template detail");
        assertThat(mockRequest.getSession().getAttribute("billingReferralAdminCheckList")).isSameAs(selected);
    }

    @Test
    void shouldSayTheServerIsBusyAndKeepTheChecklist_whenEveryReportSessionIsInUse() throws Exception {
        PrintReferralLabel2Action action = action();
        ProfessionalSpecialist specialist = mock(ProfessionalSpecialist.class);
        when(specialist.getId()).thenReturn(1);
        List<ProfessionalSpecialist> selected = new ArrayList<>(List.of(specialist));
        mockRequest.getSession().setAttribute("billingReferralAdminCheckList", selected);
        mockRequest.setParameter("useCheckList", "true");
        mockRequest.setParameter("revision", "0");
        doThrow(new ReportCapacityException()).when(action).renderLabel(any(), eq("1"));
        try (LogCapture logs = LogCapture.forLogger(PrintReferralLabel2Action.class)) {
            assertThat(action.execute()).isEqualTo("none");
            assertThat(logs.events()).isEmpty();
        }
        assertThat(mockResponse.getStatus()).isEqualTo(503);
        assertThat(mockResponse.getContentAsByteArray()).isEmpty();
        assertThat(mockRequest.getAttribute(ReportBusyNotice.ATTRIBUTE)).isEqualTo(true);
        assertThat(mockRequest.getSession().getAttribute("billingReferralAdminCheckList")).isSameAs(selected);
    }

    @Test
    void shouldReturnErrorWithoutPdf_whenTemplateCannotCompile() throws Exception {
        PrintReferralLabel2Action action = action();
        mockRequest.setParameter("billingreferralNo", "1");
        doThrow(new JRException("private path")).when(action).loadTemplate();
        action.execute();
        assertThat(mockResponse.getStatus()).isEqualTo(500);
        assertThat(mockResponse.getContentAsByteArray()).isEmpty();
        assertThat(mockResponse.getErrorMessage()).doesNotContain("private path");
    }

    @Test
    void shouldRejectEmptySelection_withoutGeneratingLabels() throws Exception {
        PrintReferralLabel2Action action = action();
        mockRequest.setParameter("useCheckList", "true");
        mockRequest.setParameter("revision", "0");
        action.execute();
        assertThat(mockResponse.getStatus()).isEqualTo(400);
        verify(action, never()).loadTemplate();
    }

    @Test
    void shouldRefuseTheWholeBatch_whenTheSelectionHoldsSomethingElse() throws Exception {
        PrintReferralLabel2Action action = action();
        ProfessionalSpecialist specialist = mock(ProfessionalSpecialist.class);
        when(specialist.getId()).thenReturn(1);
        List<Object> selected = new ArrayList<>(List.of(specialist, "not a referral"));
        mockRequest.getSession().setAttribute("billingReferralAdminCheckList", selected);
        mockRequest.setParameter("useCheckList", "true");
        mockRequest.setParameter("revision", "0");
        action.execute();
        assertThat(mockResponse.getStatus()).isEqualTo(400);
        verify(action, never()).loadTemplate();
        assertThat(mockRequest.getSession().getAttribute("billingReferralAdminCheckList")).isSameAs(selected);
    }

    @Test
    void shouldAnswerThatAReferralIsGone_whenItsLabelHasNoPage() throws Exception {
        PrintReferralLabel2Action action = action();
        mockRequest.setParameter("ids", "1");
        try (var jdbc = mockStatic(LegacyJdbcQuery.class);
             var fill = mockStatic(JasperFillManager.class)) {
            jdbc.when(() -> LegacyJdbcQuery.openReportConnection(anyLong())).thenReturn(mock(java.sql.Connection.class));
            fill.when(() -> JasperFillManager.fillReport(any(JasperReport.class), any(), any(java.sql.Connection.class)))
                    .thenReturn(new JasperPrint());
            assertThat(action.execute()).isEqualTo("none");
        }
        assertThat(mockResponse.getStatus()).isEqualTo(404);
        assertThat(mockResponse.getErrorMessage()).isEqualTo("A selected referral no longer exists.");
        assertThat(mockResponse.getContentAsByteArray()).isEmpty();
    }

    @Test
    void shouldRejectRequest_whenDemographicPrivilegeIsMissing() throws Exception {
        PrintReferralLabel2Action action = action();
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_demographic"), eq("r"), isNull())).thenReturn(false);
        mockRequest.setParameter("billingreferralNo", "1");
        assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class);
        verify(action, never()).loadTemplate();
        assertThat(mockResponse.getContentAsByteArray()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"12345678901", "0", "-1", "invalid"})
    void shouldRejectInvalidIdentifier_beforeLoadingTemplate(String id) throws Exception {
        PrintReferralLabel2Action action = action();
        mockRequest.setParameter("billingreferralNo", id);
        action.execute();
        assertThat(mockResponse.getStatus()).isEqualTo(400);
        verify(action, never()).loadTemplate();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldRejectOversizedBatch_beforeLoadingTemplate(boolean checklist) throws Exception {
        PrintReferralLabel2Action action = action();
        List<ProfessionalSpecialist> selected = new ArrayList<>();
        if (checklist) {
            ProfessionalSpecialist specialist = mock(ProfessionalSpecialist.class);
            when(specialist.getId()).thenReturn(1);
            selected.addAll(java.util.Collections.nCopies(PrintReferralLabel2Action.MAX_LABELS_PER_BATCH + 1, specialist));
            mockRequest.getSession().setAttribute("billingReferralAdminCheckList", selected);
            mockRequest.setParameter("useCheckList", "true");
            mockRequest.setParameter("revision", "0");
        } else {
            mockRequest.setParameter("ids", String.join(",", java.util.Collections.nCopies(
                    PrintReferralLabel2Action.MAX_LABELS_PER_BATCH + 1, "1")));
        }
        action.execute();
        assertThat(mockResponse.getStatus()).isEqualTo(400);
        assertThat(mockResponse.getErrorMessage()).contains("200");
        verify(action, never()).loadTemplate();
        if (checklist) assertThat(mockRequest.getSession().getAttribute("billingReferralAdminCheckList")).isSameAs(selected);
    }

    @Test
    void shouldRenderEveryRequestedCopy_whenBatchIsAtLimit() throws Exception {
        PrintReferralLabel2Action action = action();
        mockRequest.setParameter("ids", String.join(",", java.util.Collections.nCopies(
                PrintReferralLabel2Action.MAX_LABELS_PER_BATCH, "1")));
        doReturn(pdf("Requested label")).when(action).renderLabel(any(), eq("1"));
        action.execute();
        assertThat(mockResponse.getStatus()).isEqualTo(200);
        try (PdfReader reader = new PdfReader(mockResponse.getContentAsByteArray())) {
            assertThat(reader.getNumberOfPages()).isEqualTo(PrintReferralLabel2Action.MAX_LABELS_PER_BATCH);
        }
    }

    @Test
    void shouldCloseConnectionBeforePdfExportAndBoundQueryTimeout_whenRenderingLabel() throws Exception {
        String timeoutKey = net.sf.jasperreports.engine.query.JRJdbcQueryExecuterFactory.PROPERTY_JDBC_QUERY_TIMEOUT;
        PrintReferralLabel2Action action = action();
        var template = mock(net.sf.jasperreports.engine.JasperReport.class);
        var connection = mock(java.sql.Connection.class);
        var print = new net.sf.jasperreports.engine.JasperPrint();
        print.addPage(new net.sf.jasperreports.engine.base.JRBasePrintPage());
        when(template.getProperty(timeoutKey)).thenReturn(null, "15");
        try (var jdbc = org.mockito.Mockito.mockStatic(io.github.carlos_emr.carlos.db.LegacyJdbcQuery.class);
             var fill = org.mockito.Mockito.mockStatic(net.sf.jasperreports.engine.JasperFillManager.class);
             var export = org.mockito.Mockito.mockStatic(net.sf.jasperreports.engine.JasperExportManager.class)) {
            jdbc.when(() -> io.github.carlos_emr.carlos.db.LegacyJdbcQuery.openReportConnection(org.mockito.ArgumentMatchers.anyLong())).thenReturn(connection);
            fill.when(() -> net.sf.jasperreports.engine.JasperFillManager.fillReport(eq(template), any(), eq(connection)))
                    .thenReturn(print);
            export.when(() -> net.sf.jasperreports.engine.JasperExportManager.exportReportToPdf(print))
                    .thenAnswer(call -> {
                        verify(connection, org.mockito.Mockito.atLeastOnce()).close();
                        return pdf("Bounded label");
                    });

            byte[] first = action.renderLabel(template, "1");
            assertThat(first).isNotEmpty();
            verify(template).setProperty(timeoutKey, "30");

            byte[] second = action.renderLabel(template, "2");
            assertThat(second).isNotEmpty();
            verify(template).setProperty(timeoutKey, "30");
        }
    }

    /** Outside the test's own transaction, whose clinical connection would rule out report work on this thread. */
    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void shouldLogInToTheDatabaseOnce_forAWholeBatch() throws Exception {
        PrintReferralLabel2Action action = action();
        mockRequest.setParameter("ids", "1,2,3");
        var print = new JasperPrint();
        print.addPage(new net.sf.jasperreports.engine.base.JRBasePrintPage());
        byte[] label = pdf("Batch label");
        try (var source = new ReportLoginCounter();
             var jdbc = mockStatic(LegacyJdbcQuery.class);
             var fill = mockStatic(JasperFillManager.class);
             var export = mockStatic(JasperExportManager.class)) {
            jdbc.when(() -> LegacyJdbcQuery.openReportConnection(anyLong()))
                    .thenAnswer(call -> source.openReportConnection(call.getArgument(0)));
            fill.when(() -> JasperFillManager.fillReport(any(JasperReport.class), any(), any(java.sql.Connection.class)))
                    .thenReturn(print);
            export.when(() -> JasperExportManager.exportReportToPdf(print)).thenReturn(label);

            assertThat(action.execute()).isEqualTo("none");

            fill.verify(() -> JasperFillManager.fillReport(any(JasperReport.class), any(), any(java.sql.Connection.class)), times(3));
            assertThat(source.logins()).isEqualTo(1);
            assertThat(source.getReportMetrics().active()).isZero();
        }
        try (PdfReader reader = new PdfReader(mockResponse.getContentAsByteArray())) {
            assertThat(reader.getNumberOfPages()).isEqualTo(3);
        }
    }

}
