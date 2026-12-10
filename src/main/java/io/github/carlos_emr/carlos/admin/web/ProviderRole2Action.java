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
import java.util.Locale;
import java.util.Objects;
import java.util.ResourceBundle;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator;
import io.github.carlos_emr.carlos.daos.security.SecuserroleDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.model.security.Secuserrole;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import org.apache.commons.lang3.StringUtils;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Security gate for the Provider Role admin page.
 *
 * <p>Opening the page and filtering its list need {@code _admin} or {@code _admin.userAdmin}
 * read privilege. The page uses separate parameter names for add/delete, role updates and
 * primary-role updates, so mutation intent is detected by parameter presence rather than by
 * localized button labels. Any request carrying one of {@link #WRITE_PARAMETERS} must be a POST
 * (405 otherwise), requires <em>write</em> privilege on one of those objects, must declare exactly
 * one non-blank mutation intent (mixed intents return 400), and is validated server-side
 * through {@link UserAdminTargetValidator} so delegated and site-scoped administrators cannot
 * administer out-of-scope or privileged accounts, assign restricted roles, or tamper with a
 * {@code roleId} belonging to another provider.</p>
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
    private final transient UserAdminTargetValidator targetValidator;
    private final transient SecuserroleDao secuserroleDao;

    /**
     * Creates the action with Spring-managed collaborators for Struts instantiation.
     */
    public ProviderRole2Action() {
        this(SpringUtils.getBean(SecurityInfoManager.class),
                SpringUtils.getBean(UserAdminTargetValidator.class), SpringUtils.getBean(SecuserroleDao.class));
    }

    /**
     * @deprecated Supply the target validator and role DAO as well when constructing the action explicitly.
     */
    @Deprecated(since = "2026.08", forRemoval = false)
    public ProviderRole2Action(SecurityInfoManager securityInfoManager) {
        this(securityInfoManager, SpringUtils.getBean(UserAdminTargetValidator.class),
                SpringUtils.getBean(SecuserroleDao.class));
    }

    /**
     * Creates the action with explicit collaborators for dependency injection and testing.
     *
     * @param securityInfoManager SecurityInfoManager the privilege checker
     * @param targetValidator     UserAdminTargetValidator target-scope and assignable-role validator
     * @param secuserroleDao      SecuserroleDao role-assignment lookup for {@code roleId} ownership binding
     */
    public ProviderRole2Action(SecurityInfoManager securityInfoManager,
                               UserAdminTargetValidator targetValidator,
                               SecuserroleDao secuserroleDao) {
        this.securityInfoManager = securityInfoManager;
        this.targetValidator = targetValidator;
        this.secuserroleDao = secuserroleDao;
    }

    // FindSecBugs IMPROPER_UNICODE: the only case fold is the ASCII HTTP method name ("POST"), compared after the privilege check; not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "the only case fold is the ASCII HTTP method name, compared after the privilege check; not a security or authorization decision")
    @Override
    public String execute() throws Exception {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "r", null)
                && !securityInfoManager.hasPrivilege(loggedInInfo, "_admin.userAdmin", "r", null)) {
            throw new SecurityException("missing required sec object (_admin or _admin.userAdmin)");
        }

        // Any value counts, an empty one included: the JSP decides what to write, not this gate.
        long presentWriteParams = WRITE_PARAMETERS.stream()
                .filter(name -> request.getParameter(name) != null)
                .count();
        if (presentWriteParams == 0) {
            return SUCCESS;
        }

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

        // Reject mixed mutation intents (e.g., blank buttonSetPrimaryRole= paired with buttonUpdate/submit)
        // so a single request cannot trigger an unvalidated branch in providerRole.jsp.
        if (presentWriteParams > 1) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Multiple role mutation actions are not permitted");
            return NONE;
        }

        String rawPrimary = request.getParameter("buttonSetPrimaryRole");
        String rawUpdate = request.getParameter("buttonUpdate");
        String rawSubmit = request.getParameter("submit");

        boolean isPrimaryRole = StringUtils.isNotBlank(rawPrimary);
        boolean isUpdate = StringUtils.isNotBlank(rawUpdate);
        boolean isSubmit = StringUtils.isNotBlank(rawSubmit);
        if (!isPrimaryRole && !isUpdate && !isSubmit) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Empty role mutation action");
            return NONE;
        }

        if (isPrimaryRole) {
            String targetProviderNo = request.getParameter("primaryRoleProvider");
            String targetRoleName = request.getParameter("primaryRoleRole");
            if (!targetValidator.mayAdministerProvider(loggedInInfo, targetProviderNo)
                    || !targetValidator.mayAssignRole(loggedInInfo, targetRoleName)) {
                throw new SecurityException(UserAdminTargetValidator.OUT_OF_SCOPE);
            }
            notifyOneIdLifecycle(request, loggedInInfo, targetProviderNo);
            return SUCCESS;
        }

        String targetProviderNo = request.getParameter("providerId");
        String targetRoleName = request.getParameter("roleNew");
        if (!targetValidator.mayAdministerProvider(loggedInInfo, targetProviderNo)) {
            throw new SecurityException(UserAdminTargetValidator.OUT_OF_SCOPE);
        }

        if (StringUtils.isNotBlank(targetRoleName) && !"-".equals(targetRoleName)
                && !targetValidator.mayAssignRole(loggedInInfo, targetRoleName)) {
            throw new SecurityException(UserAdminTargetValidator.OUT_OF_SCOPE);
        }

        Locale locale = request.getLocale() != null ? request.getLocale() : Locale.getDefault();
        ResourceBundle bundle = ResourceBundle.getBundle("oscarResources", locale);
        String deleteLabel = bundle.getString("global.btnDelete");
        boolean isDeleteSubmit = isSubmit && ("Delete".equals(rawSubmit) || deleteLabel.equals(rawSubmit));
        boolean isAddSubmit = isSubmit && !isDeleteSubmit
                && ("Add".equals(rawSubmit) || bundle.getString("global.btnAdd").equals(rawSubmit));
        boolean roleIdRequired = isUpdate || isDeleteSubmit;

        // Every row of the page posts its own roleId, but Add only creates a new assignment and never
        // reads it: the row only says where the button sat. Checking it on Add refused a delegated
        // administrator who added an assignable role from a row holding a role above their ceiling.
        // Update and Delete still check it here, and ProviderRoleUpdateService checks it again under
        // the row lock; any other submit carrying a roleId is checked as before.
        String roleIdParam = request.getParameter("roleId");
        if (roleIdRequired || (!isAddSubmit && StringUtils.isNotBlank(roleIdParam))) {
            Integer parsedRoleId = parsePositiveInteger(roleIdParam);
            if (parsedRoleId == null) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid roleId");
                return NONE;
            }
            Secuserrole existing = secuserroleDao.findById(parsedRoleId);
            if (existing == null || !Objects.equals(existing.getProviderNo(), targetProviderNo)) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Role does not belong to target provider");
                return NONE;
            }
            if (existing.getRoleName() != null
                    && !targetValidator.mayManageExistingRole(loggedInInfo, existing.getRoleName())) {
                throw new SecurityException(UserAdminTargetValidator.OUT_OF_SCOPE);
            }
        }

        notifyOneIdLifecycle(request, loggedInInfo, targetProviderNo);
        return SUCCESS;
    }

    /**
     * Tells ONE ID that the target provider's roles are changing, once the request has passed
     * every check above. Only Ontario billing regions with the lifecycle service wired take part.
     */
    private static void notifyOneIdLifecycle(HttpServletRequest request, LoggedInInfo loggedInInfo,
                                             String targetProviderNo) {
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

    private static Integer parsePositiveInteger(String raw) {
        if (StringUtils.isBlank(raw)) {
            return null;
        }
        String trimmed = raw.trim();
        for (int i = 0; i < trimmed.length(); i++) {
            char c = trimmed.charAt(i);
            if (c < '0' || c > '9') {
                return null;
            }
        }
        try {
            int value = Integer.parseInt(trimmed);
            return value > 0 ? value : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
