/**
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

package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Reads the visit carried by one Health Tracker window. A chart opened without
 * an appointment has no visit, even if another window selected one since.
 *
 * @since 2026-12-29
 */
public final class HealthTrackerVisit {
    private HealthTrackerVisit() {
    }

    /**
     * Parses the same parameter on navigation and save. The save action also
     * checks the appointment against the patient before writing.
     *
     * @param request the tracker page, a return link or the submitted form
     * @return the appointment number, or zero for a chart without a visit
     * @throws IllegalArgumentException if the number is malformed or ambiguous
     */
    public static int fromRequest(HttpServletRequest request) {
        String[] values = request.getParameterValues("appointmentNo");
        if (values == null) {
            return 0;
        }
        if (values.length != 1 || !values[0].matches("[0-9]{1,10}")) {
            throw new IllegalArgumentException("Invalid Health Tracker appointment number");
        }
        return Integer.parseInt(values[0]);
    }
}
