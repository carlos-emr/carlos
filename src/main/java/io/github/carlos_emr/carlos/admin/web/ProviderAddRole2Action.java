/**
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

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.PMmodule.utility.RoleCache;
import io.github.carlos_emr.carlos.admin.service.RoleCatalogueService;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.model.SecRole;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Security gate for the Provider Add Role admin page.
 *
 * <p>Requires either {@code _admin} or {@code _admin.userAdmin} read privilege for display and search,
 * and write privilege for saving. The JSP uses the same write decision to show its Save button.
 * POST method is enforced for save operations ({@code submit=Save}); GET requests are allowed for initial form display.
 * The JSP only renders the resulting form.</p>
 *
 * @since 2026-04-05
 */
public class ProviderAddRole2Action extends ActionSupport {

    private final transient SecurityInfoManager securityInfoManager;
    private final transient SecRoleDao roles;
    private final transient RoleCatalogueService catalogue;

    /** Creates the action with Spring-managed collaborators for Struts. */
    public ProviderAddRole2Action() {
        this(SpringUtils.getBean(SecurityInfoManager.class), SpringUtils.getBean(SecRoleDao.class),
                SpringUtils.getBean(RoleCatalogueService.class));
    }

    /** Creates the action with explicit collaborators for dependency injection and testing. */
    public ProviderAddRole2Action(SecurityInfoManager securityInfoManager, SecRoleDao roles,
                                  RoleCatalogueService catalogue) {
        this.securityInfoManager = securityInfoManager;
        this.roles = roles;
        this.catalogue = catalogue;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    @Override
    public String execute() throws Exception {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();

        // Auth check must always come before method enforcement.
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "r", null)
                && !securityInfoManager.hasPrivilege(loggedInInfo, "_admin.userAdmin", "r", null)) {
            throw new SecurityException("missing required sec object (_admin or _admin.userAdmin)");
        }

        // Only the Save mutation requires POST; initial form display (GET) is allowed.
        String submit = request.getParameter("submit");
        boolean isSave = "Save".equals(submit);
        boolean canSave = (securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "w", null)
                || securityInfoManager.hasPrivilege(loggedInInfo, "_admin.userAdmin", "w", null))
                && !catalogue.isSiteScoped(loggedInInfo);
        if (isSave && !canSave) {
            throw new SecurityException("missing required sec object (_admin or _admin.userAdmin)");
        }
        request.setAttribute("canSaveRole", canSave);
        if (isSave && !"POST".equalsIgnoreCase(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED, "POST required");
            return NONE;
        }

        String name = request.getParameter("role_name");
        request.setAttribute("roleName", name);
        request.setAttribute("roleOperation", "search");
        String message = "title2";
        if (isSave) {
            message = save(request, loggedInInfo, name);
        } else if ("Search".equals(submit)) {
            message = search(request, loggedInInfo, name, canSave);
        }
        request.setAttribute("roleMessage", "admin.provideraddrole." + message);
        request.setAttribute("roleNames", roles.findAllNames());
        return SUCCESS;
    }

    private String search(HttpServletRequest request, LoggedInInfo actor, String name, boolean canSave) {
        if (name == null || name.length() < 2) {
            return "msgTypeRole";
        }
        SecRole existing = roles.findByName(name);
        if (existing != null) {
            String original = existing.getName();
            request.setAttribute("roleName", original);
            if (canSave && !catalogue.editable(actor, original)) {
                return "msgCannotSave";
            }
            request.setAttribute("roleOperation", "edit" + original);
            return "msgCanEdit";
        }
        if (!catalogue.available(name)) {
            return "msgCannotSave";
        }
        request.setAttribute("roleOperation", "add" + name);
        return "msgNewRole";
    }

    private String save(HttpServletRequest request, LoggedInInfo actor, String name) {
        String operation = request.getParameter("action");
        if (!catalogue.save(actor, operation, name)) {
            return "msgCannotSave";
        }
        boolean added = operation.startsWith("add");
        LogAction.addLog(actor.getLoggedInProviderNo(), added ? LogConst.ADD : LogConst.UPDATE,
                LogConst.CON_ROLE, name, request.getRemoteAddr());
        RoleCache.reload();
        request.setAttribute("roleSaved", true);
        return added ? "msgAdded" : "msgUpdated";
    }
}
