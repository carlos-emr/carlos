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
package io.github.carlos_emr.carlos.chartspace;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/**
 * Request checks shared by every ChartSpace address that shows a patient, in a
 * fixed order that is part of the security contract:
 *
 * <ol>
 *   <li>{@code demographicNo} must parse (see {@link ChartSpaceParams}), else 400;</li>
 *   <li>{@code _eChart} read must be granted for that patient, else
 *       {@link SecurityException};</li>
 *   <li>{@code _demographic} read must be granted for that patient, else
 *       {@link SecurityException}: the page header shows the patient's name and age;</li>
 *   <li>{@link SecurityInfoManager#isAllowedAccessToPatientRecord} must allow the
 *       record (locked or restricted records), else {@link SecurityException};</li>
 *   <li>unless {@code program_domain.show_echart=true}, the patient must be in the
 *       provider's program domain or referred into it, else
 *       {@link SecurityException}.</li>
 * </ol>
 *
 * <p>The last check reproduces the eChart entry policy of
 * {@code EctIncomingEncounterController}: the restriction is on by default and only
 * the literal {@code "true"} disables it. Unlike the eChart, which forwards to
 * {@code domain-error.jsp}, ChartSpace throws {@link SecurityException} (the
 * decision is the same, only the failure surface differs).</p>
 *
 * <p>That exemption opens the chart, not its notes: a read that returns encounter-note text also
 * calls {@link #requireNotesInProgramDomain}, which the property never switches off, as the legacy
 * note list's checks are not.</p>
 *
 * <p>Nothing before the privilege check touches data, and the 400 path never reaches
 * {@link SecurityInfoManager} or {@link CaseManagementManager}. Block-specific privileges
 * (for example {@code _allergy}) are checked by each block's loader, not here.</p>
 *
 * @since 2026-10-08
 */
@Component
public class ChartSpaceRequestValidator {

    private final SecurityInfoManager securityInfoManager;
    private final CaseManagementManager caseManagementManager;

    /**
     * @param securityInfoManager privilege and patient-record access checker
     * @param caseManagementManager program-domain checker
     */
    @Autowired
    public ChartSpaceRequestValidator(SecurityInfoManager securityInfoManager,
                                      CaseManagementManager caseManagementManager) {
        this.securityInfoManager = securityInfoManager;
        this.caseManagementManager = caseManagementManager;
    }

    /**
     * A request that passed every check.
     *
     * @param loggedInInfo the authenticated user
     * @param demographicNo the validated patient id
     */
    public record Validated(LoggedInInfo loggedInInfo, int demographicNo) {
    }

    /**
     * Runs the checks.
     *
     * @param user the signed-in user
     * @param demographicNo the patient that the request names, as it was sent
     * @return the validated request
     * @throws ResponseStatusException 400 if the request names no patient, or none that can be one
     * @throws SecurityException if {@code _eChart r} or {@code _demographic r} is missing, the record is not
     *         accessible, or the patient is outside the provider's program domain
     */
    public Validated validate(LoggedInInfo user, String demographicNo) {
        int patient = ChartSpaceParams.parseDemographicNo(demographicNo)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST));

        if (!securityInfoManager.hasPrivilege(user, "_eChart", "r", String.valueOf(patient))) {
            throw new SecurityException("missing required sec object (_eChart)");
        }

        if (!securityInfoManager.hasPrivilege(user, "_demographic", "r", String.valueOf(patient))) {
            throw new SecurityException("missing required sec object (_demographic)");
        }

        if (!securityInfoManager.isAllowedAccessToPatientRecord(user, patient)) {
            throw new SecurityException("patient record access denied");
        }

        // Same policy as EctIncomingEncounterController: active unless explicitly set to "true".
        Validated validated = new Validated(user, patient);
        if (!"true".equals(CarlosProperties.getInstance().getProperty("program_domain.show_echart", "false"))) {
            requireNotesInProgramDomain(validated);
        }
        return validated;
    }

    /**
     * The program-domain check the legacy readers of encounter-note text make whatever
     * {@code program_domain.show_echart} says ({@code CaseManagementViewController.viewNotesOpt},
     * {@code view} and {@code viewNote}): that property lets the chart open, never the notes. A
     * ChartSpace read that returns note text calls this after {@link #validate}.
     *
     * @param validated a request that passed the other checks
     * @throws SecurityException if the patient is neither in the provider's program domain nor
     *         referred into it
     */
    public void requireNotesInProgramDomain(Validated validated) {
        String providerNo = validated.loggedInInfo().getLoggedInProviderNo();
        String demographic = String.valueOf(validated.demographicNo());
        if (!caseManagementManager.isClientInProgramDomain(providerNo, demographic)) {
            throw new SecurityException("patient outside program domain");
        }
    }
}
