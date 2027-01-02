/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.report.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.sql.Date;
import java.util.List;
import java.util.Properties;
import java.util.function.Consumer;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.appointment.dto.PatientAppointmentExportRow;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.OscarLog;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.data.DemographicSets;
import io.github.carlos_emr.carlos.report.data.ObecData;
import io.github.carlos_emr.carlos.report.data.PatientListByAppt;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.web.ProviderServiceReportUIBean;

/**
 * Unit tests enforcing explicit upper bounds across reporting endpoints:
 * {@link RptCreateDemographicSet2Action} size cap, {@link ProviderServiceReportUIBean} month span,
 * {@link Obec2Action} {@code numDays} cap and {@link ObecData} {@link StringBuilder} output,
 * and {@link PatientListByAppt} date-span and spool row/byte caps (source #6660, consolidated in #6882).
 *
 * @since 2026-12-06
 */
@Tag("unit")
@Tag("report")
@Tag("security")
@DisplayName("Reporting resource and pagination bounds (#6660)")
class ReportResourceBoundsUnitTest extends CarlosUnitTestBase {

    private MockedStatic<ServletActionContext> servletContextMock;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private SecurityInfoManager securityInfoManager;
    private LoggedInInfo loggedInInfo;

    @BeforeEach
    void setUp() {
        securityInfoManager = createAndRegisterMock(SecurityInfoManager.class);
        request = new MockHttpServletRequest("POST", "/report/CreateDemographicSet");
        response = new MockHttpServletResponse();
        loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), loggedInInfo);

        servletContextMock = mockStatic(ServletActionContext.class);
        servletContextMock.when(ServletActionContext::getRequest).thenReturn(request);
        servletContextMock.when(ServletActionContext::getResponse).thenReturn(response);
    }

    @AfterEach
    void tearDown() {
        if (servletContextMock != null) {
            servletContextMock.close();
        }
    }

    @Test
    @DisplayName("RptCreateDemographicSet2Action rejects GET with 405 and missing write right")
    void shouldEnforcePostAndWritePrivilege_inRptCreateDemographicSet2Action() throws Exception {
        request.setMethod("GET");
        assertThat(new RptCreateDemographicSet2Action().execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");

        request.setMethod("POST");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_report", "w", null)).thenReturn(false);
        assertThatThrownBy(() -> new RptCreateDemographicSet2Action().execute())
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_report)");
    }

    @ParameterizedTest
    @ValueSource(strings = {"-1", "10001", "2147483647", "abc", ""})
    @DisplayName("RptCreateDemographicSet2Action rejects invalid or oversized size parameter with HTTP 400")
    void shouldRejectInvalidDemographicSetSize_withBadRequest(String sizeParam) throws Exception {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_report", "w", null)).thenReturn(true);
        request.setParameter("setName", "MySet");
        request.setParameter("size", sizeParam);

        try (MockedConstruction<DemographicSets> sets = mockConstruction(DemographicSets.class)) {
            assertThat(new RptCreateDemographicSet2Action().execute()).isEqualTo(ActionSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(sets.constructed()).isEmpty();
        }
    }

    @Test
    @DisplayName("RptCreateDemographicSet2Action persists bounded demographic set on valid POST")
    void shouldPersistBoundedDemographicSet_whenValidPost() throws Exception {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_report", "w", null)).thenReturn(true);
        request.setParameter("setName", "MySet");
        request.setParameter("size", "2");
        request.setParameter("demoNo0", "101");
        request.setParameter("demoNo1", "102");

        try (MockedConstruction<DemographicSets> sets = mockConstruction(DemographicSets.class)) {
            assertThat(new RptCreateDemographicSet2Action().execute()).isEqualTo(ActionSupport.SUCCESS);
            verify(sets.constructed().getFirst()).addDemographicSet(eq("MySet"), eq(List.of("101", "102")));
        }
    }

    @Test
    @DisplayName("ProviderServiceReportUIBean enforces MAX_MONTH_SPAN and rejects null or reversed dates")
    void shouldEnforceMonthSpanCap_inProviderServiceReportUIBean() {
        ProviderServiceReportUIBean.validateDateRange(Date.valueOf("2021-01-01"), Date.valueOf("2025-12-01"));

        assertThatThrownBy(() -> ProviderServiceReportUIBean.validateDateRange(
                Date.valueOf("2021-01-01"), Date.valueOf("2026-01-01")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("60 months");
        assertThatThrownBy(() -> ProviderServiceReportUIBean.validateDateRange(
                Date.valueOf("2026-02-01"), Date.valueOf("2026-01-01")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ProviderServiceReportUIBean.validateDateRange(null, Date.valueOf("2026-01-01")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @ValueSource(ints = {-5, 0, 91, 3650})
    @DisplayName("Obec2Action rejects numDays outside [1, MAX_NUM_DAYS] with HTTP 400")
    void shouldRejectOutOfRangeNumDays_inObec2Action(int days) throws Exception {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_report", "r", null)).thenReturn(true);
        Obec2Action action = new Obec2Action();
        action.setXml_vdate("2026-08-01");
        action.setNumDays(days);

        assertThat(action.execute()).isEqualTo(ActionSupport.INPUT);
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(action.getActionErrors()).isNotEmpty();
    }

    @Test
    @DisplayName("ObecData.generateOBEC builds exact OBEC01 fixed-width records via StringBuilder")
    void shouldBuildFixedWidthObecRecords_withStringBuilder() {
        OscarAppointmentDao apptDao = createAndRegisterMock(OscarAppointmentDao.class);
        Demographic d1 = new Demographic();
        d1.setHin("1234567890");
        d1.setVer("AB");
        Demographic d2 = new Demographic();
        d2.setHin("987654");
        d2.setVer(null);
        when(apptDao.findAppointments(any(), any()))
                .thenReturn(List.of(new Object[]{null, d1}, new Object[]{null, d2}));

        String[] capturedContent = new String[1];
        ObecData obecData = new ObecData() {
            @Override
            public String writeFile(String value1, Properties pp) {
                capturedContent[0] = value1;
                return "OBEC_TEST.TXT";
            }
        };

        String filename = obecData.generateOBEC("2026-08-01", "2026-08-08", new Properties());
        assertThat(filename).isEqualTo("OBEC_TEST.TXT");
        assertThat(capturedContent[0]).isEqualTo("OBEC011234567890AB\r\nOBEC01987654      \r");
    }

    @ParameterizedTest
    @ValueSource(strings = {"2025-01-01", "2026-01-01"})
    @DisplayName("PatientListByAppt rejects date range exceeding MAX_DATE_RANGE_DAYS with HTTP 400")
    void shouldRejectOversizedDateRange_inPatientListByAppt(String dateTo) throws Exception {
        OscarAppointmentDao apptDao = createAndRegisterMock(OscarAppointmentDao.class);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_report,_admin.reporting", "r", null)).thenReturn(true);

        PatientListByAppt servlet = new PatientListByAppt() {
            @Override protected SecurityInfoManager getSecurityInfoManager() { return securityInfoManager; }
            @Override protected OscarAppointmentDao getAppointmentDao() { return apptDao; }
            @Override protected void persistExportAudit(OscarLog auditLog) {}
        };

        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/patientlistbyappt");
        LoggedInInfo.setLoggedInInfoIntoSession(req.getSession(), loggedInInfo);
        req.setParameter("provider_no", "999998");
        req.setParameter("date_from", "2024-01-01");
        req.setParameter("date_to", dateTo);
        MockHttpServletResponse resp = new MockHttpServletResponse();

        servlet.service(req, resp);

        assertThat(resp.getStatus()).isEqualTo(400);
        verifyNoInteractions(apptDao);
    }

    @Test
    @DisplayName("PatientListByAppt aborts export with HTTP 413 when row count exceeds MAX_EXPORT_ROWS")
    void shouldAbortExportWithPayloadTooLarge_whenRowLimitExceeded() throws Exception {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "r", null)).thenReturn(true);
        OscarAppointmentDao apptDao = createAndRegisterMock(OscarAppointmentDao.class);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_report,_admin.reporting", "r", null)).thenReturn(true);
        doAnswer(invocation -> {
            @SuppressWarnings("unchecked")
            Consumer<PatientAppointmentExportRow> consumer = invocation.getArgument(3);
            PatientAppointmentExportRow row = new PatientAppointmentExportRow(
                    "Smith", "Alice", "555-0100", "", java.sql.Time.valueOf("09:00:00"),
                    Date.valueOf("2026-08-01"), "Checkup", "Provider", "One", "Main Clinic");
            for (int i = 0; i <= PatientListByAppt.MAX_EXPORT_ROWS; i++) {
                consumer.accept(row);
            }
            return null;
        }).when(apptDao).streamPatientAppointments(any(), any(), any(), any());

        PatientListByAppt servlet = new PatientListByAppt() {
            @Override protected SecurityInfoManager getSecurityInfoManager() { return securityInfoManager; }
            @Override protected OscarAppointmentDao getAppointmentDao() { return apptDao; }
            @Override protected void persistExportAudit(OscarLog auditLog) {}
        };

        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/patientlistbyappt");
        LoggedInInfo.setLoggedInInfoIntoSession(req.getSession(), loggedInInfo);
        req.setParameter("provider_no", "999998");
        req.setParameter("date_from", "2026-08-01");
        req.setParameter("date_to", "2026-08-02");
        MockHttpServletResponse resp = new MockHttpServletResponse();

        servlet.service(req, resp);

        assertThat(resp.getStatus()).isEqualTo(413);
    }

    @Test
    @DisplayName("ProviderServiceReportUIBean rejects cross-era extreme date spans without 32-bit int overflow")
    void shouldRejectExtremeDateRangeWithoutIntOverflow_inProviderServiceReportUIBean() {
        java.util.GregorianCalendar bc = new java.util.GregorianCalendar();
        bc.set(java.util.Calendar.ERA, java.util.GregorianCalendar.BC);
        bc.set(2000, java.util.Calendar.JANUARY, 1);
        java.util.Date end = Date.valueOf("2026-08-01");

        assertThatThrownBy(() -> ProviderServiceReportUIBean.validateDateRange(bc.getTime(), end))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("60 months");
    }

    @Test
    @DisplayName("PatientListByAppt aborts with HTTP 413 when MAX_SPOOL_BYTES (10 MiB) exceeded and deletes temp spool file")
    void shouldAbortWithPayloadTooLargeAndDeleteSpool_whenMaxSpoolBytesExceeded() throws Exception {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "r", null)).thenReturn(true);
        assertThat(PatientListByAppt.MAX_SPOOL_BYTES).isEqualTo(10L * 1024 * 1024);
        OscarAppointmentDao apptDao = createAndRegisterMock(OscarAppointmentDao.class);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_report,_admin.reporting", "r", null)).thenReturn(true);
        String wideText = "X".repeat(2048);
        doAnswer(invocation -> {
            @SuppressWarnings("unchecked")
            Consumer<PatientAppointmentExportRow> consumer = invocation.getArgument(3);
            PatientAppointmentExportRow row = new PatientAppointmentExportRow(
                    wideText, wideText, "555-0100", "", java.sql.Time.valueOf("09:00:00"),
                    Date.valueOf("2026-08-01"), wideText, "Provider", "One", "Main Clinic");
            for (int i = 0; i < 3000; i++) {
                consumer.accept(row);
            }
            return null;
        }).when(apptDao).streamPatientAppointments(any(), any(), any(), any());

        PatientListByAppt servlet = new PatientListByAppt() {
            @Override protected SecurityInfoManager getSecurityInfoManager() { return securityInfoManager; }
            @Override protected OscarAppointmentDao getAppointmentDao() { return apptDao; }
            @Override protected void persistExportAudit(OscarLog auditLog) {}
        };

        java.nio.file.Path tmpDir = java.nio.file.Path.of(System.getProperty("java.io.tmpdir"));
        long beforeCount;
        try (var stream = java.nio.file.Files.list(tmpDir)) {
            beforeCount = stream.filter(p -> p.getFileName().toString().startsWith("carlos-patient-export-")).count();
        }

        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/patientlistbyappt");
        LoggedInInfo.setLoggedInInfoIntoSession(req.getSession(), loggedInInfo);
        req.setParameter("provider_no", "999998");
        req.setParameter("date_from", "2026-08-01");
        req.setParameter("date_to", "2026-08-02");
        MockHttpServletResponse resp = new MockHttpServletResponse();

        servlet.service(req, resp);

        assertThat(resp.getStatus()).isEqualTo(413);
        long afterCount;
        try (var stream = java.nio.file.Files.list(tmpDir)) {
            afterCount = stream.filter(p -> p.getFileName().toString().startsWith("carlos-patient-export-")).count();
        }
        assertThat(afterCount).isEqualTo(beforeCount);
    }
}
