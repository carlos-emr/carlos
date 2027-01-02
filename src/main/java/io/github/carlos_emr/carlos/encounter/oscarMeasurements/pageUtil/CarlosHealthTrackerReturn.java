/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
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
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;

/**
 * Carries the Health Tracker return parameters ({@code htracker}, {@code slim}, and {@code appointmentNo})
 * across the flowsheet print and customization pages.
 *
 * @param fromTracker   whether the page was opened from Health Tracker
 * @param trackerMode   {@code "slim"} when opened in slim mode, {@code "htracker"} for standard tracker mode, or {@code ""}
 * @param appointmentNo validated non-negative appointment number string, or {@code ""} when not from tracker
 * @param visitQuery    {@code "&appointmentNo=<n>"} when from tracker, or {@code ""}
 * @param queryString   {@code "&htracker=slim&appointmentNo=<n>"} or {@code "&htracker&appointmentNo=<n>"}, or {@code ""}
 * @since 2027-01-02
 */
public record CarlosHealthTrackerReturn(
        boolean fromTracker,
        String trackerMode,
        String appointmentNo,
        String visitQuery,
        String queryString) {

    /** Returned when the request does not originate from Health Tracker. */
    public static final CarlosHealthTrackerReturn NONE = new CarlosHealthTrackerReturn(false, "", "", "", "");

    /**
     * Parses Health Tracker return parameters from the given request.
     *
     * @param request HttpServletRequest the incoming page request
     * @return CarlosHealthTrackerReturn validated return parameters, or {@link #NONE} when absent
     * @throws ResponseStatusException with HTTP 400 when {@code htracker} is present and {@code appointmentNo} is invalid
     */
    public static CarlosHealthTrackerReturn fromRequest(HttpServletRequest request) {
        if (request == null || request.getParameter("htracker") == null) {
            return NONE;
        }
        String mode = "slim".equals(request.getParameter("htracker")) ? "slim" : "htracker";
        String validatedAppointmentNo;
        try {
            validatedAppointmentNo = Integer.toString(HealthTrackerVisit.fromRequest(request));
        } catch (IllegalArgumentException invalidVisit) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        String visit = "&appointmentNo=" + validatedAppointmentNo;
        String query = ("slim".equals(mode) ? "&htracker=slim" : "&htracker") + visit;
        return new CarlosHealthTrackerReturn(true, mode, validatedAppointmentNo, visit, query);
    }

    /**
     * Appends the full Health Tracker query fragment ({@code &htracker[=slim]&appointmentNo=<n>}) when active.
     *
     * @param address LocalAddress base application address
     * @return String address string with the tracker query fragment appended when active
     */
    public String appendQuery(LocalAddress address) {
        return fromTracker ? address + queryString : address.toString();
    }

    /**
     * Appends only the visit query fragment ({@code &appointmentNo=<n>}) when active.
     *
     * @param address LocalAddress base application address
     * @return String address string with the visit query fragment appended when active
     */
    public String appendVisitQuery(LocalAddress address) {
        return fromTracker ? address + visitQuery : address.toString();
    }
}
