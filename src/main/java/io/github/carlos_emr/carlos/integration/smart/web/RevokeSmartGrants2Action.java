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
import io.github.carlos_emr.carlos.integration.smart.config.SmartPrivileges;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuditService;
import io.github.carlos_emr.carlos.integration.smart.service.SmartGrantRevocationCollaborator;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.RedirectValidationUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Objects;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.apache.struts2.interceptor.parameter.StrutsParameter;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * {@code POST /admin/smart/revokeGrants}: POST-only admin mutator revoking active SMART-on-FHIR
 * tokens and unconsumed launches by client, provider, or across the clinic ({@code _admin.smart w}).
 *
 * @since 2026-12-21
 */
public class RevokeSmartGrants2Action extends ActionSupport {

    private static final long serialVersionUID = 1L;

    private final transient SecurityInfoManager securityInfoManager;
    private final transient SmartGrantRevocationCollaborator revocationCollaborator;
    private transient SmartAuditService auditService;

    private String targetProviderNo;
    private String targetClientId;

    public RevokeSmartGrants2Action(
            SecurityInfoManager securityInfoManager,
            SmartGrantRevocationCollaborator revocationCollaborator) {
        this.securityInfoManager = Objects.requireNonNull(securityInfoManager, "securityInfoManager");
        this.revocationCollaborator = Objects.requireNonNull(revocationCollaborator, "revocationCollaborator");
        this.auditService = resolveOptionalBean(SmartAuditService.class);
    }

    /** Injects optional {@link SmartAuditService} for PHIPA administrative revocation auditing. */
    @Autowired(required = false)
    public void setAuditService(SmartAuditService auditService) {
        this.auditService = auditService;
    }

    private static <T> T resolveOptionalBean(Class<T> type) {
        try {
            return SpringUtils.getBean(type);
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    @StrutsParameter
    public void setTargetProviderNo(String targetProviderNo) {
        this.targetProviderNo = targetProviderNo;
    }

    @StrutsParameter
    public void setTargetClientId(String targetClientId) {
        this.targetClientId = targetClientId;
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

        String actor = loggedInInfo != null ? loggedInInfo.getLoggedInProviderNo() : null;
        if (targetClientId != null && !targetClientId.isBlank()) {
            String trimmedClient = targetClientId.trim();
            revocationCollaborator.revokeByClientId(trimmedClient, "ADMIN_SMART_CLIENT_REVOKE");
            recordAudit(actor, "ADMIN_SMART_CLIENT_REVOKE", trimmedClient);
        } else if (targetProviderNo != null && !targetProviderNo.isBlank()) {
            revocationCollaborator.revokeByProviderNo(targetProviderNo.trim(), "ADMIN_SMART_REVOKE");
            recordAudit(actor, "ADMIN_SMART_REVOKE", null);
        } else {
            revocationCollaborator.revokeAll("ADMIN_SMART_REVOKE_ALL");
            recordAudit(actor, "ADMIN_SMART_REVOKE_ALL", null);
        }

        redirectToClients(request, response);
        return NONE;
    }

    private void recordAudit(String actorProviderNo, String operation, String clientId) {
        if (auditService != null) {
            auditService.record(actorProviderNo, null, operation, "ADMIN", clientId, "SUCCESS", null, null);
        }
    }

    @SuppressFBWarnings(value = "UNVALIDATED_REDIRECT",
            justification = "Same-application context-relative redirect to fixed SMART admin clients route validated by RedirectValidationUtils")
    private static void redirectToClients(HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        String ctx = request.getContextPath() != null ? request.getContextPath() : "";
        String target = ctx + "/admin/smart/viewClients?revoked=1";
        if (!RedirectValidationUtils.isValidRelativeRedirect(target)) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return;
        }
        response.setStatus(HttpServletResponse.SC_SEE_OTHER);
        response.setHeader("Location", target);
    }
}
