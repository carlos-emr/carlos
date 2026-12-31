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

import io.github.carlos_emr.carlos.appointment.pageUtil.AppointmentEditConflict;
import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.commons.lang3.StringUtils;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * A provider who is ticked on the page of a group of appointments.
 *
 * @param withPatient   whether the first box is ticked: the appointment is the patient's own; the second box books the
 *                      time of the provider only
 * @param appointmentNo the stored appointment of the provider at this time; null if there is none
 * @param version       the version of the stored appointment that the page shows; null if the page names none
 * @since 2026-12-31
 */
public record AppointmentGroupRow(boolean withPatient, String providerNo, Integer appointmentNo, String version) {

    private static final Pattern BOX = Pattern.compile("(one|two)(\\d+)");

    /** @return the ticked rows, in the order of the page */
    static List<AppointmentGroupRow> tickedIn(HttpServletRequest request) {
        List<AppointmentGroupRow> rows = new ArrayList<>();
        for (String name : request.getParameterMap().keySet()) {
            Matcher box = BOX.matcher(name);
            if (box.matches()) {
                String row = box.group(2);
                rows.add(new AppointmentGroupRow("one".equals(box.group(1)), request.getParameter("provider_no" + row),
                        number(request.getParameter("appointment_no" + row)),
                        StringUtils.trimToNull(request.getParameter(AppointmentEditConflict.ROW_PARAMETER_PREFIX + row))));
            }
        }
        return rows;
    }

    private static Integer number(String appointment) {
        try {
            return StringUtils.isBlank(appointment) ? null : Integer.valueOf(appointment.trim());
        } catch (NumberFormatException unreadable) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "appointment_no", unreadable);
        }
    }
}
