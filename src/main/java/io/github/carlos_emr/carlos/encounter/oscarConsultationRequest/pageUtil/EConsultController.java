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
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.integration.launch.dto.ContextualLaunchRequest;
import io.github.carlos_emr.carlos.integration.launch.dto.ContextualLaunchResult;
import io.github.carlos_emr.carlos.integration.launch.dto.ContextualLaunchTarget;
import io.github.carlos_emr.carlos.integration.launch.service.ContextualLaunchService;
import io.github.carlos_emr.carlos.integration.oneid.session.OneIdReturnDestination;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.integration.smart.config.SmartPrivileges;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.OptionalBean;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.util.UUID;

/**
 * Opens the OTNhub eConsult of OntarioMD for one patient, through ONE ID and the context service of Ontario Health
 * ({@link ContextualLaunchService}).
 *
 * <p>The user needs the right for consultations or for eReferrals, the chart of the patient, and a program that the
 * patient is in. The window leaves CARLOS only for an address that the launch service has checked.</p>
 *
 * @since 2026-12-21
 */
@Controller
@RequiresPrivilege({SmartPrivileges.CON, SmartPrivileges.EREFERRAL})
public class EConsultController {
    /** The page that names the patient, and tells the window what it must note for ONE ID. */
    private static final String PAGE = "launch/econsultResume";
    /** The status of the page when the window is back from ONE ID and nothing has been launched yet. */
    private static final String STATUS_CONTINUE = "CONTINUE";

    private final SecurityInfoManager securityInfoManager;
    private final SmartFeatureAvailability availability;
    private final ObjectProvider<ContextualLaunchService> contextualLaunchService;
    private final CaseManagementManager caseManagementManager;
    private final DemographicDao demographicDao;

    public EConsultController(
            SecurityInfoManager securityInfoManager,
            SmartFeatureAvailability availability,
            ObjectProvider<ContextualLaunchService> contextualLaunchService,
            CaseManagementManager caseManagementManager,
            DemographicDao demographicDao) {
        this.securityInfoManager = securityInfoManager;
        this.availability = availability;
        this.contextualLaunchService = contextualLaunchService;
        this.caseManagementManager = caseManagementManager;
        this.demographicDao = demographicDao;
    }

    /** Opens eConsult, or shows the page that says what is needed first. */
    @GetMapping(path = "/econsult", params = "!resumed")
    @SuppressFBWarnings(value = "UNVALIDATED_REDIRECT",
            justification = "Redirects strictly to validated HTTPS OTNhub URL from ContextualLaunchService")
    public String launch(@RequestParam(required = false) String demographicNo,
            @RequestParam(required = false) String encounterId, @RequestParam(required = false) String serviceRequestId,
            LoggedInInfo user, Model model, HttpServletRequest request, HttpServletResponse response) throws IOException {
        keepPrivate(response);
        int patient = patient(demographicNo, user);
        ContextualLaunchResult result = launchService().prepareLaunch(request, user, new ContextualLaunchRequest(
                ContextualLaunchTarget.OTNHUB_ECONSULT, patient, encounterId, serviceRequestId, null,
                UUID.randomUUID().toString()));

        switch (result.status()) {
            case READY -> {
                response.sendRedirect(result.launchUrl());
                return null;
            }
            case STEP_UP_REQUIRED -> model.addAttribute("econsultStepUpDestination",
                    (result.returnDestination() != null ? result.returnDestination() : OneIdReturnDestination.ECONSULT_RESUME)
                            .name());
            case AUTHORITY_PENDING -> {
                // Not a redirect: the window must note its patient before it leaves.
            }
            case DENIED -> throw new ResponseStatusException(HttpStatus.FORBIDDEN);
            case DISABLED -> throw new ResponseStatusException(HttpStatus.NOT_FOUND);
            default -> {
                if (!result.isExplainedToUser()) {
                    throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
                }
                // The user must learn why eConsult did not open and what to do (CM08.01, CM08.02).
                model.addAttribute("econsultErrorCategory", result.errorCategory());
                model.addAttribute("econsultMissingItems", result.missingItems());
            }
        }
        return page(result.status().name(), patient, encounterId, serviceRequestId, model, request, response);
    }

    /**
     * Says whose eConsult opens, when the window has been away at ONE ID. The launch is prepared only when the user goes
     * on. While the page waits, another window can put its own patient into the context service, and a launch that was
     * prepared earlier would show that one.
     */
    @GetMapping("/econsultContinue")
    public String confirm(@RequestParam(required = false) String demographicNo,
            @RequestParam(required = false) String encounterId, @RequestParam(required = false) String serviceRequestId,
            LoggedInInfo user, Model model, HttpServletRequest request, HttpServletResponse response) {
        keepPrivate(response);
        int patient = patient(demographicNo, user);
        if (!launchService().isEnabled()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return page(STATUS_CONTINUE, patient, encounterId, serviceRequestId, model, request, response);
    }

    private static void keepPrivate(HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("Referrer-Policy", "no-referrer");
    }

    private int patient(String demographicNo, LoggedInInfo user) {
        if (!availability.isOntarioBillingRegion()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        String digits = demographicNo == null ? "" : demographicNo.trim();
        int patient = digits.matches("[0-9]{1,9}") ? Integer.parseInt(digits) : 0;
        if (patient == 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        if (!SmartPrivileges.hasPatientChartAccess(securityInfoManager, user, patient)
                || !SmartPrivileges.hasEReferralReadAccess(securityInfoManager, user, patient)
                || !SmartPrivileges.isInProgramDomain(caseManagementManager, user.getLoggedInProviderNo(), patient)) {
            throw new SecurityException("missing required sec object (_demographic/_con)");
        }
        return patient;
    }

    private ContextualLaunchService launchService() {
        ContextualLaunchService service = OptionalBean.orNull(contextualLaunchService);
        if (service == null) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
        }
        return service;
    }

    private String page(String status, int patientNo, String encounterId, String serviceRequestId, Model model,
            HttpServletRequest request, HttpServletResponse response) {
        response.setHeader("X-Frame-Options", "DENY");
        Demographic patient = demographicDao.getDemographicById(patientNo);
        model.addAttribute("econsultPatientName", patient == null ? "" : patient.getFormattedName());
        model.addAttribute("econsultDemographicNo", patientNo);
        model.addAttribute("econsultEncounterId", encounterId);
        model.addAttribute("econsultServiceRequestId", serviceRequestId);
        model.addAttribute("econsultResumeLocale", LocaleUtils.resolveBundleLocale(request));
        model.addAttribute("econsultResumeStatus", status);
        return PAGE;
    }
}
