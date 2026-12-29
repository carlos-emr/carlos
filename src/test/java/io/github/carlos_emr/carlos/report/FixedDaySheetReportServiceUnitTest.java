/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.report;

import io.github.carlos_emr.carlos.commn.dao.FixedJasperReportDao;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.springframework.mock.web.MockHttpServletResponse;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@Tag("unit")
@ResourceLock(org.junit.jupiter.api.parallel.Resources.SYSTEM_PROPERTIES)
class FixedDaySheetReportServiceUnitTest {
    @TempDir Path directory;

    @Test
    void shouldReturnNoContent_forAnEmptyFixedDaySheet() throws Exception {
        String previous = System.getProperty("user.home");
        try {
            System.setProperty("user.home", directory.toString());
            var reports = mock(FixedJasperReportDao.class);
            when(reports.daySheet(java.time.LocalDate.parse("2025-01-01"))).thenReturn(java.util.List.of());
            var response = new MockHttpServletResponse();
            new FixedDaySheetReportService(reports).writePdf(response, "2025-01-01", FixedDaySheetReportService.Style.LAB);
            assertThat(response.getStatus()).isEqualTo(204);
            assertThat(response.getContentType()).isNull();
            assertThat(response.getContentAsByteArray()).isEmpty();
        } finally { System.setProperty("user.home", previous); }
    }

