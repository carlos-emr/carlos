/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.lab.service;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingFavoritesDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@DisplayName("Who may forward a report, and to whom")
class ReportForwardingServiceUnitTest extends CarlosUnitTestBase {

    private static final int PATIENT = 4410;

    private final HRMDocumentToDemographicDao hospitalReportPatients = mock(HRMDocumentToDemographicDao.class);
    private final ProviderDao providers = mock(ProviderDao.class);
    private final LoggedInInfo user = mock(LoggedInInfo.class);
    private final CommonLabResultWriteService routing = mock(CommonLabResultWriteService.class);
    private SecurityInfoManager rights;
    private ReportForwardingService forwarding;

    @BeforeEach
    void open() {
        rights = createAndRegisterMock(SecurityInfoManager.class);
        when(routed(routing)).thenReturn(true);
        when(providers.providerExists("101")).thenReturn(true);
        forwarding = new ReportForwardingService(rights, hospitalReportPatients, providers,
                mock(ProviderLabRoutingFavoritesDao.class), routing);
    }

    private boolean routed(CommonLabResultWriteService target) {
        return target.updateLabRouting(any(), any(String[].class), eq(user));
    }

    private void forwardLaboratoryAndHospitalReport() {
        forwarding.forward(List.of(new String[]{"12", "HL7"}, new String[]{"77", "HRM"}), List.of("101"), user);
    }

    private void fileHospitalReport(boolean patientReadable) {
        HRMDocumentToDemographic link = new HRMDocumentToDemographic();
        link.setHrmDocumentId(77);
        link.setDemographicNo(PATIENT);
        when(hospitalReportPatients.findByHrmDocumentId(77)).thenReturn(List.of(link));
        when(rights.isAllowedAccessToPatientRecord(user, PATIENT)).thenReturn(patientReadable);
        when(rights.hasPrivilege(user, "_demographic", "r", String.valueOf(PATIENT))).thenReturn(true);
        when(rights.hasPrivilege(user, "_hrm", "r", String.valueOf(PATIENT))).thenReturn(true);
    }

    @Test
    void shouldRouteTheWholeSelection_whenTheUserMayChangeTheHospitalReport() {
        when(rights.hasPrivilege(user, "_hrm", "w", null)).thenReturn(true);
        fileHospitalReport(true);

        forwardLaboratoryAndHospitalReport();

        verify(routing).updateLabRouting(argThat(reports -> reports.size() == 2),
                eq(new String[]{"101"}), eq(user));
    }

    @Test
    void shouldRouteAHospitalReport_ofNoPatient() {
        when(rights.hasPrivilege(user, "_hrm", "w", null)).thenReturn(true);

        forwardLaboratoryAndHospitalReport();

        routed(verify(routing));
    }

    @Test
    void shouldRouteNothing_withoutTheRightForHospitalReports() {
        assertThatThrownBy(this::forwardLaboratoryAndHospitalReport).isInstanceOf(SecurityException.class);

        verifyNoInteractions(routing);
    }

    @Test
    void shouldRouteNothing_whenThePatientOfTheHospitalReportIsLocked() {
        when(rights.hasPrivilege(user, "_hrm", "w", null)).thenReturn(true);
        fileHospitalReport(false);

        assertThatThrownBy(this::forwardLaboratoryAndHospitalReport).isInstanceOf(SecurityException.class);

        verifyNoInteractions(routing);
    }

    @Test
    void shouldRouteALaboratoryReport_withoutTheRightForHospitalReports() {
        forwarding.forward(List.of(new String[]{"12", "HL7"}, new String[]{"13", "DOC"}), List.of("101"), user);

        routed(verify(routing));
    }

    @Test
    void shouldRouteNothing_whenOneRecipientIsNotAProvider() {
        assertThatIllegalArgumentException().isThrownBy(() ->
                forwarding.forward(List.<String[]>of(new String[]{"12", "HL7"}), List.of("101", "102"), user));

        verifyNoInteractions(routing);
    }

    @Test
    void shouldFail_whenTheRoutingWasUndone() {
        when(routed(routing)).thenReturn(false);

        assertThatIllegalStateException().isThrownBy(() ->
                forwarding.forward(List.<String[]>of(new String[]{"12", "HL7"}), List.of("101"), user));
    }
}
