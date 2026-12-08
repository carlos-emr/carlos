/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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

package io.github.carlos_emr.carlos.webserv;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.apache.cxf.binding.soap.SoapFault;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Applies patient-scoped privileges and chart access to SOAP operations.
 *
 * @since 2026-12-04
 */
final class SoapPatientAccess {
    private SoapPatientAccess() {
    }

    static boolean allowed(SecurityInfoManager security, LoggedInInfo caller, String object,
            String privilege, Integer patient, boolean readOnly) {
        if (caller == null || patient == null || patient <= 0) {
            return false;
        }
        String scope = patient.toString();
        return (readOnly
                ? security.hasPrivilegeReadOnlyOrThrow(caller, object, privilege, scope)
                : security.hasPrivilege(caller, object, privilege, scope))
                && security.isAllowedAccessToPatientRecord(caller, patient);
    }

    static boolean allowsRecordRead(SecurityInfoManager security, LoggedInInfo caller, String object,
            String privilege, Integer patient) {
        if (caller == null || patient == null || patient <= 0) {
            return false;
        }
        try {
            return security.hasPrivilegeOrThrow(caller, object, privilege, patient.toString())
                    && security.isAllowedAccessToPatientRecord(caller, patient);
        } catch (RuntimeException failure) {
            throw new SoapFault("Patient access could not be verified", failure, SoapFault.FAULT_CODE_SERVER);
        }
    }

    static <T> Predicate<T> patientRows(SecurityInfoManager security, LoggedInInfo caller, String object,
            Function<T, Integer> patient) {
        Map<Integer, Boolean> decisions = new HashMap<>();
        return row -> {
            try {
                return row != null && decisions.computeIfAbsent(patient.apply(row),
                        id -> allowed(security, caller, object, SecurityInfoManager.READ, id, true));
            } catch (RuntimeException failure) {
                throw new SoapFault("Patient access could not be verified", failure, SoapFault.FAULT_CODE_SERVER);
            }
        };
    }
}
