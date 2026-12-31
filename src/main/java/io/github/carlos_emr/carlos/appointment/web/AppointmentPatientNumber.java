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

import org.apache.commons.lang3.StringUtils;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * The patient that a request about an appointment names.
 *
 * @since 2026-12-31
 */
public final class AppointmentPatientNumber {

    private AppointmentPatientNumber() {
    }

    /**
     * Lets no text through that the parts of a page would read differently, each in its own way. A request may name no
     * patient.
     *
     * @throws ResponseStatusException 400 if the text is no plain number
     */
    public static void require(String text) {
        if (StringUtils.isEmpty(text)) {
            return;
        }
        try {
            if (text.chars().allMatch(digit -> digit >= '0' && digit <= '9')) {
                Integer.parseInt(text);
                return;
            }
        } catch (NumberFormatException _) {
            // more digits than a number has
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "invalid demographic_no");
    }
}
