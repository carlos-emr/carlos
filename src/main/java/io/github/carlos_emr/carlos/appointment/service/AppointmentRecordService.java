/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.appointment.service;

import java.util.function.Consumer;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.OtherIdManager;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.managers.ScheduleManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Stores one appointment of the forms Add Appointment and Edit Appointment together with its number in the clinic's other
 * system.
 *
 * @since 2026-12-31
 */
@Service
public class AppointmentRecordService {

    private static final String MC_NUMBER = "appt_mc_number";

    private final OscarAppointmentDao appointments;
    private final ScheduleManager schedule;

    public AppointmentRecordService(OscarAppointmentDao appointments, ScheduleManager schedule) {
        this.appointments = appointments;
        this.schedule = schedule;
    }

    /**
     * Stores a new appointment.
     *
     * @param storageStarted called in the transaction before anything is stored, so that the form's token learns how it ends
     * @return its number; 0 if it got none
     */
    @Transactional
    public int book(Appointment appointment, String mcNumber, Runnable storageStarted) {
        storageStarted.run();
        appointments.persist(appointment);
        if (appointment.getId() == null) {
            return 0;
        }
        OtherIdManager.saveIdAppointment(appointment.getId(), MC_NUMBER, mcNumber);
        return appointment.getId();
    }

    /**
     * Changes an appointment.
     *
     * @param version the version that the user has seen, or {@code null} to change whatever is stored now
     * @param change  is applied to the locked row; an exception out of it undoes everything
     * @return the appointment as it is stored now
     * @throws io.github.carlos_emr.carlos.managers.AppointmentUpdateException if it is gone or has another version
     */
    @Transactional
    public Appointment change(LoggedInInfo user, int appointment, String version, String mcNumber, Consumer<Appointment> change) {
        Appointment stored = schedule.updateAppointment(user, appointment, version, change);
        OtherIdManager.saveIdAppointment(appointment, MC_NUMBER, mcNumber);
        return stored;
    }
}
