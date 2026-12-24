/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.lab.service;

import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Tag("unit")
class InboxReportAccessServiceUnitTest extends CarlosUnitTestBase {
    @Test
    void shouldCheckAllStoredPatients_evenWhenTheCountHasNoDisplayPatient() {
        var user = mock(LoggedInInfo.class);
        var security = mock(SecurityInfoManager.class);
        var routes = mock(PatientLabRoutingDao.class);
        var access = new InboxReportAccessService(security, routes, mock(HRMDocumentToDemographicDao.class));
        when(routes.findByLabNoAndLabType(17, "HL7")).thenReturn(List.of(
                new PatientLabRouting(17, "HL7", 42), new PatientLabRouting(17, "HL7", 43)));
        when(security.hasPrivilegeReadOnly(user, "_lab", "r", null)).thenReturn(true);
        when(security.hasPrivilegeReadOnly(user, "_lab", "r", "42")).thenReturn(true);
        when(security.hasPrivilegeReadOnly(user, "_lab", "r", "43")).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(user, 42)).thenReturn(true);
        assertThat(access.canRead(user, 17, "HL7", null)).isFalse();
        assertThat(access.canRead(user, 17, "HL7", -1)).isFalse();
        assertThat(access.canRead(user, 18, "HL7", -1)).isTrue();
        assertThat(access.canRead(user, 18, "HL7", null)).isTrue();
        assertThat(access.canRead(user, 18, "HL7", 0)).isTrue();
        assertThat(access.canRead(user, 17, "HL7", 42)).isFalse();
        when(security.isAllowedAccessToPatientRecord(user, 43)).thenReturn(true);
        assertThat(access.canRead(user, 17, "HL7", 42)).isTrue();
        assertThat(access.canRead(user, 17, "HL7", 44)).isFalse();
        assertThat(access.canRead(user, 17, "DOC", 42)).isFalse();
        assertThat(access.canRead(user, 17, "HRM", 42)).isFalse();
        assertThat(access.canRead(user, 0, "HL7", null)).isFalse();
    }

    @Test
    void shouldKeepUnlinkedLabsVisible_whenNoPositiveRouteIsRestricted() {
        var user = mock(LoggedInInfo.class);
        var security = mock(SecurityInfoManager.class);
        var routes = mock(PatientLabRoutingDao.class);
        var access = new InboxReportAccessService(security, routes, mock(HRMDocumentToDemographicDao.class));
        var unmatched = new PatientLabRouting(17, "HL7", PatientLabRoutingDao.UNMATCHED);
        var restricted = new PatientLabRouting(17, "HL7", 42);
        var lab = new io.github.carlos_emr.carlos.commn.model.ProviderLabRoutingModel();
        lab.setLabNo(17);
        lab.setLabType("HL7");
        when(security.hasPrivilegeReadOnly(user, "_lab", "r", null)).thenReturn(true);
        when(routes.findByLabNoAndLabType(17, "HL7")).thenReturn(List.of(unmatched));
        when(routes.findRoutesByLabNos(List.of(17))).thenReturn(List.of(unmatched));
        assertThat(access.canRead(user, 17, "HL7", null)).isTrue();
        assertThat(access.canRead(user, 17, "HL7", 0)).isTrue();
        assertThat(access.countVisible(user, List.of(lab))).isOne();
        when(security.hasPrivilegeReadOnly(user, "_lab", "r", "42")).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(user, 42)).thenReturn(true);
        assertThat(access.canRead(user, 17, "HL7", 42)).isFalse();
        when(security.isAllowedAccessToPatientRecord(user, 42)).thenReturn(false);
        when(routes.findByLabNoAndLabType(17, "HL7")).thenReturn(List.of(unmatched, restricted));
        when(routes.findRoutesByLabNos(List.of(17))).thenReturn(List.of(unmatched, restricted));
        assertThat(access.canRead(user, 17, "HL7", 0)).isFalse();
        assertThat(access.countVisible(user, List.of(lab))).isZero();
    }

    @Test
    void shouldUseOneBatchForLabCounts_whenIdenticalNumbersHaveDifferentTypes() {
        var user = mock(LoggedInInfo.class);
        var security = mock(SecurityInfoManager.class);
        var routes = mock(PatientLabRoutingDao.class);
        var access = new InboxReportAccessService(security, routes, mock(HRMDocumentToDemographicDao.class));
        var lab = new io.github.carlos_emr.carlos.commn.model.ProviderLabRoutingModel();
        lab.setLabNo(17);
        lab.setLabType("HL7");
        var other = new io.github.carlos_emr.carlos.commn.model.ProviderLabRoutingModel();
        other.setLabNo(17);
        other.setLabType("MDS");
        when(routes.findRoutesByLabNos(List.of(17))).thenReturn(List.of(
                new PatientLabRouting(17, "HL7", 42), new PatientLabRouting(17, "MDS", 43)));
        when(security.hasPrivilegeReadOnly(user, "_lab", "r", null)).thenReturn(true);
        when(security.hasPrivilegeReadOnly(user, "_lab", "r", "42")).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(user, 42)).thenReturn(true);
        assertThat(access.countVisible(user, List.of(lab, other))).isEqualTo(1);
        org.mockito.Mockito.verify(routes).findRoutesByLabNos(List.of(17));
        org.mockito.Mockito.verifyNoMoreInteractions(routes);
    }

    @Test
    void shouldApplyInboxChartPolicy_whenHospitalReportIsRouted() {
        var user = mock(LoggedInInfo.class);
        var security = mock(SecurityInfoManager.class);
        var reports = mock(HRMDocumentToDemographicDao.class);
        var access = new InboxReportAccessService(security, mock(PatientLabRoutingDao.class), reports);
        when(user.getLoggedInProviderNo()).thenReturn("41");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> access.requireInbox(user)).isInstanceOf(SecurityException.class);
        when(security.hasPrivilegeReadOnly(user, "_lab", "r", null)).thenReturn(true);
        access.requireInbox(user);
        var link = new io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic();
        link.setDemographicNo(42);
        when(reports.findByHrmDocumentId(17)).thenReturn(List.of(link));
        when(security.hasPrivilegeReadOnly(user, "_demographic", "r", "42")).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(user, 42)).thenReturn(true, false);
        assertThat(access.canRead(user, 17, "HRM", null)).isTrue();
        assertThat(access.canRead(user, 17, "HRM", null)).isFalse();
    }
}
