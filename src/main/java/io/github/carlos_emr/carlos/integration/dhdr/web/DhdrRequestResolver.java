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
package io.github.carlos_emr.carlos.integration.dhdr.web;

import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrAvailability;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrAvailabilityResolver;
import io.github.carlos_emr.carlos.integration.dhdr.support.DhdrText;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBeanResolver;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Locale;
import java.util.ResourceBundle;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Lazy;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/** Answers what each address of DHDR asks first: may the user read this patient, and is DHDR in use here? */
@Component
@Lazy
public class DhdrRequestResolver {

    private final SecurityInfoManager rights;
    // Needs the key of the ONE ID store, so it is created with the first request.
    private final ObjectProvider<DhdrAvailabilityResolver> availability;

    public DhdrRequestResolver(SecurityInfoManager rights, ObjectProvider<DhdrAvailabilityResolver> availability) {
        this.rights = rights;
        this.availability = availability;
    }

    /** A user who may read the prescriptions of the patient, while DHDR is switched on. */
    record PatientRequest(LoggedInInfo user, int demographicNo, DhdrAvailability availability, Locale locale) {

        String providerNo() {
            return user.getLoggedInProviderNo();
        }

        ResourceBundle texts() {
            return DhdrRequestResolver.texts(locale);
        }

        /** Writes one entry for the patient into the access log. */
        void log(String action, String what) {
            String patient = String.valueOf(demographicNo);
            LogAction.addLog(user, action, LogConst.CON_DHDR, patient, patient, what);
        }
    }

    static ResourceBundle texts(Locale locale) {
        return ResourceBundle.getBundle(DhdrText.BUNDLE, locale);
    }

    /**
     * The patient whom the request names.
     *
     * @throws SecurityException       if the user has no right to the prescriptions of this patient, or none is named
     * @throws ResponseStatusException 404 while DHDR is switched off
     */
    PatientRequest patient(HttpServletRequest request, LoggedInInfo user, Locale locale) {
        int demographicNo = requirePatient(request, user);
        return new PatientRequest(user, demographicNo, enabled(), locale);
    }

    /** The right alone, for what is there whether or not DHDR is switched on. */
    int requirePatient(HttpServletRequest request, LoggedInInfo user) {
        RxRequestedPatientAccess.require(rights, user, request, "_rx", "r");
        return RxSessionBeanResolver.requestedDemographicNo(request);
    }

    /** @throws ResponseStatusException 404 while DHDR is switched off, or while its tables cannot be read */
    DhdrAvailability enabled() {
        DhdrAvailability now = now();
        if (!now.isEnabled()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return now;
    }

    DhdrAvailability now() {
        return availability.getObject().resolve();
    }
}
