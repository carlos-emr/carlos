/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Derived from WEB-INF/jsp/demographic/demographicaddarecord.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import org.apache.commons.lang3.StringUtils;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;

/**
 * Immutable display model for {@code WEB-INF/jsp/demographic/demographicaddarecord.jsp}.
 *
 * @param demographicNo     String newly created demographic identifier
 * @param appointmentReturn boolean {@code true} when registration should post back to appointment booking
 * @param appointmentUrl    String application-relative appointment booking URL with encoded query parameters
 * @since 2027-01-01
 */
public record RegistrationResultViewModel(
        String demographicNo,
        boolean appointmentReturn,
        String appointmentUrl) {

    /**
     * Builds the registration result view model from the saved patient number and original form fields.
     *
     * @param demographicNo String newly created demographic number
     * @param fields        PatientFormFields submitted registration form fields
     * @param bufName       String {@code last,first} value for the appointment booking form
     * @param bufChart      String chart number placeholder for the appointment booking form
     * @param bufDoctorNo   String provider number placeholder for the appointment booking form
     * @return RegistrationResultViewModel ready for rendering
     */
    public static RegistrationResultViewModel of(
            String demographicNo,
            PatientFormFields fields,
            String bufName,
            String bufChart,
            String bufDoctorNo) {
        String safeDemo = StringUtils.defaultString(demographicNo);
        String fromAppt = fields.text("fromAppt");
        String startTime = fields.text("start_time");
        String providerNo = fields.text("provider_no");
        String year = fields.text("year");
        String month = fields.text("month");
        String day = fields.text("day");
        boolean shouldReturn = ("1".equals(fromAppt) || "true".equalsIgnoreCase(fromAppt))
                && StringUtils.isNotBlank(startTime) && !"null".equalsIgnoreCase(startTime.trim())
                && StringUtils.isNotBlank(providerNo)
                && StringUtils.isNotBlank(year)
                && StringUtils.isNotBlank(month)
                && StringUtils.isNotBlank(day);
        if (!shouldReturn) {
            return new RegistrationResultViewModel(safeDemo, false, "");
        }
        String creator = StringUtils.defaultString(fields.text("creator"));
        String appointmentUrl = LocalAddress.of("/appointment/addappointment")
                .with("user_id", creator)
                .with("provider_no", StringUtils.defaultString(providerNo))
                .with("bFirstDisp", StringUtils.defaultString(fields.text("bFirstDisp")))
                .with("appointment_date", StringUtils.defaultString(fields.text("appointment_date")))
                .with("year", StringUtils.defaultString(year))
                .with("month", StringUtils.defaultString(month))
                .with("day", StringUtils.defaultString(day))
                .with("start_time", StringUtils.defaultString(startTime))
                .with("end_time", StringUtils.defaultString(fields.text("end_time")))
                .with("duration", StringUtils.defaultString(fields.text("duration")))
                .with("name", StringUtils.defaultString(bufName))
                .with("chart_no", StringUtils.defaultString(bufChart))
                .with("demographic_no", safeDemo)
                .with("messageID", StringUtils.defaultString(fields.text("messageId")))
                .with("doctor_no", StringUtils.defaultString(bufDoctorNo))
                .with("notes", StringUtils.defaultString(fields.text("notes")))
                .with("reason", StringUtils.defaultString(fields.text("reason")))
                .with("location", StringUtils.defaultString(fields.text("location")))
                .with("resources", StringUtils.defaultString(fields.text("resources")))
                .with("type", StringUtils.defaultString(fields.text("type")))
                .with("style", StringUtils.defaultString(fields.text("style")))
                .with("billing", StringUtils.defaultString(fields.text("billing")))
                .with("status", StringUtils.defaultString(fields.text("status")))
                .with("createdatetime", StringUtils.defaultString(fields.text("createdatetime")))
                .with("creator", creator)
                .with("remarks", StringUtils.defaultString(fields.text("remarks")))
                .toString();
        return new RegistrationResultViewModel(safeDemo, true, appointmentUrl);
    }
}
