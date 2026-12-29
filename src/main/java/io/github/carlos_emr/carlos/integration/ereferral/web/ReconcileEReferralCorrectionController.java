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

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralWorkflowService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestDao;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralDirectMessagingService;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.integration.smart.config.SmartPrivileges;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuditService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.RedirectValidationUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * {@code POST /ereferral/reconcileCorrection}: records what a clinician decided about a waiting correction of a
 * referral, either to accept it or to keep the present values ({@code _con w}).
 *
 * <p>New corrections await a local decision. Older records carry a versioned review that
 * the workflow service reconciles with the partner.</p>
 *
 * @since 2026-12-21
 */
@PageController
public class ReconcileEReferralCorrectionController extends PageSupport {

    private static final long serialVersionUID = 1L;

    private final CaseManagementManager caseManagementManager;
    private final transient SecurityInfoManager securityInfoManager;
    private final transient SmartFeatureAvailability availability;
    private final ObjectProvider<EReferralRequestDao> requestDao;
    private final ObjectProvider<SmartAuditService> auditService;
    private final ObjectProvider<EReferralDirectMessagingService> messagingService;

    private final ObjectProvider<EReferralWorkflowService> workflowService;

    @FormField
    private String serviceRequestId;
    @FormField
    private String correctionVersion;
    @FormField
    private String decision;
    @FormField
    private String correctionReceived;
    @FormField
    private String contentApplied;

    public ReconcileEReferralCorrectionController(
            SecurityInfoManager securityInfoManager,
            SmartFeatureAvailability availability,
            ObjectProvider<EReferralRequestDao> requestDao,
            ObjectProvider<EReferralDirectMessagingService> messagingService,
            ObjectProvider<SmartAuditService> auditService,
            ObjectProvider<EReferralWorkflowService> workflowService,
            CaseManagementManager caseManagementManager) {
        this.securityInfoManager = Objects.requireNonNull(securityInfoManager, "securityInfoManager");
        this.availability = Objects.requireNonNull(availability, "availability");
        this.requestDao = Objects.requireNonNull(requestDao, "requestDao");
        this.messagingService = Objects.requireNonNull(messagingService, "messagingService");
        this.auditService = Objects.requireNonNull(auditService, "auditService");
        this.workflowService = Objects.requireNonNull(workflowService, "workflowService");
        this.caseManagementManager = caseManagementManager;
    }

    public void setServiceRequestId(String serviceRequestId) {
        this.serviceRequestId = serviceRequestId;
    }

    /** Digest of a correction saved in the earlier workflow, before separate pending content. */
    public void setCorrectionVersion(String correctionVersion) {
        this.correctionVersion = correctionVersion;
    }

    /** {@code accept} or {@code keep}. */
    public void setDecision(String decision) {
        this.decision = decision;
    }

    /** When the correction the clinician saw arrived, so that a newer one is not decided on unseen. */
    public void setCorrectionReceived(String correctionReceived) {
        this.correctionReceived = correctionReceived;
    }

    /**
     * The time CARLOS keeps with the values the clinician saw as the present ones (the last update of the partner that
     * was applied), so that a later update is not overwritten unseen. Blank for a referral that does not know it.
     */
    public void setContentApplied(String contentApplied) {
        this.contentApplied = contentApplied;
    }

    @RequestMapping(path = "/ereferral/reconcileCorrection", method = {RequestMethod.GET, RequestMethod.POST})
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
        boolean legacy = decision == null && correctionReceived == null && contentApplied == null;
        boolean accept = "accept".equals(decision);
        LocalDateTime received = parseTime(correctionReceived);
        boolean contentTimeKnown = contentApplied != null && !contentApplied.isBlank();
        LocalDateTime contentTime = contentTimeKnown ? parseTime(contentApplied) : null;
        if (!legacy && (correctionVersion != null || received == null || contentTimeKnown && contentTime == null
                || !accept && !"keep".equals(decision))) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }

        Optional<EReferralRequest> foundOpt = requestDao.getObject().findByFhirServiceRequestId(serviceRequestId);
        if (foundOpt.isEmpty()) {
            response.sendError(HttpServletResponse.SC_CONFLICT);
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
            response.sendError(HttpServletResponse.SC_CONFLICT);
            return NONE;
        }

        if (legacy) {
            if (!workflowService.getObject().reconcileCorrection(entity, loggedInInfo.getLoggedInProviderNo(), correctionVersion)) {
                response.sendError(HttpServletResponse.SC_CONFLICT);
                return NONE;
            }
            redirectToDetail(request, response, serviceRequestId);
            return NONE;
        }
        if (!messagingService.getObject().decideOnCorrection(
                serviceRequestId, received, contentTime, accept, loggedInInfo.getLoggedInProviderNo())) {
            response.sendError(HttpServletResponse.SC_CONFLICT);
            return NONE;
        }

        auditService.getObject().record(
                loggedInInfo.getLoggedInProviderNo(), entity.getDemographicNo(),
                accept ? "EREFERRAL_DATA_CORRECTION_ACCEPTED" : "EREFERRAL_DATA_CORRECTION_DECLINED", "RMS_SOURCE", null,
                "SUCCESS", UUID.randomUUID().toString(), null);

        redirectToDetail(request, response, serviceRequestId);
        return NONE;
    }

    private static LocalDateTime parseTime(String text) {
        if (text == null) {
            return null;
        }
        try {
            return LocalDateTime.parse(text);
        } catch (DateTimeParseException notATime) {
            return null;
        }
    }

    @SuppressFBWarnings(value = "UNVALIDATED_REDIRECT",
            justification = "Same-application context-relative redirect validated by RedirectValidationUtils with URL-encoded regex-validated serviceRequestId")
    private static void redirectToDetail(
            HttpServletRequest request, HttpServletResponse response, String srId) throws IOException {
        String ctx = request.getContextPath() != null ? request.getContextPath() : "";
        String encoded = URLEncoder.encode(srId, StandardCharsets.UTF_8);
        String target = ctx + "/ereferral/viewDetail?serviceRequestId=" + encoded;
        if (!RedirectValidationUtils.isValidRelativeRedirect(target)) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return;
        }
        response.setStatus(HttpServletResponse.SC_SEE_OTHER);
        response.setHeader("Location", target);
    }
}
