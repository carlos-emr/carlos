/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.commn.service;

import io.github.carlos_emr.carlos.db.LegacyJdbcQuery;
import io.github.carlos_emr.carlos.test.support.ReportLoginCounter;
import java.io.ByteArrayOutputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.sf.jasperreports.engine.*;
import net.sf.jasperreports.engine.data.JRMapCollectionDataSource;
import org.junit.jupiter.api.BeforeEach;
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
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;


/** What stands on a label, and that a batch is whole or not made at all.
 * @since 2026-09-19
 */
@Tag("unit")
class ReferralLabelPdfServiceUnitTest {

    private final ReferralLabelPdfService labels = spy(new ReferralLabelPdfService());

    @BeforeEach
    void setUp() throws Exception {
        doReturn(mock(JasperReport.class)).when(labels).template();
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
        doReturn(pdf("First label")).when(labels).label(any(), eq(1));
        doReturn(pdf("Second label")).when(labels).label(any(), eq(2));
        try (PdfReader reader = new PdfReader(labels.labels(List.of(1, 2)))) {
            assertThat(reader.getNumberOfPages()).isEqualTo(2);
            assertThat(new PdfTextExtractor(reader).getTextFromPage(1)).contains("First label");
            assertThat(new PdfTextExtractor(reader).getTextFromPage(2)).contains("Second label");
        }
    }

    @Test
    void shouldMakeNoPdf_whenALaterLabelFails() throws Exception {
        doReturn(pdf("First label")).when(labels).label(any(), eq(1));
        doThrow(new JRException("FAKE failure")).when(labels).label(any(), eq(2));

        List<Integer> doctors = List.of(1, 2);
        assertThatThrownBy(() -> labels.labels(doctors)).isInstanceOf(JRException.class);
    }

    @Test
    void shouldMakeNoPdf_whenTheTemplateCannotBeRead() throws Exception {
        doThrow(new JRException("FAKE failure")).when(labels).template();

        List<Integer> doctors = List.of(1);
        assertThatThrownBy(() -> labels.labels(doctors)).isInstanceOf(JRException.class);
        verify(labels, never()).label(any(), anyInt());
    }

    @Test
    void shouldSaySo_whenTheDirectoryHasNoSuchDoctor() throws Exception {
        try (var jdbc = mockStatic(LegacyJdbcQuery.class); var fill = mockStatic(JasperFillManager.class)) {
            jdbc.when(() -> LegacyJdbcQuery.openReportConnection(anyLong())).thenReturn(mock(java.sql.Connection.class));
            fill.when(() -> JasperFillManager.fillReport(any(JasperReport.class), any(), any(java.sql.Connection.class)))
                    .thenReturn(new JasperPrint());

            List<Integer> doctors = List.of(7);
            assertThatThrownBy(() -> labels.labels(doctors))
                    .isInstanceOf(ReferralLabelPdfService.UnknownDoctorException.class);
        }
    }

    @Test
    void shouldCloseConnectionBeforePdfExportAndBoundQueryTimeout_whenRenderingLabel() throws Exception {
        String timeoutKey = net.sf.jasperreports.engine.query.JRJdbcQueryExecuterFactory.PROPERTY_JDBC_QUERY_TIMEOUT;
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

            byte[] first = labels.label(template, 1);
            assertThat(first).isNotEmpty();
            verify(template).setProperty(timeoutKey, "30");

            byte[] second = labels.label(template, 2);
            assertThat(second).isNotEmpty();
            verify(template).setProperty(timeoutKey, "30");
        }
    }

    @Test
    void shouldLogInToTheDatabaseOnce_forAWholeBatch() throws Exception {
        byte[] made;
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

            made = labels.labels(List.of(1, 2, 3));

            fill.verify(() -> JasperFillManager.fillReport(any(JasperReport.class), any(), any(java.sql.Connection.class)), times(3));
            assertThat(source.logins()).isEqualTo(1);
            assertThat(source.getReportMetrics().active()).isZero();
        }
        try (PdfReader reader = new PdfReader(made)) {
            assertThat(reader.getNumberOfPages()).isEqualTo(3);
        }
    }
}
