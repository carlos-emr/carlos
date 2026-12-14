/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 * <p>
 * Modifications made by Magenta Health in 2024.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.managers;

import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao.VisitRow;
import java.util.Date;
import java.util.List;

import io.github.carlos_emr.carlos.appointment.dto.AppointmentListItemDTO;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.AppointmentStatus;
import io.github.carlos_emr.carlos.commn.model.LookupListItem;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

public interface AppointmentManager {

    public List<Appointment> getAppointmentHistoryWithoutDeleted(LoggedInInfo loggedInInfo, Integer demographicNo, Integer offset, Integer limit);

    public List<Object> getAppointmentHistoryWithDeleted(LoggedInInfo loggedInInfo, Integer demographicNo, Integer offset, Integer limit);

    /**
     * Adds an appointment to the system.
     *
     * @param loggedInInfo logged in provider information
     * @param appointment appointment data to add
     */
    public void addAppointment(LoggedInInfo loggedInInfo, Appointment appointment);

    public void updateAppointment(LoggedInInfo loggedInInfo, Appointment appointment);

    public void deleteAppointment(LoggedInInfo loggedInInfo, int apptNo);

    public Appointment getAppointment(LoggedInInfo loggedInInfo, int apptNo);

    public Appointment updateAppointmentStatus(LoggedInInfo loggedInInfo, int apptNo, String status);


    public Appointment updateAppointmentType(LoggedInInfo loggedInInfo, int apptNo, String type);

    public Appointment updateAppointmentUrgency(LoggedInInfo loggedInInfo, int apptNo, String urgency);

    public List<AppointmentStatus> getAppointmentStatuses();

    public List<LookupListItem> getReasons();

    public List<Appointment> findMonthlyAppointments(LoggedInInfo loggedInInfo, String providerNo, int year, int month);

    public String getNextAppointmentDate(Integer demographicNo);

    /**
     * Returns lightweight appointment DTOs for a provider's daily schedule with
     * pre-joined patient names. Enforces read privilege check.
     *
     * @param loggedInInfo LoggedInInfo the logged-in user context
     * @param date Date the appointment date
     * @param providerNo String the provider number
     * @return List of AppointmentListItemDTO for the provider's daily schedule
     * @throws SecurityException if the caller lacks the {@code _appointment} read privilege
     * @since 2026-04-11
     */
    List<AppointmentListItemDTO> getDayAppointmentDTOs(LoggedInInfo loggedInInfo, Date date, String providerNo);

    /** History without billing enrichment, constrained to the caller and approved facility before paging. */
    default List<VisitRow> getOwnHistory(LoggedInInfo actor, int patient, int facility, Date from, Date through,
                                            int offset, int limit) {
        throw new UnsupportedOperationException("Own appointment history is unavailable");
    }

    /** Keyset-paginated own history ordered by {@code (appointmentDate, startTime, id)} descending. */
    default List<VisitRow> getOwnHistoryPage(LoggedInInfo actor, int patient, int facility, Date from, Date through,
                                             Date beforeDate, java.sql.Time beforeStart, Integer beforeId, int limit) {
        throw new UnsupportedOperationException("Own appointment history keyset page is unavailable");
    }

    /** Recheck appointment and chart access before reading an own booking. */
    default VisitRow getOwnVisit(LoggedInInfo actor, int patient, int id) {
        throw new UnsupportedOperationException("Own appointment is unavailable");
    }

}
