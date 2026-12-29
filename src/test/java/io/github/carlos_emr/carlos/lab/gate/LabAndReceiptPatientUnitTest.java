/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.lab.gate;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7LinkDao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.Hl7Link;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.pageUtil.PrintAppointmentReceiptController;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

@Tag("unit")
class LabAndReceiptPatientUnitTest extends CarlosUnitTestBase {
    @ParameterizedTest
    @ValueSource(strings = {"demographic_no", "demographicNo", "pid"})
    void shouldRespectPatientAccess_whenViewingOrUpdatingResults(String parameter) throws Exception {
        var actor = mock(LoggedInInfo.class);
        var request = new MockHttpServletRequest();
        request.setMethod("POST");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), actor);
        request.setParameter("demographic_no", "42");
        request.setParameter("demographicNo", "42");
        request.setParameter("pid", "16");
        var security = createAndRegisterMock(SecurityInfoManager.class);
        String operation = "pid".equals(parameter) ? "w" : "r";
        when(security.hasPrivilege(actor, "_lab", operation, null)).thenReturn(true);
        when(security.hasPrivilege(actor, "_lab", operation, "42")).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(actor, 42)).thenReturn(true, false);
        var link = new Hl7Link();
        link.setDemographicNo(42);
        when(createAndRegisterMock(Hl7LinkDao.class).find(16)).thenReturn(link);
        try (var servlet = mockStatic(CurrentRequest.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            servlet.when(CurrentRequest::getResponse).thenReturn(new MockHttpServletResponse());
            PageSupport action = switch (parameter) {
                case "demographic_no" -> newController(ViewCumulativeLabValuesController.class);
                case "demographicNo" -> newController(ViewDisplayLabValueController.class);
                default -> newController(ViewLabBcReportController.class);
            };
            assertThat(PageRequests.call(action, "execute")).isEqualTo(PageSupport.SUCCESS);
            assertThatThrownBy(() -> PageRequests.call(action, "execute")).isInstanceOf(SecurityException.class);
            if ("pid".equals(parameter)) {
                link.setDemographicNo(0);
                assertThat(PageRequests.call(action, "execute")).isEqualTo(PageSupport.SUCCESS);
            }
            link.setDemographicNo(43);
            if (!"pid".equals(parameter)) request.setParameter(parameter, "43");
            assertThatThrownBy(() -> PageRequests.call(action, "execute")).isInstanceOf(SecurityException.class);
        }
    }

    @Test
    void shouldAuthorizeStoredAppointmentPatient_beforeLoadingReceiptDetails() throws Exception {
        var actor = mock(LoggedInInfo.class);
        var request = new MockHttpServletRequest();
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), actor);
        var response = new MockHttpServletResponse();
        var security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(actor, "_report", "r", null)).thenReturn(true);
        var appointments = createAndRegisterMock(OscarAppointmentDao.class);
        var patients = createAndRegisterMock(DemographicDao.class);
        var appointment = new Appointment();
        appointment.setDemographicNo(42);
        when(appointments.find(16)).thenReturn(appointment);
        try (var servlet = mockStatic(CurrentRequest.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            servlet.when(CurrentRequest::getResponse).thenReturn(response);
            var action = newController(PrintAppointmentReceiptController.class);
            action.execute();
            assertThat(response.getStatus()).isEqualTo(400);
            response.setCommitted(false);
            response.reset();
            request.setParameter("appointment_no", "17");
            action.execute();
            assertThat(response.getStatus()).isEqualTo(404);
            response.setCommitted(false);
            response.reset();
            request.setParameter("appointment_no", "16");
            request.setParameter("demographic_no", "33");
            assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class);
            when(security.hasPrivilege(actor, "_appointment", "r", "42")).thenReturn(true);
            assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class);
            verifyNoInteractions(patients);
            assertThat(response.getContentAsByteArray()).isEmpty();
        }
    }

    @Test
    void shouldCompileBundledReceiptWithoutSettingGlobalJasperClasspath() throws Exception {
        String before = System.getProperty("jasper.reports.compile.class.path");
        try (var template = getClass().getResourceAsStream("/oscar/oscarDemographic/AppointmentReceipt.xml")) {
            assertThat(template).isNotNull();
            assertThat(new io.github.carlos_emr.OscarDocumentCreator().getJasperReport(template)).isNotNull();
        }
        assertThat(System.getProperty("jasper.reports.compile.class.path")).isEqualTo(before);
    }

    @Test
    void shouldEncodePrinterName_whenGeneratingAnAuthorizedReceipt() throws Exception {
        var actor = mock(LoggedInInfo.class);
        when(actor.getLoggedInProviderNo()).thenReturn("41");
        var request = new MockHttpServletRequest();
        request.setParameter("appointment_no", "16");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), actor);
        var security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(actor, "_report", "r", null)).thenReturn(true);
        when(security.hasPrivilege(actor, "_appointment", "r", "42")).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(actor, 42)).thenReturn(true);
        var appointment = new Appointment();
        appointment.setId(16);
        appointment.setProviderNo("41");
        appointment.setDemographicNo(42);
        appointment.setAppointmentDate(new java.util.Date());
        appointment.setStartTime(new java.util.Date());
        when(createAndRegisterMock(OscarAppointmentDao.class).find(16)).thenReturn(appointment);
        createAndRegisterMock(DemographicDao.class);
        when(createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.ProviderDataDao.class)
                .findByProviderNo("41")).thenReturn(mock(io.github.carlos_emr.carlos.commn.model.ProviderData.class));
        when(createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.ClinicDAO.class)
                .getClinic()).thenReturn(mock(io.github.carlos_emr.carlos.commn.model.Clinic.class));
        var printer = mock(io.github.carlos_emr.carlos.commn.model.UserProperty.class);
        when(printer.getValue()).thenReturn("Doctor's printer");
        when(createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO.class)
                .getProp("41", io.github.carlos_emr.carlos.commn.model.UserProperty.DEFAULT_PRINTER_APPOINTMENT_RECEIPT))
                .thenReturn(printer);
        var scripts = new java.util.ArrayList<String>();
        String original = System.getProperty("jasper.reports.compile.class.path");
        try (var servlet = mockStatic(CurrentRequest.class);
             var creators = org.mockito.Mockito.mockConstruction(io.github.carlos_emr.OscarDocumentCreator.class,
                     (creator, context) -> org.mockito.Mockito.doAnswer(call -> {
                         scripts.add(call.getArgument(5));
                         call.<java.io.OutputStream>getArgument(1).write("%PDF-fixture".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
                         return null;
                     }).when(creator).fillDocumentStream(org.mockito.ArgumentMatchers.any(),
                             org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.eq("pdf"),
                             org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.isNull(),
                             org.mockito.ArgumentMatchers.anyString()))) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            servlet.when(CurrentRequest::getResponse).thenReturn(new MockHttpServletResponse());
            assertThat(newController(PrintAppointmentReceiptController.class).execute()).isEqualTo(PageSupport.NONE);
            String encoded = io.github.carlos_emr.carlos.utility.SafeEncode.forJavaScript("Doctor's printer");
            assertThat(scripts).singleElement().asString().contains("params.printerName='" + encoded + "';")
                    .doesNotContain("Doctor's printer");
            assertThat(System.getProperty("jasper.reports.compile.class.path")).isEqualTo(original);
        }
    }
}
