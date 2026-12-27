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
import java.util.Objects;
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
            notifyOneIdLifecycle(
                    outcome.changedRoleUserGroup(),
                    outcome.changedObjectNames(),
                    loggedInInfo,
                    request.getRemoteAddr());
        }

        return SUCCESS;
    }

    /**
     * What a write said and, when it changed a row, the privilege-row owner and security objects it
     * changed.
     *
     * @param message              String the status message for the page, possibly empty
     * @param changedRoleUserGroup String the {@code roleUserGroup} whose rows changed, or {@code null}
     *                             when the request named no write or the service changed nothing
     * @param changedObjectNames   List of changed security object names, empty when unchanged
     */
    private record WriteOutcome(
            String message,
            String changedRoleUserGroup,
            List<String> changedObjectNames) {

        static WriteOutcome of(PrivilegeWriteResult result, String roleUserGroup, List<String> objectNames) {
            return new WriteOutcome(
                    result.message(),
                    result.changed() ? roleUserGroup : null,
                    result.changed() && objectNames != null ? List.copyOf(objectNames) : List.of());
        }
    }

    /**
     * Tells ONE ID and SMART revocation, after the write has been saved, that privileges changed
     * for the provider, role, or {@code _all} wildcard target so active grants are re-evaluated.
     *
     * <p>A privilege row belongs to one provider, named by provider number (the page's
     * {@code roleUserGroup1}), to a role, named by role name ({@code roleUserGroup}), or to the
     * global {@code _all} pseudo-role. For {@code _all}, patient-scoped objects
     * ({@code <object>$<demographicNo>}) revoke SMART grants and launches for each affected patient,
     * while non-patient-scoped global objects revoke all clinic SMART grants.</p>
     *
     * <p>The privilege change has already committed, so a failure here must not turn it into an
     * error page, and one provider's failure must not stop the others being told. Each failure is
     * logged by exception class name only, as {@link OneIdProviderChangeInterceptor} does.</p>
     *
     * @param roleUserGroup      String the provider number, role name, or {@code _all} whose rows changed
     * @param changedObjectNames List of mutated {@code objectName} values
     * @param loggedInInfo       LoggedInInfo the administrator who made the change
     * @param remoteIp           String the administrator's address
     */
    private void notifyOneIdLifecycle(
            String roleUserGroup,
            List<String> changedObjectNames,
            LoggedInInfo loggedInInfo,
            String remoteIp) {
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
        if (com.google.common.base.Ascii.equalsIgnoreCase(
                io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege.EVERYONE, target)) {
            revokeSmartForEveryoneTarget(smartRevocation, changedObjectNames);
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

    private static void revokeSmartForEveryoneTarget(
            SmartGrantRevocationCollaborator smartRevocation,
            List<String> changedObjectNames) {
        if (smartRevocation == null) {
            return;
        }
        boolean anyGlobalObject = changedObjectNames == null || changedObjectNames.isEmpty();
        Set<Integer> affectedDemographics = new LinkedHashSet<>();
        if (changedObjectNames != null) {
            for (String objName : changedObjectNames) {
                Integer demoNo = extractPatientScopeDemographicNo(objName);
                if (demoNo != null) {
                    affectedDemographics.add(demoNo);
                } else {
                    anyGlobalObject = true;
                }
            }
        }
        if (anyGlobalObject) {
            try {
                smartRevocation.revokeAll("GLOBAL_PRIVILEGE_CHANGED");
            } catch (RuntimeException failure) {
                LOG.error("Privilege change saved, but global SMART grant revocation failed: {}",
                        failure.getClass().getName());
            }
            return;
        }
        for (Integer demoNo : affectedDemographics) {
            try {
                smartRevocation.revokeByDemographicNo(demoNo, "PATIENT_LOCKOUT_CHANGED");
            } catch (RuntimeException failure) {
                LOG.error("Privilege change saved, but patient-scoped SMART grant revocation failed: {}",
                        failure.getClass().getName());
            }
        }
    }

    private static Integer extractPatientScopeDemographicNo(String objectName) {
        if (objectName == null) {
            return null;
        }
        String trimmed = objectName.trim();
        int dollar = trimmed.lastIndexOf('$');
        if (dollar <= 0 || dollar == trimmed.length() - 1) {
            return null;
        }
        String suffix = trimmed.substring(dollar + 1);
        if (!suffix.matches("^[1-9][0-9]{0,8}$")) {
            return null;
        }
        return Integer.valueOf(suffix);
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
            List<String> objects = objectName != null ? List.of(objectName) : List.of();
            return WriteOutcome.of(providerPrivilegeService.updatePrivilege(
                    loggedInInfo, roleUserGroup, objectName, privilege, priority, remoteIp, locale),
                    roleUserGroup, objects);
        }

        String submit = request.getParameter("submit");
        if (submit == null) {
            return new WriteOutcome("", null, List.of());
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
            List<String> objects = grants.stream()
                    .map(PrivilegeGrant::objectName)
                    .filter(Objects::nonNull)
                    .toList();
            return WriteOutcome.of(
                    providerPrivilegeService.addPrivileges(loggedInInfo, roleUserGroup, grants, remoteIp, locale),
                    roleUserGroup, objects);
        }

        if ("Delete".equals(submit) || deleteLabel.equals(submit)) {
            String roleUserGroup = request.getParameter(ROLE_USER_GROUP);
            String objectName = request.getParameter("objectName");
            List<String> objects = objectName != null ? List.of(objectName) : List.of();
            return WriteOutcome.of(
                    providerPrivilegeService.deletePrivilege(loggedInInfo, roleUserGroup, objectName, remoteIp, locale),
                    roleUserGroup, objects);
        }

        return new WriteOutcome("", null, List.of());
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
