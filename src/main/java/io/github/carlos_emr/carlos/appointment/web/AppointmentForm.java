/*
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
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.appointment.web;

import io.github.carlos_emr.MyDateFormat;
import io.github.carlos_emr.carlos.appointment.pageUtil.AppointmentEditConflict;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import java.util.Date;
import org.apache.commons.lang3.StringUtils;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * An appointment as the Add Appointment or Edit Appointment form sends it, also through the pages for a group and for
 * repeats, which carry the fields along. A field is null when the form has no such field.
 *
 * @param appointment_no     the stored appointment that the form shows; null for a new one
 * @param appointmentVersion the version that the form shows, see {@link AppointmentEditConflict}
 * @param demographic_no     null for a booking without a patient
 * @param keyword            the name that the schedule shows
 * @param appt_mc_number     the number of the appointment in the clinic's other system
 * @since 2026-12-31
 */
public record AppointmentForm(Integer appointment_no, String appointmentVersion, String provider_no, Integer demographic_no,
                              String appointment_date, String start_time, String end_time, String keyword, String notes,
                              String reason, String location, String resources, String type, String style, String billing,
                              String status, String remarks, String urgency, Integer reasonCode, String appt_mc_number) {

    /** @return null if the form names no version */
    public String version() {
        return StringUtils.trimToNull(appointmentVersion);
    }

    /** @return 0 for a booking without a patient */
    public int patient() {
        return demographic_no == null ? 0 : demographic_no;
    }

    /** The day of the appointment; a text that names none ends the request with status 400. */
    public Date day() {
        return known(ConversionUtils.fromDateString(appointment_date));
    }

    /** The time at which it begins, as in 09:00 or 9:00am; a text that names none ends the request with status 400. */
    public Date start() {
        return time(start_time);
    }

    /** As {@link #start()}, for the time at which it ends. */
    public Date end() {
        return time(end_time);
    }

    private static Date time(String text) {
        try {
            return known(ConversionUtils.fromTimeStringNoSeconds(MyDateFormat.getTimeXX_XX_XX(StringUtils.defaultString(text))));
        } catch (NumberFormatException unreadable) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "no time", unreadable);
        }
    }

    private static Date known(Date value) {
        if (value == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "no date or time");
        }
        return value;
    }
}
