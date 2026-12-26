/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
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
package io.github.carlos_emr.carlos.admin.web;

import java.util.ArrayList;
import java.util.Enumeration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.admin.service.ProviderPrivilegeService;
import io.github.carlos_emr.carlos.admin.service.ProviderPrivilegeService.PrivilegeGrant;
import io.github.carlos_emr.carlos.admin.service.ProviderPrivilegeService.PrivilegeWriteResult;
import io.github.carlos_emr.carlos.PMmodule.dao.SecUserRoleDao;
import io.github.carlos_emr.carlos.PMmodule.model.SecUserRole;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdLifecycleInvalidationService;
import io.github.carlos_emr.carlos.integration.smart.service.SmartGrantRevocationCollaborator;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;

/**
 * Security gate and mutation dispatcher for the Provider Privilege admin page.
 *
 * <p>Viewing requires {@code _admin w} or {@code _admin.userAdmin w}. All {@code secObjPrivilege}
 * create, update, and delete writes are POST-only (non-POST requests carrying one of
 * {@link #WRITE_PARAMETERS} receive HTTP 405), require full {@code _admin w}, and execute through
 * {@link ProviderPrivilegeService} with server-side privilege-ceiling and multisite scope checks.</p>
 *
 * @since 2026-04-05
 */
public class ProviderPrivilege2Action extends ActionSupport {

    private static final String ROLE_USER_GROUP = "roleUserGroup";

    private static final Logger LOG = MiscUtils.getLogger();

    /** Request attribute holding the HTML-safe status message rendered by {@code providerPrivilege.jsp}. */
    public static final String MESSAGE_ATTRIBUTE = "providerPrivilegeMsg";

    /**
     * Parameters whose presence indicates a write intent on {@code providerPrivilege.jsp}:
     * {@code submit} (Add or Delete a privilege row) and {@code buttonUpdate} (a row's Update).
     */
    static final List<String> WRITE_PARAMETERS = List.of("submit", "buttonUpdate");

    private final transient SecurityInfoManager securityInfoManager;
    private final transient ProviderPrivilegeService providerPrivilegeService;
    private final transient Supplier<OneIdLifecycleInvalidationService> oneIdLifecycleLookup;
    private final transient Supplier<SmartGrantRevocationCollaborator> smartRevocationLookup;
    private final transient Function<String, List<SecUserRole>> roleHolders;

    /**
     * Creates the action with Spring-managed collaborators for Struts instantiation.
     */
    public ProviderPrivilege2Action() {
        this(SpringUtils.getBean(SecurityInfoManager.class),
                SpringUtils.getBean(ProviderPrivilegeService.class));
    }

    /**
     * Creates the action with explicit collaborators for dependency injection and testing.
     * ONE ID's lifecycle service, SMART revocation collaborator, and the role table are looked up
     * only when a write is made.
     *
     * @param securityInfoManager      SecurityInfoManager the privilege checker
     * @param providerPrivilegeService ProviderPrivilegeService the secObjPrivilege mutation service
     */
    public ProviderPrivilege2Action(SecurityInfoManager securityInfoManager,
                                    ProviderPrivilegeService providerPrivilegeService) {
        this(securityInfoManager, providerPrivilegeService,
                OneIdProviderChangeInterceptor::lookupLifecycleService,
                OneIdProviderChangeInterceptor::lookupSmartRevocationCollaborator,
                roleName -> SpringUtils.getBean(SecUserRoleDao.class).getSecUserRolesByRoleName(roleName));
    }

    /**
     * Creates the action with an explicit ONE ID lifecycle lookup and role-holder lookup, for tests.
     *
     * @param securityInfoManager      SecurityInfoManager the privilege checker
     * @param providerPrivilegeService ProviderPrivilegeService the secObjPrivilege mutation service
     * @param oneIdLifecycleLookup     Supplier the ONE ID lifecycle service, answering {@code null} where ONE ID is off
     * @param roleHolders              Function the providers that hold a role, by role name
     */
    ProviderPrivilege2Action(SecurityInfoManager securityInfoManager,
                             ProviderPrivilegeService providerPrivilegeService,
                             Supplier<OneIdLifecycleInvalidationService> oneIdLifecycleLookup,
                             Function<String, List<SecUserRole>> roleHolders) {
        this(securityInfoManager, providerPrivilegeService,
                oneIdLifecycleLookup,
                OneIdProviderChangeInterceptor::lookupSmartRevocationCollaborator,
                roleHolders);
    }

