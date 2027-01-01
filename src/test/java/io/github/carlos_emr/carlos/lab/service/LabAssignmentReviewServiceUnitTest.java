/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.lab.service;

import io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7LinkDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7MessageDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7PidDao;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao;
import io.github.carlos_emr.carlos.commn.dao.LabPatientPhysicianInfoDao;
import io.github.carlos_emr.carlos.commn.dao.MdsMSHDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@Tag("unit")
@Tag("lab")
class LabAssignmentReviewServiceUnitTest {
    private final PatientLabRoutingDao routes = mock(PatientLabRoutingDao.class);
    private final MeasurementDao measurements = mock(MeasurementDao.class);
    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final LoggedInInfo actor = mock(LoggedInInfo.class);
    private final LabAssignmentReviewService review = new LabAssignmentReviewService(routes, measurements,
            security, mock(Hl7PidDao.class), mock(Hl7LinkDao.class),
            mock(Hl7TextMessageDao.class), mock(MdsMSHDao.class),
            mock(LabPatientPhysicianInfoDao.class), mock(Hl7MessageDao.class));
    private String revision;

    @BeforeEach
    void setUp() {
        var routing = new PatientLabRouting(17, "HL7", 101);
        var reading = new Measurement(42);
        reading.setDemographicId(103);
        when(routes.findByLabNoAndLabTypeForUpdate(17, "HL7")).thenReturn(List.of(routing));
        when(measurements.findByValue("lab_no", "17")).thenReturn(List.of(reading));
        when(security.isAllowedAccessToPatientRecord(eq(actor), anyInt())).thenReturn(true);
        when(security.hasPrivilege(eq(actor), eq("_lab"), eq("w"), anyString())).thenReturn(true);
        revision = LabAssignmentReviewService.hl7Revision(17, List.of(routing), List.of(reading));
    }

    @ParameterizedTest
    @ValueSource(ints = {101, 102, 103})
    void shouldRejectRestrictedSourceDestinationOrReadingOwner(int blocked) {
        when(security.isAllowedAccessToPatientRecord(actor, blocked)).thenReturn(false);
        assertThatThrownBy(() -> review.requireCurrent(17, "HL7", revision, 102, actor))
                .isInstanceOf(SecurityException.class);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 101})
    void shouldRejectReadingRemovedOrMovedWhileTheRouteIsUnchanged(int newOwner) {
        var moved = new Measurement(42);
        moved.setDemographicId(newOwner);
        when(measurements.findByValue("lab_no", "17")).thenReturn(newOwner == 0 ? List.of() : List.of(moved));
        assertThatThrownBy(() -> review.requireCurrent(17, "HL7", revision, 102, actor))
                .isInstanceOf(LabAssignmentReviewService.Changed.class);
    }

    @ParameterizedTest
    @ValueSource(ints = {101, 102, 103})
    void shouldRequireLabWriteOnEveryAffectedChart(int blocked) {
        when(security.hasPrivilege(actor, "_lab", "w", Integer.toString(blocked))).thenReturn(false);
        assertThatThrownBy(() -> review.requireCurrent(17, "HL7", revision, 102, actor))
                .isInstanceOf(SecurityException.class);
    }
}
