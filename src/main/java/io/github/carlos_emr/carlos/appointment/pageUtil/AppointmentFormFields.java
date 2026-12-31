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

package io.github.carlos_emr.carlos.appointment.pageUtil;

import java.util.Date;
import java.util.Objects;

import org.apache.commons.lang3.StringUtils;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.MyDateFormat;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import jakarta.servlet.http.HttpServletRequest;

/**
 * The fields of the forms Add Appointment and Edit Appointment as they were sent. The text of a refused form is shown again
 * to the letter, so nothing is converted before it is needed.
 *
 * @since 2026-12-31
 */
final class AppointmentFormFields {

    private final HttpServletRequest request;

    AppointmentFormFields(HttpServletRequest request) {
        this.request = request;
    }

    /** @return {@code null} if the form has no such field */
    String text(String name) {
        return request.getParameter(name);
    }

    /** The texts that have a limit; see {@link AppointmentTextBounds}. */
    AppointmentTextBounds.Values texts(String name, Appointment previous) {
        return AppointmentTextBounds.submitted(request, name, previous);
    }

    /**
     * The patient that the form names, 0 for none.
     *
     * @throws ResponseStatusException 400 for a text that is no number: read as none, it would take the appointment away
     *                                 from its patient
     */
    int patient() {
        String patient = StringUtils.trimToNull(text("demographic_no"));
        try {
            return patient == null ? 0 : Integer.parseInt(patient);
        } catch (NumberFormatException _) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "invalid demographic_no");
        }
    }

    /** @return {@code null} if the field names no day */
    Date day() {
        return ConversionUtils.fromDateString(text("appointment_date"));
    }

    /** @return {@code null} if the field names no time */
    Date start() {
        return time("start_time");
    }

    /** @return {@code null} if the field names no time */
    Date end() {
        return time("end_time");
    }

    private Date time(String name) {
        String time = StringUtils.defaultString(text(name));
        try {
            time = MyDateFormat.getTimeXX_XX_XX(time);
        } catch (NumberFormatException _) {
            // It has seconds, or it is no time at all.
        }
        return ConversionUtils.fromTimeStringNoSeconds(time);
    }

    /** An appointment without a day or a time would be on no day sheet. */
    boolean hasSlot() {
        return day() != null && start() != null && end() != null;
    }

    boolean wantsReceipt() {
        return "1".equals(text("printReceipt"));
    }

    /** Copies the fields that both forms have onto the appointment. */
    void applyTo(Appointment appointment, AppointmentTextBounds.Values texts) {
        appointment.setAppointmentDate(day());
        appointment.setStartTime(start());
        appointment.setEndTime(end());
        appointment.setName(texts.name());
        // Stored text can have the line ends of an older version. The setters normalize them, so text that is the same is
        // left alone.
        if (!Objects.equals(appointment.getNotes(), texts.notes())) {
            appointment.setNotes(texts.notes());
        }
        if (!Objects.equals(appointment.getReason(), texts.reason())) {
            appointment.setReason(texts.reason());
        }
        appointment.setDemographicNo(patient());
        appointment.setLocation(text("location"));
        appointment.setResources(texts.resources());
        appointment.setType(text("type"));
        appointment.setStyle(text("style"));
        appointment.setBilling(text("billing"));
        appointment.setStatus(text("status"));
        appointment.setRemarks(text("remarks"));
        appointment.setUrgency(StringUtils.defaultString(text("urgency")));
        String reasonCode = text("reasonCode");
        if (StringUtils.isNotEmpty(reasonCode)) {
            appointment.setReasonCode(ConversionUtils.fromIntString(reasonCode));
        }
    }

    /** Whether the appointment has all the values of the form already, as after an earlier click on the same button. */
    boolean areStoredIn(Appointment stored) {
        AppointmentTextBounds.Values texts = texts(text("keyword"), stored);
        String reasonCode = text("reasonCode");
        return stored.getDemographicNo() == patient()
                && ConversionUtils.toDateString(stored.getAppointmentDate()).equals(ConversionUtils.toDateString(day()))
                && isSameTime(stored.getStartTime(), start())
                && isSameTime(stored.getEndTime(), end())
                && Objects.equals(stored.getName(), texts.name())
                && Objects.equals(stored.getNotes(), texts.notes())
                && Objects.equals(stored.getReason(), texts.reason())
                && Objects.equals(stored.getLocation(), text("location"))
                && Objects.equals(stored.getResources(), texts.resources())
                // getType() reads a stored NULL as the empty string.
                && Objects.equals(stored.getType(), StringUtils.defaultString(text("type")))
                && Objects.equals(stored.getStyle(), text("style"))
                && Objects.equals(stored.getBilling(), text("billing"))
                && Objects.equals(stored.getStatus(), text("status"))
                && Objects.equals(stored.getRemarks(), text("remarks"))
                && Objects.equals(stored.getUrgency(), StringUtils.defaultString(text("urgency")))
                && (StringUtils.isEmpty(reasonCode)
                        || Objects.equals(stored.getReasonCode(), ConversionUtils.fromIntString(reasonCode)));
    }

    private static boolean isSameTime(Date stored, Date entered) {
        return ConversionUtils.toTimeString(stored).equals(ConversionUtils.toTimeString(entered));
    }
}