    @Test
    void shouldPropagateDatabaseFailure_beforeSettingSuccessHeaders() {
        String previous = System.getProperty("user.home");
        try {
            System.setProperty("user.home", directory.toString());
            var reports = mock(FixedJasperReportDao.class);
            when(reports.daySheet(any())).thenThrow(new IllegalStateException("synthetic query failure"));
            var response = new MockHttpServletResponse();
            var service = new FixedDaySheetReportService(reports);
            assertThatThrownBy(() -> service.writePdf(response, "2025-01-01", FixedDaySheetReportService.Style.LAB))
                    .isInstanceOf(IllegalStateException.class);
            assertThat(response.getContentType()).isNull();
            assertThat(response.getContentAsByteArray()).isEmpty();
        } finally { System.setProperty("user.home", previous); }
    }
    @Test
    void shouldPreserveCustomSqlAndCloseItsConnection_withoutCallingTheClinicalDao() throws Exception {
        String previous = System.getProperty("user.home");
        var connection = java.sql.DriverManager.getConnection("jdbc:h2:mem:jasper5692_override");
        try (var jdbc = org.mockito.Mockito.mockStatic(io.github.carlos_emr.carlos.db.LegacyJdbcQuery.class)) {
            System.setProperty("user.home", directory.toString());
            java.nio.file.Files.writeString(directory.resolve("Addresslabel.xml"), """
                <jasperReport name="override" pageWidth="300" pageHeight="200" columnWidth="260"
                    leftMargin="20" rightMargin="20" topMargin="20" bottomMargin="20">
                    <query language="sql"><![CDATA[select 'Override5692' as custom_name]]></query>
                    <field name="custom_name" class="java.lang.String"/>
                    <detail><band height="20"><element kind="textField" x="0" y="0" width="200" height="20">
                        <expression><![CDATA[$F{custom_name}]]></expression>
                    </element></band></detail>
                </jasperReport>
                """);
            jdbc.when(() -> io.github.carlos_emr.carlos.db.LegacyJdbcQuery.openReportConnection(org.mockito.ArgumentMatchers.anyLong())).thenReturn(connection);
            var reports = mock(FixedJasperReportDao.class);
            var response = new MockHttpServletResponse();
            new FixedDaySheetReportService(reports).writePdf(response, null, FixedDaySheetReportService.Style.LAB);
            assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store, no-cache, must-revalidate");
            assertThat(response.getHeader("Pragma")).isEqualTo("no-cache");
            assertThat(connection.isClosed()).isTrue();
            verifyNoInteractions(reports);
            try (var pdf = org.apache.pdfbox.Loader.loadPDF(response.getContentAsByteArray())) {
                assertThat(new org.apache.pdfbox.text.PDFTextStripper().getText(pdf)).contains("Override5692");
            }
        } finally {
            connection.close();
            System.setProperty("user.home", previous);
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.NullAndEmptySource
    @org.junit.jupiter.params.provider.ValueSource(strings = {"2025-02-31", "2025-3-1", "garbage"})
    void shouldRejectMalformedBundledDates_beforeQuerying(String date) {
        String previous = System.getProperty("user.home");
        try {
            System.setProperty("user.home", directory.toString());
            var reports = mock(FixedJasperReportDao.class);
            var response = new MockHttpServletResponse();
            assertThatThrownBy(() -> new FixedDaySheetReportService(reports).writePdf(response, date, FixedDaySheetReportService.Style.LAB))
                    .isInstanceOf(FixedDaySheetReportService.InvalidDateException.class);
            verifyNoInteractions(reports);
            assertThat(response.getContentAsByteArray()).isEmpty();
            assertThat(response.getContentType()).isNull();
        } finally { System.setProperty("user.home", previous); }
    }

    @Test
    void shouldRejectANonFileOverride_withoutFallingBackToBundledData() throws Exception {
        String previous = System.getProperty("user.home");
        try {
            System.setProperty("user.home", directory.toString());
            java.nio.file.Files.createDirectory(directory.resolve("Addresslabel.xml"));
            var reports = mock(FixedJasperReportDao.class);
            var response = new MockHttpServletResponse();
            assertThatThrownBy(() -> new FixedDaySheetReportService(reports).writePdf(response, "2025-01-01", FixedDaySheetReportService.Style.LAB))
                    .isInstanceOf(SecurityException.class);
            verifyNoInteractions(reports);
            assertThat(response.getContentAsByteArray()).isEmpty();
            assertThat(response.getContentType()).isNull();
        } finally { System.setProperty("user.home", previous); }
    }

    @Test
    void shouldPreserveExplicitQueryTimeout_whenFillingConfiguredTemplate() throws Exception {
        String timeoutKey = net.sf.jasperreports.engine.query.JRJdbcQueryExecuterFactory.PROPERTY_JDBC_QUERY_TIMEOUT;
        var report = mock(net.sf.jasperreports.engine.JasperReport.class);
        when(report.getProperty(timeoutKey)).thenReturn("45");
        var connection = mock(java.sql.Connection.class);
        var expected = new net.sf.jasperreports.engine.JasperPrint();
        try (var jdbc = org.mockito.Mockito.mockStatic(io.github.carlos_emr.carlos.db.LegacyJdbcQuery.class);
             var fill = org.mockito.Mockito.mockStatic(net.sf.jasperreports.engine.JasperFillManager.class)) {
            jdbc.when(() -> io.github.carlos_emr.carlos.db.LegacyJdbcQuery.openReportConnection(org.mockito.ArgumentMatchers.anyLong())).thenReturn(connection);
            fill.when(() -> net.sf.jasperreports.engine.JasperFillManager.fillReport(
                    org.mockito.ArgumentMatchers.eq(report),
                    org.mockito.ArgumentMatchers.anyMap(),
                    org.mockito.ArgumentMatchers.eq(connection)))
                    .thenReturn(expected);
            assertThat(ConfiguredJasperTemplateRenderer.fill(report, java.util.Map.of())).isSameAs(expected);
            verify(report, never()).setProperty(eq(timeoutKey), anyString());
            verify(connection).close();
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({",60", "5,5"})
    void shouldInheritReportTimeout_whenSubdatasetHasNoOverride(String configuredTimeout, int expectedTimeout)
            throws Exception {
        String jrxml = """
                <jasperReport name="daySheetTimeoutTest" pageWidth="300" pageHeight="75" columnWidth="300" leftMargin="0" rightMargin="0" topMargin="0" bottomMargin="0">
                  <dataset name="Inherited">
                    <query><![CDATA[SELECT 'inherited' AS LABEL]]></query>
                    <field name="LABEL" class="java.lang.String"/>
                  </dataset>
                  <dataset name="Overridden">
                    <property name="net.sf.jasperreports.jdbc.query.timeout" value="3"/>
                    <query><![CDATA[SELECT 'overridden' AS LABEL]]></query>
                    <field name="LABEL" class="java.lang.String"/>
                  </dataset>
                  <query><![CDATA[SELECT 'ok' AS LABEL]]></query>
                  <field name="LABEL" class="java.lang.String"/>
                  <title height="20"><element kind="textField" x="0" y="0" width="280" height="20"><expression>$F{LABEL}</expression></element></title>
                  <detail><band height="40">
                    <element kind="component" x="0" y="0" width="280" height="20">
                      <component kind="list">
                        <datasetRun subDataset="Inherited"><connectionExpression>$P{REPORT_CONNECTION}</connectionExpression></datasetRun>
                        <contents height="20"><element kind="textField" x="0" y="0" width="280" height="20"><expression>$F{LABEL}</expression></element></contents>
                      </component>
                    </element>
                    <element kind="component" x="0" y="20" width="280" height="20">
                      <component kind="list">
                        <datasetRun subDataset="Overridden"><connectionExpression>$P{REPORT_CONNECTION}</connectionExpression></datasetRun>
                        <contents height="20"><element kind="textField" x="0" y="0" width="280" height="20"><expression>$F{LABEL}</expression></element></contents>
                      </component>
                    </element>
                  </band></detail>
                </jasperReport>
                """;
        var compiled = net.sf.jasperreports.engine.JasperCompileManager.compileReport(
                new java.io.ByteArrayInputStream(jrxml.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        if (configuredTimeout != null) {
            compiled.setProperty(net.sf.jasperreports.engine.query.JRJdbcQueryExecuterFactory.PROPERTY_JDBC_QUERY_TIMEOUT,
                    configuredTimeout);
        }
        java.sql.Connection raw = java.sql.DriverManager.getConnection("jdbc:h2:mem:configuredTemplateTimeout");
        var recordedTimeouts = new java.util.ArrayList<Integer>();
        java.sql.Connection spyConn = (java.sql.Connection) java.lang.reflect.Proxy.newProxyInstance(
                java.sql.Connection.class.getClassLoader(),
                new Class<?>[] {java.sql.Connection.class},
                (proxy, method, args) -> {
                    Object res = method.invoke(raw, args);
                    if (res instanceof java.sql.PreparedStatement ps) {
                        return java.lang.reflect.Proxy.newProxyInstance(
                                java.sql.PreparedStatement.class.getClassLoader(),
                                new Class<?>[] {java.sql.PreparedStatement.class},
                                (p, m, a) -> {
                                    if ("setQueryTimeout".equals(m.getName()) && a != null && a.length == 1) {
                                        recordedTimeouts.add((Integer) a[0]);
                                    }
                                    return m.invoke(ps, a);
                                });
                    }
                    return res;
                });
        try (var jdbc = org.mockito.Mockito.mockStatic(io.github.carlos_emr.carlos.db.LegacyJdbcQuery.class)) {
            jdbc.when(() -> io.github.carlos_emr.carlos.db.LegacyJdbcQuery.openReportConnection(org.mockito.ArgumentMatchers.anyLong())).thenReturn(spyConn);
            var print = ConfiguredJasperTemplateRenderer.fill(compiled, java.util.Map.of());
            assertThat(print.getPages()).isNotEmpty();
        }
        assertThat(recordedTimeouts).containsExactlyInAnyOrder(expectedTimeout, expectedTimeout, 3);
        assertThat(raw.isClosed()).isTrue();
    }

    @Test
    void shouldFinishATemplateWithSeveralQueries_whenTogetherTheyOutlastTheLimitOfOne() throws Exception {
        // A clinic's own day sheet can run a query for each patient. The limit in the template is for one
        // query, so four queries of 0.4 seconds must all finish under a limit of one second.
        String jrxml = """
                <jasperReport name="severalQueries" pageWidth="300" pageHeight="200" columnWidth="300" leftMargin="0" rightMargin="0" topMargin="0" bottomMargin="0">
                  <property name="net.sf.jasperreports.jdbc.query.timeout" value="1"/>
                  <dataset name="Patient">
                    <query><![CDATA[SELECT 'checked' AS LABEL, WAIT_MS(400) AS WAITED]]></query>
                    <field name="LABEL" class="java.lang.String"/>
                  </dataset>
                  <query><![CDATA[SELECT X AS PATIENT FROM SYSTEM_RANGE(1, 4)]]></query>
                  <field name="PATIENT" class="java.lang.Long"/>
                  <detail><band height="20">
                    <element kind="component" x="0" y="0" width="280" height="20">
                      <component kind="list">
                        <datasetRun subDataset="Patient"><connectionExpression>$P{REPORT_CONNECTION}</connectionExpression></datasetRun>
                        <contents height="20"><element kind="textField" x="0" y="0" width="280" height="20"><expression>$F{LABEL}</expression></element></contents>
                      </component>
                    </element>
                  </band></detail>
                </jasperReport>
                """;
        var compiled = net.sf.jasperreports.engine.JasperCompileManager.compileReport(
                new java.io.ByteArrayInputStream(jrxml.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        var connection = java.sql.DriverManager.getConnection("jdbc:h2:mem:severalQueries");
        try (var statement = connection.createStatement()) {
            statement.execute("CREATE ALIAS WAIT_MS FOR 'java.lang.Thread.sleep(long)'");
        }
        try (var jdbc = org.mockito.Mockito.mockStatic(io.github.carlos_emr.carlos.db.LegacyJdbcQuery.class)) {
            jdbc.when(() -> io.github.carlos_emr.carlos.db.LegacyJdbcQuery.openReportConnection(org.mockito.ArgumentMatchers.anyLong()))
                    .thenReturn(connection);
            var print = ConfiguredJasperTemplateRenderer.fill(compiled, java.util.Map.of());
            var pdf = net.sf.jasperreports.engine.JasperExportManager.exportReportToPdf(print);
            try (var document = org.apache.pdfbox.Loader.loadPDF(pdf)) {
                assertThat(new org.apache.pdfbox.text.PDFTextStripper().getText(document).split("checked", -1)).hasSize(5);
            }
        }
        assertThat(connection.isClosed()).isTrue();
    }
}
