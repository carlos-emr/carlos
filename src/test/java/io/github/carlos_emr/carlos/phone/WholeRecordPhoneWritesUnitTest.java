/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone;

import io.github.carlos_emr.carlos.PMmodule.service.AdmissionManager;
import io.github.carlos_emr.carlos.PMmodule.service.ClientManager;
import io.github.carlos_emr.carlos.PMmodule.service.ProgramManager;
import io.github.carlos_emr.carlos.PMmodule.web.CreateAnonymousClientAction;
import io.github.carlos_emr.carlos.commn.dao.DemographicArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.dashboard.handler.DemographicPatientStatusRosterStatusHandler;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@Tag("unit")
class WholeRecordPhoneWritesUnitTest extends CarlosUnitTestBase {
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldKeepNativePhoneColumns_whenTheDashboardChangesStatus(boolean roster) {
        var dao = createAndRegisterMock(DemographicDao.class);
        createAndRegisterMock(DemographicArchiveDao.class);
        createAndRegisterMock(DemographicExtDao.class);
        createAndRegisterMock(DemographicExtArchiveDao.class);
        var target = new DemographicPatientStatusRosterStatusHandler();
        Object previous = ReflectionTestUtils.getField(DemographicPatientStatusRosterStatusHandler.class, "demographicDao");
        var info = mock(LoggedInInfo.class);
        when(info.getLoggedInProviderNo()).thenReturn("37");
        target.setLoggedinInfo(info);
        var row = new Demographic();
        ReflectionTestUtils.setField(row, "phone", "(604) 555-0100");
        ReflectionTestUtils.setField(row, "phone2", null);
        when(dao.getDemographic("71")).thenReturn(row);
        try {
            ReflectionTestUtils.setField(DemographicPatientStatusRosterStatusHandler.class, "demographicDao", dao);
            assertThat(roster ? target.setRosterStatus("71", "RO") : target.setPatientStatusInactive("71")).isTrue();
            verify(dao).save(row);
            assertThat(ReflectionTestUtils.getField(row, "phone")).isEqualTo("(604) 555-0100");
            assertThat(ReflectionTestUtils.getField(row, "phone2")).isNull();
        } finally {
            ReflectionTestUtils.setField(DemographicPatientStatusRosterStatusHandler.class, "demographicDao", previous);
        }
    }

    @Test
    void shouldLeavePhoneColumnsAtTheirNativeDefaults_whenAnAnonymousClientIsGenerated() {
        var clients = createAndRegisterMock(ClientManager.class);
        createAndRegisterMock(AdmissionManager.class);
        createAndRegisterMock(ProgramManager.class);
        var fresh = new Demographic();
        doAnswer(call -> { call.<Demographic>getArgument(0).setDemographicNo(71); return null; })
                .when(clients).saveClient(any());
        var saved = CreateAnonymousClientAction.generateAnonymousClient("37", 7);
        verify(clients).saveClient(saved);
        assertThat(ReflectionTestUtils.getField(saved, "phone")).isEqualTo(ReflectionTestUtils.getField(fresh, "phone"));
        assertThat(ReflectionTestUtils.getField(saved, "phone2")).isEqualTo(ReflectionTestUtils.getField(fresh, "phone2"));
    }
}
