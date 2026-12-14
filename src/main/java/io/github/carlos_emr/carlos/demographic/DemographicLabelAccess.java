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
package io.github.carlos_emr.carlos.demographic;

import java.io.IOException;
import jakarta.servlet.http.HttpServletResponse;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;

/** Authorizes the patient used by label queries before loading any report data. */
final class DemographicLabelAccess {
    private DemographicLabelAccess() { }

    /**
     * Returns the authorized canonical patient ID, or null after an authorized
     * caller supplies an invalid ID. Access denial takes precedence over HTTP 400.
     *
     * <p>Three checks, in this order. A login without chart-wide {@code _demographic} read is
     * refused before the identifier is looked at, so an invalid identifier tells it nothing. An
     * identifier that is not a canonical positive patient number (a typo, a HIN, or an alias such
     * as {@code 00123}, which JDBC would match to patient 123) is then answered 400. Last, the
     * canonical number gets the patient-specific read check, which also refuses a lockout on that
     * patient.</p>
     *
     * <p>The identifier is never handed to the privilege check before it is validated:
     * {@code SecurityInfoManager} refuses any non-canonical patient number outright (#6958), so
     * doing so answered an authorized caller's typo with 403, as if access were the problem.</p>
     */
    static String authorizeRead(LoggedInInfo loggedInInfo, String requestedId,
            HttpServletResponse response, SecurityInfoManager securityInfoManager) throws IOException {
        requireRead(loggedInInfo, null, securityInfoManager);
        String demographicNo = PatientRecordAccess.canonicalizePositiveDemographicNo(requestedId);
        if (demographicNo == null) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid patient identifier");
            return null;
        }
        requireRead(loggedInInfo, demographicNo, securityInfoManager);
        return demographicNo;
    }

    private static void requireRead(LoggedInInfo loggedInInfo, String demographicNo,
            SecurityInfoManager securityInfoManager) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "r", demographicNo)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }
    }
}
