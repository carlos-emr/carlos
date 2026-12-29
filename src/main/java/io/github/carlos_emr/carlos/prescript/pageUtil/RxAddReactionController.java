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


package io.github.carlos_emr.carlos.prescript.pageUtil;

import java.io.IOException;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;



import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.AllergyAtcClass;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

@PageController
public final class RxAddReactionController extends PageSupport {
    private final SecurityInfoManager securityInfoManager;

    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();

    public RxAddReactionController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }


    @RequestMapping(path = {"/carlosrx/addReaction", "/carlosrx/addReaction2"},
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/carlosrx/AddReaction2.jsp")
    public String addReaction() throws IOException, ServletException {
        return execute();
    }

    @RequestMapping(path = {"/rx/addReaction", "/rx/addReaction2"}, method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/rx/AddReaction2.jsp")
    public String rxAddReaction() throws IOException, ServletException {
        return execute();
    }

    public String execute()
            throws IOException, ServletException {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_rx", "w", null)) {
            throw new SecurityException("missing required sec object (_rx)");
        }


        // Setup variables

        String id = request.getParameter("ID");
        String name = request.getParameter("name");
        String type = request.getParameter("type");
        String allergyToArchive = request.getParameter("allergyToArchive");
        String nkdaId = request.getParameter("nkdaId");


        request.setAttribute("drugrefId", id);
        request.setAttribute("name", name);
        request.setAttribute("type", type);
        // An ATC class allergen (the Penicillin and Sulfa shortcuts, #4576) names its class by ATC
        // code. Only a well-formed class code reaches the form; anything else is dropped here.
        request.setAttribute("atc", AllergyAtcClass.classCode(request.getParameter("atc")));
        request.setAttribute("allergyToArchive", allergyToArchive);
        request.setAttribute("nkdaId", nkdaId);


        return SUCCESS;
    }
}
