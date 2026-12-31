/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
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
package io.github.carlos_emr.carlos.integration.ereferral.web;

import java.util.Optional;
import java.util.regex.Pattern;

import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestDao;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import io.github.carlos_emr.carlos.integration.smart.config.SmartPrivileges;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/**
 * Finds the referral that a request names and says whether the user may open or change it. Every refusal goes to
 * the access log of the referrals, with what the user had asked for.
 *
 * <p>Only an Ontario clinic has referrals, so nothing of this is made before the first request for one.</p>
 *
 * @since 2026-12-31
 */
@Component
public class EReferralRequestResolver {

    private static final String NO_RIGHT = "missing required sec object (_con/_ereferral)";
    private static final String NO_CHART = "missing required sec object (_demographic)";
    private static final Pattern ID = Pattern.compile("[A-Za-z0-9._-]{1,128}");

    private final SecurityInfoManager rights;
    private final CaseManagementManager programs;
    // Created on first use, because not every clinic has eReferral.
    private final ObjectProvider<EReferralRequestDao> referrals;

    public EReferralRequestResolver(SecurityInfoManager rights, CaseManagementManager programs,
            ObjectProvider<EReferralRequestDao> referrals) {
        this.rights = rights;
        this.programs = programs;
        this.referrals = referrals;
    }

    /**
     * Checks that the user works with referrals at all, before anything is looked up.
     *
     * @param level {@link SecurityInfoManager#READ} or {@link SecurityInfoManager#WRITE}
     * @param id    the referral that was asked for, if any
     * @param what  the page, PDF or message that was asked for, for the access log
     */
    void requireRight(LoggedInInfo user, String level, String id, String what) {
        if (!rights.hasPrivilege(user, SmartPrivileges.CON, level, null)
                && !rights.hasPrivilege(user, SmartPrivileges.EREFERRAL, level, null)) {
            EReferralAccessAudit.noRight(user, id, what, "_con/_ereferral");
            throw new SecurityException(NO_RIGHT);
        }
    }

    /** The referral with this id; an id that none can have is a bad request. */
    Optional<EReferralRequest> find(String id) {
        if (id == null || !ID.matcher(id).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        return referrals.getObject().findByFhirServiceRequestId(id);
    }

    /** Checks that the user may open the chart of the patient and read the referrals of that patient. */
    void requireRead(LoggedInInfo user, EReferralRequest referral, String what) {
        requireOpenChart(user, referral, what);
        if (!SmartPrivileges.hasEReferralReadAccess(rights, user, referral.getDemographicNo())) {
            throw noRight(user, referral, what);
        }
    }

    /** Checks that the user may open the chart of the patient and change the referrals of that patient. */
    void requireWrite(LoggedInInfo user, EReferralRequest referral, String what) {
        requireOpenChart(user, referral, what);
        if (!SmartPrivileges.hasEReferralWriteAccess(rights, user, referral.getDemographicNo())) {
            throw noRight(user, referral, what);
        }
    }

    /** @param patient the one whose referrals were asked for */
    void requireReadOfPatient(LoggedInInfo user, int patient, String what) {
        if (!mayOpenChart(user, patient)) {
            EReferralAccessAudit.chartClosed(user, null, patient, what);
            throw new SecurityException(NO_CHART);
        }
        if (!SmartPrivileges.hasEReferralReadAccess(rights, user, patient)) {
            EReferralAccessAudit.noRight(user, null, what, "_con");
            throw new SecurityException("missing required sec object (_con)");
        }
    }

    private void requireOpenChart(LoggedInInfo user, EReferralRequest referral, String what) {
        if (!mayOpenChart(user, referral.getDemographicNo())) {
            EReferralAccessAudit.chartClosed(
                    user, referral.getFhirServiceRequestId(), referral.getDemographicNo(), what);
            throw new SecurityException(NO_CHART);
        }
    }

    private boolean mayOpenChart(LoggedInInfo user, Integer patient) {
        return SmartPrivileges.hasPatientChartAccess(rights, user, patient)
                && SmartPrivileges.isInProgramDomain(programs, user.getLoggedInProviderNo(), patient);
    }

    private static SecurityException noRight(LoggedInInfo user, EReferralRequest referral, String what) {
        EReferralAccessAudit.noRight(user, referral.getFhirServiceRequestId(), what, "_con/_ereferral");
        return new SecurityException(NO_RIGHT);
    }
}
