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
package io.github.carlos_emr.carlos.integration.smart.web;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.integration.smart.config.SmartPrivileges;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuditService;
import io.github.carlos_emr.carlos.integration.smart.service.SmartGrantRevocationCollaborator;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.RedirectValidationUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Objects;
import org.apache.commons.lang3.StringUtils;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.apache.struts2.interceptor.parameter.StrutsParameter;

/**
 * {@code POST /admin/smart/revokeGrants}: POST-only admin mutator revoking active SMART-on-FHIR
 * tokens by provider or all ONE ID-backed grants ({@code _admin.smart w}).
 *
 * @since 2026-12-21
 */
public class RevokeSmartGrants2Action extends ActionSupport {

    private static final long serialVersionUID = 1L;

    /** Length of the column {@code contentId} of the log. */
    private static final int MAX_LOGGED_TARGET = 80;

    private final transient SecurityInfoManager securityInfoManager;
    private final transient SmartFeatureAvailability availability;
    private final transient SmartGrantRevocationCollaborator revocationCollaborator;
    private final transient SmartAuditService auditService;

    private String targetClientId;
    private String targetProviderNo;

    public RevokeSmartGrants2Action(
            SecurityInfoManager securityInfoManager,
            SmartFeatureAvailability availability,
            SmartGrantRevocationCollaborator revocationCollaborator,
            SmartAuditService auditService) {
        this.securityInfoManager = Objects.requireNonNull(securityInfoManager, "securityInfoManager");
        this.availability = Objects.requireNonNull(availability, "availability");
        this.revocationCollaborator = Objects.requireNonNull(revocationCollaborator, "revocationCollaborator");
        this.auditService = Objects.requireNonNull(auditService, "auditService");
    }

    @StrutsParameter
    public void setTargetClientId(String targetClientId) {
        this.targetClientId = targetClientId;
    }

    @StrutsParameter
    public void setTargetProviderNo(String targetProviderNo) {
        this.targetProviderNo = targetProviderNo;
    }

    @Override
    public String execute() throws IOException {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, SmartPrivileges.SMART_ADMIN, "w", null)) {
            throw new SecurityException("missing required sec object (" + SmartPrivileges.SMART_ADMIN + ")");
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

        int revoked;
        String operation;
        String target;
        if (targetClientId != null) {
            // Also when it is empty: a request for one application must never end the access of all.
            revoked = revocationCollaborator.revokeByClientId(targetClientId, "ADMIN_SMART_REVOKE");
            operation = "SMART_CLIENT_GRANTS_REVOKED";
            target = "client " + targetClientId;
        } else if (targetProviderNo != null && !targetProviderNo.isBlank()) {
            String providerNo = targetProviderNo.trim();
            revoked = revocationCollaborator.revokeByProviderNo(providerNo, "ADMIN_SMART_REVOKE");
            operation = "SMART_PROVIDER_GRANTS_REVOKED";
            target = "provider " + providerNo;
        } else {
            revoked = revocationCollaborator.revokeAllOneIdBacked("ADMIN_SMART_REVOKE_ALL");
            operation = "SMART_ONEID_GRANTS_REVOKED";
            target = "ONE ID";
        }
        auditService.record(loggedInInfo.getLoggedInProviderNo(), null, operation,
                "ADMIN", targetClientId, "SUCCESS", null, null);
        // The audit of SMART events has no place for the target and the number, so the general log keeps them.
        LogAction.addLogSynchronous(loggedInInfo, LogConst.DELETE, LogConst.CON_SMART_GRANTS,
                StringUtils.left(target, MAX_LOGGED_TARGET), null, "revoked=" + revoked);

        redirectToClients(request, response, revoked);
        return NONE;
    }

    @SuppressFBWarnings(value = "UNVALIDATED_REDIRECT",
            justification = "Same-application context-relative redirect to fixed SMART admin clients route validated by RedirectValidationUtils")
    private static void redirectToClients(HttpServletRequest request, HttpServletResponse response, int revoked)
            throws IOException {
        String ctx = request.getContextPath() != null ? request.getContextPath() : "";
        String target = ctx + "/admin/smart/viewClients?revoked=" + revoked;
        if (!RedirectValidationUtils.isValidRelativeRedirect(target)) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return;
        }
        response.setStatus(HttpServletResponse.SC_SEE_OTHER);
        response.setHeader("Location", target);
    }
}