    /**
     * Creates the action with explicit ONE ID, SMART revocation, and role-holder lookups, for tests.
     *
     * @param securityInfoManager      SecurityInfoManager the privilege checker
     * @param providerPrivilegeService ProviderPrivilegeService the secObjPrivilege mutation service
     * @param oneIdLifecycleLookup     Supplier the ONE ID lifecycle service, answering {@code null} where ONE ID is off
     * @param smartRevocationLookup    Supplier the SMART revocation collaborator, answering {@code null} when absent
     * @param roleHolders              Function the providers that hold a role, by role name
     */
    ProviderPrivilege2Action(SecurityInfoManager securityInfoManager,
                             ProviderPrivilegeService providerPrivilegeService,
                             Supplier<OneIdLifecycleInvalidationService> oneIdLifecycleLookup,
                             Supplier<SmartGrantRevocationCollaborator> smartRevocationLookup,
                             Function<String, List<SecUserRole>> roleHolders) {
        this.securityInfoManager = securityInfoManager;
        this.providerPrivilegeService = providerPrivilegeService;
        this.oneIdLifecycleLookup = oneIdLifecycleLookup;
        this.smartRevocationLookup = smartRevocationLookup;
        this.roleHolders = roleHolders;
    }

    @Override
    public String execute() throws Exception {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "w", null)
                && !securityInfoManager.hasPrivilege(loggedInInfo, "_admin.userAdmin", "w", null)) {
            throw new SecurityException("missing required sec object (_admin or _admin.userAdmin)");
        }

        // Any value counts, an empty one included: reject non-POST before touching any write service.
        boolean writes = WRITE_PARAMETERS.stream().anyMatch(name -> request.getParameter(name) != null);
        if (writes && !"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED, "POST required");
            return NONE;
        }

        if (writes) {
            providerPrivilegeService.requireAdminWrite(loggedInInfo);
            WriteOutcome outcome = dispatchWrite(request, loggedInInfo);
            String msg = outcome.message();
            if (msg != null && !msg.isEmpty()) {
                request.setAttribute(MESSAGE_ATTRIBUTE, msg);
            }
            notifyOneIdLifecycle(outcome.changedRoleUserGroup(), loggedInInfo, request.getRemoteAddr());
        }

        return SUCCESS;
    }

    /**
     * What a write said and, when it changed a row, the privilege-row owner it changed.
     *
     * @param message              String the status message for the page, possibly empty
     * @param changedRoleUserGroup String the {@code roleUserGroup} whose rows changed, or {@code null}
     *                             when the request named no write or the service changed nothing
     */
    private record WriteOutcome(String message, String changedRoleUserGroup) {

        static WriteOutcome of(PrivilegeWriteResult result, String roleUserGroup) {
            return new WriteOutcome(result.message(), result.changed() ? roleUserGroup : null);
        }
    }

    /**
     * Tells ONE ID, after the write has been saved, that privileges changed for the provider or role
     * the write changed, so their ONE ID grants are checked again.
     *
     * <p>A privilege row belongs to one provider, named by provider number (the page's
     * {@code roleUserGroup1}), or to a role, named by role name ({@code roleUserGroup}). Both
     * readings are sent: the value as a provider number, and every provider who holds a role of that
     * name. A value that names no linked provider changes nothing in ONE ID. Only Ontario billing
     * regions with the lifecycle service wired take part.</p>
     *
     * <p>The privilege change has already committed, so a failure here must not turn it into an
     * error page, and one provider's failure must not stop the others being told. Each failure is
     * logged by exception class name only, as {@link OneIdProviderChangeInterceptor} does.</p>
     *
     * @param roleUserGroup String the provider number or role name whose rows changed, or {@code null}
     * @param loggedInInfo  LoggedInInfo the administrator who made the change
     * @param remoteIp      String the administrator's address
     */
    private void notifyOneIdLifecycle(String roleUserGroup, LoggedInInfo loggedInInfo, String remoteIp) {
        String target = StringUtils.trimToNull(roleUserGroup);
        if (target == null) {
            return;
        }
        OneIdLifecycleInvalidationService oneIdLifecycle = null;
        try {
            oneIdLifecycle = oneIdLifecycleLookup != null ? oneIdLifecycleLookup.get() : null;
        } catch (RuntimeException failure) {
            LOG.error("Privilege change saved, but the ONE ID lifecycle service could not be found: {}",
                    failure.getClass().getName());
        }
        SmartGrantRevocationCollaborator smartRevocation = null;
        try {
            smartRevocation = smartRevocationLookup != null ? smartRevocationLookup.get() : null;
        } catch (RuntimeException failure) {
            LOG.error("Privilege change saved, but the SMART revocation collaborator could not be found: {}",
                    failure.getClass().getName());
        }
        if (oneIdLifecycle == null && smartRevocation == null) {
            return;
        }
        Set<String> providerNos = new LinkedHashSet<>();
        providerNos.add(target);
        try {
            List<SecUserRole> holders = roleHolders.apply(target);
            if (holders != null) {
                for (SecUserRole holder : holders) {
                    String holderNo = holder != null ? StringUtils.trimToNull(holder.getProviderNo()) : null;
                    if (holderNo != null) {
                        providerNos.add(holderNo);
                    }
                }
            }
        } catch (RuntimeException failure) {
            // The target itself is still told below.
            LOG.error("Privilege change saved, but the providers holding its role could not be read: {}",
                    failure.getClass().getName());
        }
        String actorProviderNo = loggedInInfo != null ? loggedInInfo.getLoggedInProviderNo() : null;
        for (String providerNo : providerNos) {
            if (smartRevocation != null) {
                try {
                    smartRevocation.revokeByProviderNo(providerNo, "PROVIDER_OR_ROLE_CHANGED");
                } catch (RuntimeException failure) {
                    LOG.error("Privilege change saved, but SMART grant revocation failed for one provider: {}",
                            failure.getClass().getName());
                }
            }
            if (oneIdLifecycle != null) {
                try {
                    oneIdLifecycle.onProviderOrRoleChanged(providerNo, actorProviderNo, remoteIp);
                } catch (RuntimeException failure) {
                    LOG.error("Privilege change saved, but ONE ID grant revocation failed for one provider: {}",
                            failure.getClass().getName());
                }
            }
        }
    }

    private WriteOutcome dispatchWrite(HttpServletRequest request, LoggedInInfo loggedInInfo) {
        Locale locale = request.getLocale() != null ? request.getLocale() : Locale.getDefault();
        String remoteIp = request.getRemoteAddr();

        String buttonUpdate = request.getParameter("buttonUpdate");
        if (buttonUpdate != null && !buttonUpdate.isEmpty()) {
            String roleUserGroup = request.getParameter(ROLE_USER_GROUP);
            String objectName = request.getParameter("objectName");
            String privilege = collectPrivilegeFlags(request, "privilege");
            String priority = request.getParameter("priority");
            return WriteOutcome.of(providerPrivilegeService.updatePrivilege(
                    loggedInInfo, roleUserGroup, objectName, privilege, priority, remoteIp, locale), roleUserGroup);
        }

        String submit = request.getParameter("submit");
        if (submit == null) {
            return new WriteOutcome("", null);
        }

        ResourceBundle bundle = ResourceBundle.getBundle("oscarResources", locale);
        String addLabel = bundle.getString("admin.providerPrivilege.add");
        String deleteLabel = bundle.getString("admin.providerPrivilege.delete");

        if ("Add".equals(submit) || addLabel.equals(submit)) {
            String roleUserGroup = StringUtils.trimToEmpty(request.getParameter(ROLE_USER_GROUP));
            if (roleUserGroup.isEmpty()) {
                roleUserGroup = StringUtils.trimToEmpty(request.getParameter("roleUserGroup1"));
            }
            List<PrivilegeGrant> grants = collectAddGrants(request);
            return WriteOutcome.of(
                    providerPrivilegeService.addPrivileges(loggedInInfo, roleUserGroup, grants, remoteIp, locale),
                    roleUserGroup);
        }

        if ("Delete".equals(submit) || deleteLabel.equals(submit)) {
            String roleUserGroup = request.getParameter(ROLE_USER_GROUP);
            String objectName = request.getParameter("objectName");
            return WriteOutcome.of(
                    providerPrivilegeService.deletePrivilege(loggedInInfo, roleUserGroup, objectName, remoteIp, locale),
                    roleUserGroup);
        }

        return new WriteOutcome("", null);
    }

    private static List<PrivilegeGrant> collectAddGrants(HttpServletRequest request) {
        List<String> rowKeys = new ArrayList<>();
        Enumeration<String> paramNames = request.getParameterNames();
        while (paramNames != null && paramNames.hasMoreElements()) {
            String paramName = paramNames.nextElement();
            if (paramName.startsWith("object$")) {
                rowKeys.add(paramName.substring("object$".length()));
            }
        }

        List<PrivilegeGrant> grants = new ArrayList<>();
        for (String rowKey : rowKeys) {
            String objectName = rowKey;
            if ("Name1".equals(rowKey)) {
                String customObject = StringUtils.trimToEmpty(request.getParameter("object$Name1"));
                if (customObject.isEmpty()) {
                    continue;
                }
                objectName = customObject;
            }
            String privilege = collectPrivilegeFlags(request, "privilege$" + rowKey + "$");
            String priority = request.getParameter("priority$" + rowKey);
            grants.add(new PrivilegeGrant(objectName, privilege, priority));
        }
        return grants;
    }

    private static String collectPrivilegeFlags(HttpServletRequest request, String prefix) {
        StringBuilder privilege = new StringBuilder();
        Enumeration<String> paramNames = request.getParameterNames();
        while (paramNames != null && paramNames.hasMoreElements()) {
            String paramName = paramNames.nextElement();
            if (paramName.startsWith(prefix)) {
                privilege.append(paramName.substring(prefix.length()));
            }
        }
        return privilege.toString();
    }
}
