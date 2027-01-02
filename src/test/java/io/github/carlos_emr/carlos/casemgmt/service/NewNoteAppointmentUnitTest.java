/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.casemgmt.service;

import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.util.Date;
import java.util.Locale;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@Tag("unit")
class NewNoteAppointmentUnitTest extends CarlosUnitTestBase {
    @Test
    void shouldIncludeAppointmentReason_onlyForSamePatient() {
        var appointments = createAndRegisterMock(OscarAppointmentDao.class);
        var visit = new Appointment();
        visit.setDemographicNo(101);
        visit.setAppointmentDate(new Date());
        visit.setReason("Synthetic visit");
        when(appointments.find(7)).thenReturn(visit);
        var manager = new CaseManagementManagerImpl();
        manager.setOscarAppointmentDao(appointments);

        var note = manager.makeNewNote("900001", "101", "", "7", Locale.CANADA);
        assertThat(note.getAppointmentNo()).isEqualTo(7);
        assertThat(note.getNote()).contains("Synthetic visit");
        assertThatThrownBy(() -> manager.makeNewNote("900001", "102", "", "7", Locale.CANADA))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> manager.makeNewNote("900001", "101", "", "8", Locale.CANADA))
                .isInstanceOf(IllegalArgumentException.class);
        for (String none : new String[]{null, "0"}) {
            assertThat(manager.makeNewNote("900001", "101", "", none, Locale.CANADA).getNote()).isEmpty();
        }
    }
}
