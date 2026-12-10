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

import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.admin.service.ProviderPrivilegeService;
import io.github.carlos_emr.carlos.admin.service.ProviderPrivilegeService.PrivilegeGrant;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import org.apache.commons.lang3.StringUtils;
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

    /** Request attribute holding the HTML-safe status message rendered by {@code providerPrivilege.jsp}. */
    public static final String MESSAGE_ATTRIBUTE = "providerPrivilegeMsg";

    /**
     * Parameters whose presence indicates a write intent on {@code providerPrivilege.jsp}:
     * {@code submit} (Add or Delete a privilege row) and {@code buttonUpdate} (a row's Update).
     */
    static final List<String> WRITE_PARAMETERS = List.of("submit", "buttonUpdate");

    private final transient SecurityInfoManager securityInfoManager;
    private final transient ProviderPrivilegeService providerPrivilegeService;

    /**
     * Creates the action with Spring-managed collaborators for Struts instantiation.
     */
    public ProviderPrivilege2Action() {
        this(SpringUtils.getBean(SecurityInfoManager.class),
                SpringUtils.getBean(ProviderPrivilegeService.class));
    }

    /**
     * Creates the action with explicit collaborators for dependency injection and testing.
     *
     * @param securityInfoManager      SecurityInfoManager the privilege checker
     * @param providerPrivilegeService ProviderPrivilegeService the secObjPrivilege mutation service
     */
    public ProviderPrivilege2Action(SecurityInfoManager securityInfoManager,
                                    ProviderPrivilegeService providerPrivilegeService) {
        this.securityInfoManager = securityInfoManager;
        this.providerPrivilegeService = providerPrivilegeService;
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
            String msg = dispatchWrite(request, loggedInInfo);
            if (msg != null && !msg.isEmpty()) {
                request.setAttribute(MESSAGE_ATTRIBUTE, msg);
            }
            notifyOneIdLifecycle(request, loggedInInfo);
        }

        return SUCCESS;
    }

    /**
     * Tells ONE ID that a provider's privileges may have changed, after the write has been applied.
     * Only Ontario billing regions with the lifecycle service wired take part.
     */
    private static void notifyOneIdLifecycle(HttpServletRequest request, LoggedInInfo loggedInInfo) {
        String targetProviderNo = request.getParameter("provider_no");
        if (targetProviderNo == null || targetProviderNo.isBlank()) {
            targetProviderNo = request.getParameter(ROLE_USER_GROUP);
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

    private String dispatchWrite(HttpServletRequest request, LoggedInInfo loggedInInfo) {
        Locale locale = request.getLocale() != null ? request.getLocale() : Locale.getDefault();
        String remoteIp = request.getRemoteAddr();

        String buttonUpdate = request.getParameter("buttonUpdate");
        if (buttonUpdate != null && !buttonUpdate.isEmpty()) {
            String roleUserGroup = request.getParameter(ROLE_USER_GROUP);
            String objectName = request.getParameter("objectName");
            String privilege = collectPrivilegeFlags(request, "privilege");
            String priority = request.getParameter("priority");
            return providerPrivilegeService.updatePrivilege(
                    loggedInInfo, roleUserGroup, objectName, privilege, priority, remoteIp, locale);
        }

        String submit = request.getParameter("submit");
        if (submit == null) {
            return "";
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
            return providerPrivilegeService.addPrivileges(loggedInInfo, roleUserGroup, grants, remoteIp, locale);
        }

        if ("Delete".equals(submit) || deleteLabel.equals(submit)) {
            String roleUserGroup = request.getParameter(ROLE_USER_GROUP);
            String objectName = request.getParameter("objectName");
            return providerPrivilegeService.deletePrivilege(loggedInInfo, roleUserGroup, objectName, remoteIp, locale);
        }

        return "";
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
