/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.olis.web;

import io.github.carlos_emr.carlos.integration.olis.config.OlisPrivileges;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisConfigDao;
import io.github.carlos_emr.carlos.integration.olis.model.OlisConfig;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/** Answers what each address of the OLIS search asks first: may the user read this patient, and is OLIS in use here? */
@Component
public class OlisRequestResolver {

    private final SecurityInfoManager rights;
    // Created on first use, because not every clinic has OLIS.
    private final ObjectProvider<OlisConfigDao> settings;

    public OlisRequestResolver(SecurityInfoManager rights, ObjectProvider<OlisConfigDao> settings) {
        this.rights = rights;
        this.settings = settings;
    }

    /** A user who may use OLIS for the patient, or without one where {@code demographicNo} is {@code null}. */
    record ClinicalRequest(LoggedInInfo user, Integer demographicNo, OlisConfig config) {

        String providerNo() {
            return user.getLoggedInProviderNo();
        }

        /** @throws OlisRefusedException if the request names no patient */
        int requiredPatient() {
            if (demographicNo == null) {
                throw new OlisRefusedException(HttpStatus.BAD_REQUEST, "MISSING_DEMOGRAPHIC",
                        "demographicNo is required.");
            }
            return demographicNo;
        }
    }

    /**
     * The patient whom the request names, if any.
     *
     * @param labRight the right to {@code _lab} that is needed, {@code "r"} or {@code "w"}
     * @throws SecurityException       if the user has no right to the results of this patient
     * @throws ResponseStatusException 404 while OLIS is switched off
     */
    ClinicalRequest clinical(HttpServletRequest request, LoggedInInfo user, String labRight) {
        Integer demographicNo = OlisWebReplies.parsePositiveInt(request.getParameter("demographicNo"));
        requireAccess(user, labRight, demographicNo);
        return new ClinicalRequest(user, demographicNo, enabledConfig());
    }

    /** For what is about no patient. */
    ClinicalRequest withoutPatient(LoggedInInfo user) {
        requireAccess(user, "r", null);
        return new ClinicalRequest(user, null, enabledConfig());
    }

    /** @throws SecurityException if the user has no right to the results of this patient */
    void requireAccess(LoggedInInfo user, String labRight, Integer demographicNo) {
        OlisPrivileges.requireClinicalAccess(rights, user, labRight, demographicNo);
    }

    private OlisConfig enabledConfig() {
        return settings.getObject().findSingleton().filter(OlisConfig::isEnabled)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }
}
