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
package io.github.carlos_emr.carlos.demographic;

import java.util.List;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Asks for access to the patient whom a request names, for pages of the chart that read the patient from the request
 * themselves. Their links use different names for the number; all of them count, and two different patients are refused.
 */
@Component
public class NamedPatientAccess {

    private static final List<String> NAMES = List.of("demographic_no", "demographicNo", "demographicId", "demographicID", "demoNo");

    private final SecurityInfoManager security;

    public NamedPatientAccess(SecurityInfoManager security) {
        this.security = security;
    }

    /**
     * @return the number of the patient, or null if the request names none
     * @throws ResponseStatusException 400 for a number that cannot be a patient
     * @throws SecurityException for two different patients, and for one whose record is closed to the user
     */
    public Integer require(HttpServletRequest request, LoggedInInfo user) {
        Integer patient = null;
        for (String name : NAMES) {
            patient = same(patient, request.getParameterValues(name));
        }
        if (patient != null && !security.isAllowedAccessToPatientRecord(user, patient)) {
            throw new SecurityException("Patient record access denied");
        }
        return patient;
    }

    private static Integer same(Integer patient, String[] values) {
        if (values == null) return patient;
        for (String value : values) {
            int number = number(value);
            if (patient != null && patient != number) throw new SecurityException("Conflicting patient scope");
            patient = number;
        }
        return patient;
    }

    private static int number(String value) {
        if (value != null && value.matches("[0-9]{1,10}")) {
            long number = Long.parseLong(value);
            if (number > 0 && number <= Integer.MAX_VALUE) return (int) number;
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
    }
}
