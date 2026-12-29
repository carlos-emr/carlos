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
package io.github.carlos_emr.carlos.prescript.gate;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * View gate for the "Edit favourites" page ({@code rx/ViewEditFavorites2} to EditFavorites2.jsp).
 * <p>
 * The favourites side link used to open the page through {@code rx/updateFavorite}, the favourite
 * <em>write</em> action, which had no favourite to update and failed; it is POST-only now. This
 * read-only gate is the page's entry point instead (#3908).
 *
 * @since 2026-09-24
 */
@PageController
public final class ViewEditFavoritesController extends PageSupport {

    private final transient SecurityInfoManager securityInfoManager;

    /**
     * Creates the action with Spring-managed collaborators for Struts instantiation.
     */
    public ViewEditFavoritesController() {
        this(SpringUtils.getBean(SecurityInfoManager.class));
    }

    /**
     * Creates the action with explicit collaborators for dependency injection and testing.
     *
     * @param securityInfoManager SecurityInfoManager the injected collaborator
     */
    public ViewEditFavoritesController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    @RequestMapping(path = "/carlosrx/ViewEditFavorites2", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/carlosrx/EditFavorites2.jsp")
    public String viewEditFavorites2() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/rx/ViewEditFavorites2", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/rx/EditFavorites2.jsp")
    public String rxViewEditFavorites2() throws Exception {
        return execute();
    }

    /**
     * Admits the request to its view only with global {@code _rx} read and, when the request names a
     * patient ({@code demographicNo} / {@code demographic_no}), the same privilege for that patient plus
     * access to the patient's record ({@link RxRequestedPatientAccess#require}). A malformed or
     * conflicting patient is refused.
     *
     * @return {@code success} to render the view
     * @throws SecurityException when the caller may not view the module or the named patient
     */
    public String execute() throws Exception {
        HttpServletRequest request = CurrentRequest.getRequest();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_rx", "r", null)) {
            throw new SecurityException("missing required sec object (_rx)");
        }
        // The JSP renders the patient the request names; authorise that patient too.
        RxRequestedPatientAccess.require(securityInfoManager, loggedInInfo, request, "_rx", "r");

        return SUCCESS;
    }
}
