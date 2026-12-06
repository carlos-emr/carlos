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
import java.util.Objects;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator;
import io.github.carlos_emr.carlos.daos.security.SecuserroleDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.model.security.Secuserrole;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;

/**
 * Security gate for the Provider Role admin page.
 *
 * <p>Opening the page and filtering its list need {@code _admin} or {@code _admin.userAdmin}
 * read privilege. Any request carrying one of {@link #WRITE_PARAMETERS} must be a POST (405
 * otherwise), requires write privilege on one of those objects, and is validated server-side
 * through {@link UserAdminTargetValidator} so delegated and site-scoped administrators cannot
 * administer out-of-scope or privileged accounts, assign restricted roles, or tamper with a
 * {@code roleId} belonging to another provider.</p>
 *
 * @since 2026-04-05
 */
public class ProviderRole2Action extends ActionSupport {

    /** The target selected by one validated write control on the role form. */
    public record RoleChange(String providerNo, String role, Integer assignmentId) { }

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
        boolean writes = WRITE_PARAMETERS.stream().anyMatch(name -> request.getParameter(name) != null);
        if (!writes) {
            return SUCCESS;
        }

        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED, "POST required");
            return NONE;
        }

        // Assigning or removing a role changes what that provider may do, so it needs the write
        // right that Provider Privilege already requires for the same objects; read only lists.
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "w", null)
                && !securityInfoManager.hasPrivilege(loggedInInfo, "_admin.userAdmin", "w", null)) {
            throw new SecurityException("missing required sec object (_admin or _admin.userAdmin)");
        }

        if (WRITE_PARAMETERS.stream().filter(name -> request.getParameter(name) != null).count() != 1) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Choose one role change.");
            return NONE;
        }

        boolean isPrimaryRole = request.getParameter("buttonSetPrimaryRole") != null;
        String targetProviderNo = isPrimaryRole
                ? request.getParameter("primaryRoleProvider")
                : request.getParameter("providerId");
        String targetRoleName = isPrimaryRole
                ? request.getParameter("primaryRoleRole")
                : request.getParameter("roleNew");

        if (!targetValidator.mayAdministerProvider(loggedInInfo, targetProviderNo)) {
            throw new SecurityException(UserAdminTargetValidator.OUT_OF_SCOPE);
        }

        if (isPrimaryRole) {
            if (!targetValidator.mayAssignRole(loggedInInfo, targetRoleName)) {
                throw new SecurityException(UserAdminTargetValidator.OUT_OF_SCOPE);
            }
        } else if (targetRoleName != null && !"-".equals(targetRoleName)
                && !targetValidator.mayAssignRole(loggedInInfo, targetRoleName)) {
            throw new SecurityException(UserAdminTargetValidator.OUT_OF_SCOPE);
        }

        Integer assignmentId = null;
        if (!isPrimaryRole) {
            String roleIdParam = request.getParameter("roleId");
            if (roleIdParam != null && !roleIdParam.isBlank()) {
                String trimmedRoleId = roleIdParam.trim();
                if (!trimmedRoleId.matches("\\d{1,10}")) {
                    response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid roleId");
                    return NONE;
                }
                try {
                    assignmentId = Integer.valueOf(trimmedRoleId);
                } catch (NumberFormatException outsideIntegerRange) {
                    response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid roleId");
                    return NONE;
                }
                Secuserrole existing = secuserroleDao.findById(assignmentId);
                if (existing == null || !Objects.equals(existing.getProviderNo(), targetProviderNo)) {
                    response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Role does not belong to target provider");
                    return NONE;
                }
                if (existing.getRoleName() != null
                        && !targetValidator.mayAssignRole(loggedInInfo, existing.getRoleName())) {
                    throw new SecurityException(UserAdminTargetValidator.OUT_OF_SCOPE);
                }
            }
        }

        request.setAttribute("clinicRoleChange", new RoleChange(targetProviderNo, targetRoleName, assignmentId));
        return SUCCESS;
    }
}
