/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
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
class InboxReportAccessUnitTest extends CarlosUnitTestBase {
    @Test
    void shouldCheckAllStoredPatients_evenWhenTheCountHasNoDisplayPatient() {
        var user = mock(LoggedInInfo.class);
        var security = mock(SecurityInfoManager.class);
        var routes = mock(PatientLabRoutingDao.class);
        var access = new InboxReportAccess(security, routes, mock(HRMDocumentToDemographicDao.class));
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
        assertThat(access.canRead(user, 18, "HL7", 0)).isFalse();
        assertThat(access.canRead(user, 17, "HL7", 42)).isFalse();
        when(security.isAllowedAccessToPatientRecord(user, 43)).thenReturn(true);
        assertThat(access.canRead(user, 17, "HL7", 42)).isTrue();
        assertThat(access.canRead(user, 17, "HL7", 44)).isFalse();
        assertThat(access.canRead(user, 17, "DOC", 42)).isFalse();
        assertThat(access.canRead(user, 17, "HRM", 42)).isFalse();
        assertThat(access.canRead(user, 0, "HL7", null)).isFalse();
    }
}
