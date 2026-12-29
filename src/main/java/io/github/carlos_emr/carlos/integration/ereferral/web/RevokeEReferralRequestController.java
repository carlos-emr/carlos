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

import org.springframework.beans.factory.annotation.Autowired;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestDao;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralRevocationService;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.integration.smart.config.SmartPrivileges;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.RedirectValidationUtils;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * {@code POST /ereferral/revokeRequest}: POST-only clinician mutator revoking an eReferral or
 * eConsult and executing mandatory atomic PHI erasure ({@code _con w}).
 *
 * @since 2026-12-21
 */
@PageController
public class RevokeEReferralRequestController extends PageSupport {

    private static final long serialVersionUID = 1L;

    private transient CaseManagementManager caseManagementManager;
    private final transient SecurityInfoManager securityInfoManager;
    private final transient SmartFeatureAvailability availability;
    private final transient EReferralRequestDao requestDao;
    private final transient EReferralRevocationService revocationService;

    @FormField
    private String serviceRequestId;

    public RevokeEReferralRequestController(
            SecurityInfoManager securityInfoManager,
            SmartFeatureAvailability availability,
            EReferralRequestDao requestDao,
            EReferralRevocationService revocationService) {
        this.securityInfoManager = Objects.requireNonNull(securityInfoManager, "securityInfoManager");
        this.availability = Objects.requireNonNull(availability, "availability");
        this.requestDao = Objects.requireNonNull(requestDao, "requestDao");
        this.revocationService = Objects.requireNonNull(revocationService, "revocationService");
    }

    public void setServiceRequestId(String serviceRequestId) {
        this.serviceRequestId = serviceRequestId;
    }

    @RequestMapping(path = "/ereferral/revokeRequest", method = {RequestMethod.GET, RequestMethod.POST})
    public String execute() throws IOException {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        boolean hasGlobalWrite = securityInfoManager.hasPrivilege(loggedInInfo, SmartPrivileges.CON, SecurityInfoManager.WRITE, null)
                || securityInfoManager.hasPrivilege(loggedInInfo, SmartPrivileges.EREFERRAL, SecurityInfoManager.WRITE, null);
        if (!hasGlobalWrite) {
            throw new SecurityException("missing required sec object (_con/_ereferral)");
        }
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        if (!availability.isOntarioBillingRegion()) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }
        if (serviceRequestId == null || !serviceRequestId.matches("^[A-Za-z0-9._-]{1,128}$")) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }

        Optional<EReferralRequest> foundOpt = requestDao.findByFhirServiceRequestId(serviceRequestId);
        if (foundOpt.isEmpty()) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }
        EReferralRequest entity = foundOpt.get();
        if (!SmartPrivileges.hasPatientChartAccess(securityInfoManager, loggedInInfo, entity.getDemographicNo())
                || !SmartPrivileges.isInProgramDomain(caseManagementManager,
                        loggedInInfo.getLoggedInProviderNo(), entity.getDemographicNo())) {
            throw new SecurityException("missing required sec object (_demographic)");
        }
        if (!SmartPrivileges.hasEReferralWriteAccess(securityInfoManager, loggedInInfo, entity.getDemographicNo())) {
            throw new SecurityException("missing required sec object (_con/_ereferral)");
        }

        if (entity.isRevoked()) {
            redirect(request, response, "/ereferral/viewDetail?serviceRequestId="
                    + SafeEncode.forUriComponent(serviceRequestId));
            return NONE;
        }
        EReferralRevocationService.RevocationReceipt receipt = revocationService.revokeAndErasePhi(
                serviceRequestId, loggedInInfo.getLoggedInProviderNo(), null, UUID.randomUUID().toString(), true);

        // The details page says that the partner does not know, so that the clinician can tell them.
        if (!receipt.found()) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }
        redirect(request, response, receipt.partnerNotTold()
                ? "/ereferral/viewDetail?serviceRequestId=" + SafeEncode.forUriComponent(serviceRequestId)
                : "/ereferral/viewWorkqueue");
        return NONE;
    }

    @SuppressFBWarnings(value = "UNVALIDATED_REDIRECT",
            justification = "Same-application context-relative redirect to a fixed route, with the checked referral id as its only value, validated by RedirectValidationUtils")
    private static void redirect(HttpServletRequest request, HttpServletResponse response, String route)
            throws IOException {
        String ctx = request.getContextPath() != null ? request.getContextPath() : "";
        String target = ctx + route;
        if (!RedirectValidationUtils.isValidRelativeRedirect(target)) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return;
        }
        response.setStatus(HttpServletResponse.SC_SEE_OTHER);
        response.setHeader("Location", target);
    }

    @Autowired(required = false)
    public void setCaseManagementManager(CaseManagementManager caseManagementManager) {
        this.caseManagementManager = caseManagementManager;
    }
}
