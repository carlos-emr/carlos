/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone;

import io.github.carlos_emr.carlos.PMmodule.service.ProviderManager;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.dashboard.service.DrilldownPatientsService;
import io.github.carlos_emr.carlos.managers.MessagingManager;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@Tag("unit")
class WholeRecordPhoneWritesUnitTest extends CarlosUnitTestBase {
    @Test
    void shouldKeepNativePhoneColumns_whenTheDashboardSetsAPatientInactive() {
        var dao = mock(DemographicDao.class);
        var target = new DrilldownPatientsService(dao, mock(DemographicExtDao.class), mock(TicklerManager.class),
                mock(MessagingManager.class), mock(ProviderManager.class));
        var info = mock(LoggedInInfo.class);
        when(info.getLoggedInProviderNo()).thenReturn("37");
        var row = new Demographic();
        ReflectionTestUtils.setField(row, "phone", "(604) 555-0100");
        ReflectionTestUtils.setField(row, "phone2", null);
        when(dao.findForUpdate(71)).thenReturn(row);

        assertThat(target.setInactive(info, 71)).isTrue();

        verify(dao).save(row);
        assertThat(ReflectionTestUtils.getField(row, "phone")).isEqualTo("(604) 555-0100");
        assertThat(ReflectionTestUtils.getField(row, "phone2")).isNull();
    }
}
