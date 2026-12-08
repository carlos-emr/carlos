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
package io.github.carlos_emr.carlos.admin.web;

import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;

/**
 * Security gate for the Provider Role admin page.
 *
 * <p>Viewing requires either {@code _admin} or {@code _admin.userAdmin} read
 * privilege. The page uses separate parameter names for add/delete, role updates,
 * and primary-role updates, so mutation intent is detected by parameter presence
 * rather than by localized button labels. Write intents additionally require POST
 * (non-POST receives HTTP 405) and <em>write</em> privilege on one of those
 * security objects, because they change role assignments. Read-only display
 * requests are forwarded directly to the JSP.</p>
 *
 * @since 2026-04-05
 */
public class ProviderRole2Action extends ActionSupport {

    /**
     * Parameters whose presence makes {@code providerRole.jsp} write: {@code submit} (Add or
     * Delete a role), {@code buttonUpdate} (change a role) and {@code buttonSetPrimaryRole}
     * (set the primary EMR role). The JSP compares {@code submit} with the <em>localized</em>
     * button label, so this gate must not compare it with English words: {@code submit=Ajouter}
     * from a French browser adds a role just as {@code submit=Add} does (issue #3394).
     */
    static final List<String> WRITE_PARAMETERS = List.of("submit", "buttonUpdate", "buttonSetPrimaryRole");

    private final transient SecurityInfoManager securityInfoManager;

    /**
     * Creates the action with Spring-managed collaborators for Struts instantiation.
     */
    public ProviderRole2Action() {
        this(SpringUtils.getBean(SecurityInfoManager.class));
    }

    /**
     * Creates the action with explicit collaborators for dependency injection and testing.
     *
     * @param securityInfoManager SecurityInfoManager the injected collaborator
     */
    public ProviderRole2Action(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    @Override
    public String execute() throws Exception {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "r", null)
                && !securityInfoManager.hasPrivilege(loggedInInfo, "_admin.userAdmin", "r", null)) {
            throw new SecurityException("missing required sec object (_admin or _admin.userAdmin)");
        }

        boolean isWriteOperation = request.getParameter("submit") != null
                || request.getParameter("buttonUpdate") != null
                || request.getParameter("buttonSetPrimaryRole") != null;

        if (isWriteOperation) {
            if (!"POST".equalsIgnoreCase(request.getMethod())) {
                /* RFC 9110 requires a 405 to advertise the methods that would work. Only POST
                 * carries a mutation here, so the roster's own GET support is not listed.
                 *
                 * Caveat verified against Tomcat: the catch-all <error-page> in web.xml makes
                 * sendError forward to errorpage.jsp, and that reset drops headers set here —
                 * the 405 reaches the client without Allow. The header is kept because it is
                 * the correct contract and matches the sibling gates (ViewAppointmentSelfPost2Action,
                 * SessionHeartbeat2Action, AddPrevention2Action), but making it observable needs
                 * a container/filter-level fix that is out of scope for this change.
                 */
                response.setHeader("Allow", "POST");
                response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED, "POST required");
                return NONE;
            }

            /* Read rights are enough to browse the provider/role roster, but the JSP behind
             * this gate adds, updates and deletes secUserRole rows and rewrites
             * program_provider.role_id — privilege changes that a read-only administrator
             * must not be able to make on themselves. hasPrivilege("r") is satisfied by
             * r|u|w|x, so the write intents need their own write-rights check, matching
             * ProviderPrivilege2Action.
             */
            if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "w", null)
                    && !securityInfoManager.hasPrivilege(loggedInInfo, "_admin.userAdmin", "w", null)) {
                // Distinct from the read gate above: this caller does hold the sec object, so
                // naming it alone would be untrue. Paren form is kept per the message convention.
                throw new SecurityException(
                        "missing required sec object (_admin or _admin.userAdmin with write privilege)");
            }

            String targetProviderNo = request.getParameter("providerId");
            if (targetProviderNo == null || targetProviderNo.isBlank()) {
                targetProviderNo = request.getParameter("primaryRoleProvider");
            }
            if (targetProviderNo != null && !targetProviderNo.isBlank()
                    && new io.github.carlos_emr.carlos.integration.oneid.config.OneIdFeatureAvailability().isOntarioBillingRegion()
                    && SpringUtils.getBeanFactory() != null
                    && SpringUtils.getBeanFactory().containsBean("oneIdLifecycleInvalidationService")) {
                io.github.carlos_emr.carlos.integration.oneid.service.OneIdLifecycleInvalidationService oneIdLifecycle =
                        SpringUtils.getBean(
                                io.github.carlos_emr.carlos.integration.oneid.service.OneIdLifecycleInvalidationService.class);
                if (oneIdLifecycle != null) {
                    oneIdLifecycle.onProviderOrRoleChanged(
                            targetProviderNo,
                            loggedInInfo != null ? loggedInInfo.getLoggedInProviderNo() : null,
                            request.getRemoteAddr());
                }
            }
        }

        return SUCCESS;
    }
}
