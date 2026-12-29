/**
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * Originally written for Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada.
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Modifications by CARLOS Contributors, 2026.
 */
package io.github.carlos_emr.carlos.provider.web;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.ViewDao;
import io.github.carlos_emr.carlos.commn.model.View;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Struts 2 action that persists allowlisted provider workspace view preferences
 * (such as Tickler filter selections) via {@link ViewDao}.
 *
 * <p>Requires {@code _pref} write privilege and HTTP {@code POST}, constrains
 * persisted view names and parameter keys to an explicit allowlist, and returns
 * {@link ActionSupport#NONE} for AJAX callers.</p>
 *
 * @since 2006-04-12
 */
@PageController
public class ProviderViewController extends PageSupport {

    private static final Map<String, Set<String>> ALLOWED_VIEW_PARAMETERS = Map.of(
            View.TICKLER_VIEW, Set.of("ticklerview", "providerview", "assignedTo", "mrpview")
    );

    private final transient SecurityInfoManager securityInfoManager;
    private final transient ViewDao userViewDAO;

    /**
     * Constructs a new {@code ProviderViewController} using Spring-managed collaborators.
     */
    public ProviderViewController() {
        this(SpringUtils.getBean(SecurityInfoManager.class), SpringUtils.getBean(ViewDao.class));
    }

    ProviderViewController(SecurityInfoManager securityInfoManager, ViewDao userViewDAO) {
        this.securityInfoManager = securityInfoManager;
        this.userViewDAO = userViewDAO;
    }

    /**
     * Delegates view preference persistence to {@link #save()}.
     *
     * @return String {@link ActionSupport#NONE}
     * @throws IOException if writing an HTTP error response fails
     * @throws SecurityException if the caller lacks {@code _pref} write privilege
     */
    @RequestMapping(path = "/saveWorkView", method = {RequestMethod.GET, RequestMethod.POST})
    public String execute() throws IOException {
        return save();
    }

    /**
     * Authorizes the request, enforces HTTP {@code POST}, and persists allowlisted
     * view preference keys for the current session provider and role.
     *
     * @return String {@link ActionSupport#NONE}
     * @throws IOException if sending {@code 400 Bad Request} or {@code 405 Method Not Allowed} fails
     * @throws SecurityException if the caller lacks {@code _pref} write privilege
     */
    public String save() throws IOException {
        HttpServletRequest request = CurrentRequest.getRequest();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_pref", "w", null)) {
            throw new SecurityException("missing required sec object (_pref)");
        }

        HttpServletResponse response = CurrentRequest.getResponse();
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        String viewName = request.getParameter("view_name");
        Set<String> allowedKeys = viewName != null ? ALLOWED_VIEW_PARAMETERS.get(viewName) : null;
        if (allowedKeys == null) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }

        HttpSession session = request.getSession(false);
        String role = session != null ? (String) session.getAttribute("userrole") : null;
        String providerNo = session != null ? (String) session.getAttribute("user") : null;
        if (role == null || role.isBlank() || providerNo == null || providerNo.isBlank()) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }

        Map<String, View> currentView = this.userViewDAO.getView(viewName, role, providerNo);
        persistAllowedParameters(
                viewName,
                role,
                providerNo,
                allowedKeys,
                currentView != null ? currentView : new HashMap<>(),
                request.getParameterMap());

        return NONE;
    }

    private void persistAllowedParameters(
            String viewName,
            String role,
            String providerNo,
            Set<String> allowedKeys,
            Map<String, View> currentView,
            Map<String, String[]> parameterMap) {
        if (parameterMap == null) {
            return;
        }
        for (String key : allowedKeys) {
            String[] values = parameterMap.get(key);
            if (values == null || values.length == 0 || values[0] == null) {
                continue;
            }
            View view = currentView.get(key);
            if (view == null) {
                view = new View();
            }
            view.setProviderNo(providerNo);
            view.setView_name(viewName);
            view.setRole(role);
            view.setName(key);
            view.setValue(values[0]);
            userViewDAO.saveView(view);
        }
    }
}
