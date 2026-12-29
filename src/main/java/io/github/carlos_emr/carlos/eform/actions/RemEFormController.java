/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */


package io.github.carlos_emr.carlos.eform.actions;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.eform.EFormInstanceService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

@PageController
public class RemEFormController extends PageSupport {
    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();


    private final SecurityInfoManager securityInfoManager;

    /** Sort-order parameter every eForm list page reads; carried through the redirect. */
    private static final String PARAM_ORDER_BY = "orderby";
    private final EFormInstanceService eFormInstanceService;

    public RemEFormController(SecurityInfoManager securityInfoManager, EFormInstanceService eFormInstanceService) {
        this.securityInfoManager = securityInfoManager;
        this.eFormInstanceService = eFormInstanceService;
    }

    @RequestMapping(path = "/eform/removeEForm", method = {RequestMethod.GET, RequestMethod.POST})
    public String execute() {
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_eform", "w", null)) {
            throw new SecurityException("missing required sec object (_eform)");
        }

        int fdid = org.apache.commons.lang3.math.NumberUtils.toInt(request.getParameter("fdid"));
        if (fdid <= 0) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        try {
            eFormInstanceService.delete(loggedInInfo, fdid);
        } catch (EFormInstanceService.EFormInstanceException e) {
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            return NONE;
        }

        return REDIRECT + redirectTarget();
    }

    /**
     * Where the POST/redirect/GET result sends the operator after a delete: the list page the
     * delete button lived on ({@code callpage}), with that page's context carried over. See
     * {@link EFormListRedirect} for why this must be a redirect, not a forward.
     *
     * @return the application-relative list route
     */
    String redirectTarget() {
        String callpage = request.getParameter("callpage");
        if ("independent".equals(callpage)) {
            return EFormListRedirect.to("/eform/efmmanageindependent", request, PARAM_ORDER_BY);
        }
        if ("single".equals(callpage)) {
            return EFormListRedirect.to("/eform/efmpatientformlistsingle", request,
                    "demographic_no", "fdid", "parentAjaxId", "appointment", PARAM_ORDER_BY);
        }
        return EFormListRedirect.to("/eform/efmpatientformlist", request,
                "demographic_no", "group_view", "parentAjaxId", "appointment", PARAM_ORDER_BY);
    }

}
