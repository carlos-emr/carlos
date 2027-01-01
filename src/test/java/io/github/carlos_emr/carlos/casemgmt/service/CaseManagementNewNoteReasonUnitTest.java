/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.casemgmt.service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.time.LocalDate;
import java.util.Locale;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * The heading a new note takes from its appointment when the note is requested over REST.
 * @since 2026-12-24
 */
@Tag("unit")
@Tag("casemgmt")
class CaseManagementNewNoteReasonUnitTest extends CarlosUnitTestBase {
    private static final String EMPTY_NEW_NOTE = "encounter.empty_new_note";
    private final OscarAppointmentDao appointments = mock(OscarAppointmentDao.class);
    private String configuredEmptyNote;

    @BeforeEach
    void setUp() {
        registerMock(OscarAppointmentDao.class, appointments);
        configuredEmptyNote = CarlosProperties.getInstance().getProperty(EMPTY_NEW_NOTE);
        CarlosProperties.getInstance().remove(EMPTY_NEW_NOTE);
    }

    @AfterEach
    void restoreConfiguration() {
        if (configuredEmptyNote != null) CarlosProperties.getInstance().setProperty(EMPTY_NEW_NOTE, configuredEmptyNote);
    }

    @Test
    void shouldLeaveReasonBlank_whenAppointmentHasNone() {
        CaseManagementNote note = newNoteForAppointmentWithReason(null);

        assertThat(note.getNote()).isEqualTo("[03-Feb-2027 .: ] \n");
        assertThat(note.getAppointmentNo()).isEqualTo(990902);
    }

    @Test
    void shouldKeepReason_whenAppointmentHasOne() {
        assertThat(newNoteForAppointmentWithReason("FAKE follow-up").getNote())
                .isEqualTo("[03-Feb-2027 .: FAKE follow-up] \n");
    }

    private CaseManagementNote newNoteForAppointmentWithReason(String reason) {
        Appointment appointment = new Appointment();
        appointment.setDemographicNo(1001);
        appointment.setAppointmentDate(java.sql.Date.valueOf(LocalDate.of(2027, 2, 3)));
        appointment.setReason(reason);
        when(appointments.find(990902)).thenReturn(appointment);
        CaseManagementManagerImpl manager = new CaseManagementManagerImpl();
        manager.setOscarAppointmentDao(appointments);
        return manager.makeNewNote("999998", "1001", "", "990902", Locale.ENGLISH);
    }
}
