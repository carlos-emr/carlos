/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.lab.gate;

import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.lab.pageUtil.LabValuesController;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.pageUtil.PrintAppointmentReceiptController;
import io.github.carlos_emr.carlos.report.service.AppointmentReceiptLoader;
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
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

@Tag("unit")
class LabAndReceiptPatientUnitTest extends CarlosUnitTestBase {
    @ParameterizedTest
    @ValueSource(strings = {"demographic_no", "demographicNo"})
    void shouldRespectPatientAccess_whenViewingResults(String parameter) throws Exception {
        var actor = mock(LoggedInInfo.class);
        var request = new MockHttpServletRequest();
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), actor);
        request.setParameter("demographic_no", "42");
        request.setParameter("demographicNo", "42");
        var security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(actor, "_lab", "r", null)).thenReturn(true);
        when(security.hasPrivilege(actor, "_lab", "r", "42")).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(actor, 42)).thenReturn(true, false);
        var response = new MockHttpServletResponse();
        Object action = new LabValuesController(security,
                mock(io.github.carlos_emr.carlos.lab.pageUtil.DemographicLabViewModelAssembler.class),
                mock(io.github.carlos_emr.carlos.lab.pageUtil.LabValuesViewModelAssembler.class),
                mock(io.github.carlos_emr.carlos.lab.pageUtil.LabValuesGraphViewModelAssembler.class),
                mock(io.github.carlos_emr.carlos.lab.pageUtil.CumulativeLabValuesViewModelAssembler.class),
                mock(io.github.carlos_emr.carlos.lab.pageUtil.DisplayLabValueViewModelAssembler.class),
                mock(io.github.carlos_emr.carlos.lab.pageUtil.CumulativeLabValuesGridViewModelAssembler.class));
        boolean allValues = "demographic_no".equals(parameter);
        String handler = allValues ? "showCumulative" : "showCumulativeRow";
        assertThat(PageRequests.call(action, handler, request, response))
                .isEqualTo(allValues ? "lab/CumulativeLabValues" : "lab/DisplayLabValue");
        assertThatThrownBy(() -> PageRequests.call(action, handler, request, response)).isInstanceOf(SecurityException.class);
        request.setParameter(parameter, "43");
        assertThatThrownBy(() -> PageRequests.call(action, handler, request, response)).isInstanceOf(SecurityException.class);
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
        var action = newController(PrintAppointmentReceiptController.class,
                new AppointmentReceiptLoader(patients, null, null, null));
        for (String number : java.util.List.of("", "0", "FAKE")) {
            request.setParameter("appointment_no", number);
            assertThatThrownBy(() -> PageRequests.call(action, "print", request, response)).hasMessageStartingWith("400");
        }
        request.setParameter("appointment_no", "17");
        assertThatThrownBy(() -> PageRequests.call(action, "print", request, response)).hasMessageStartingWith("404");
        request.setParameter("appointment_no", "16");
        request.setParameter("demographic_no", "33");
        assertThatThrownBy(() -> PageRequests.call(action, "print", request, response)).isInstanceOf(SecurityException.class);
        when(security.hasPrivilege(actor, "_appointment", "r", "42")).thenReturn(true);
        assertThatThrownBy(() -> PageRequests.call(action, "print", request, response)).isInstanceOf(SecurityException.class);
        verifyNoInteractions(patients);
        assertThat(response.getContentAsByteArray()).isEmpty();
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
        try (var creators = org.mockito.Mockito.mockConstruction(io.github.carlos_emr.OscarDocumentCreator.class,
                     (creator, context) -> org.mockito.Mockito.doAnswer(call -> {
                         scripts.add(call.getArgument(5));
                         call.<java.io.OutputStream>getArgument(1).write("%PDF-fixture".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
                         return null;
                     }).when(creator).fillDocumentStream(org.mockito.ArgumentMatchers.any(),
                             org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.eq("pdf"),
                             org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.isNull(),
                             org.mockito.ArgumentMatchers.anyString()))) {
            PageRequests.call(newController(PrintAppointmentReceiptController.class,
                    newController(AppointmentReceiptLoader.class)), "print", request, new MockHttpServletResponse());
            String encoded = io.github.carlos_emr.carlos.utility.SafeEncode.forJavaScript("Doctor's printer");
            assertThat(scripts).singleElement().asString().contains("params.printerName='" + encoded + "';")
                    .doesNotContain("Doctor's printer");
            assertThat(System.getProperty("jasper.reports.compile.class.path")).isEqualTo(original);
        }
    }
}
