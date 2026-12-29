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
import io.github.carlos_emr.carlos.eform.EFormLibraryAccess;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import io.github.carlos_emr.carlos.eform.EFormUtil;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

@PageController
public class RemoveFromGroupController extends PageSupport {
    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();


    private final SecurityInfoManager securityInfoManager;

    public RemoveFromGroupController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    @RequestMapping(path = "/eforms/removeFromGroup", method = {RequestMethod.GET, RequestMethod.POST})
    public String execute() {
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        EFormLibraryAccess.requireWrite(securityInfoManager, LoggedInInfo.getLoggedInInfoFromSession(request));

        String fid = request.getParameter("fid");
        String groupName = request.getParameter("groupName");
        EFormUtil.remEFormFromGroup(groupName, fid);
        return REDIRECT + redirectTarget();
    }

    /**
     * Where the success redirect lands: the group the form was removed from. The
     * result is a redirect, not a forward, because a forward keeps the POST and the
     * groups page gate (ViewEFormPageController) refuses POST there, so a successful
     * removal ended on "CARLOS Error: 405" (#4130). The group name is URL-encoded,
     * so request data cannot change the path or add parameters.
     *
     * @return the application-relative groups page for this group, never null
     */
    String redirectTarget() {
        return EFormGroupRedirect.toGroup(request.getParameter("groupName"), request);
    }

}
