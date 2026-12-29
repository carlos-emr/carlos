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

package io.github.carlos_emr.carlos.encounter.pageUtil;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.EncounterTemplateDao;
import io.github.carlos_emr.carlos.commn.model.EncounterTemplate;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

@PageController
public final class EctInsertTemplateController extends PageSupport {
    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();

    private final SecurityInfoManager securityInfoManager;
    private final EncounterTemplateDao encounterTemplateDao;

    public EctInsertTemplateController(SecurityInfoManager securityInfoManager,
            EncounterTemplateDao encounterTemplateDao) {
        this.securityInfoManager = securityInfoManager;
        this.encounterTemplateDao = encounterTemplateDao;
    }

    // The script of the Ocean Toolbar, which CARLOS cannot change, uses the .do address of OSCAR 19.
    @RequestMapping(path = {"/encounter/InsertTemplate", "/oscarEncounter/InsertTemplate.do"},
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/InsertTemplate.jsp")
    @Outcome(name = "success2", view = "/WEB-INF/jsp/encounter/InsertTemplate2.jsp")
    public String execute() throws Exception {
        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_newCasemgmt.templates", "r", null)) {
            throw new SecurityException("missing required security object: _newCasemgmt.templates");
        }

        String templateName = request.getParameter("templateName");
        if (templateName == null || templateName.isBlank()) {
            return SUCCESS;
        }

        EncounterTemplate t = encounterTemplateDao.find(templateName);

        if (t != null) {
            String encounterTmpValue = t.getEncounterTemplateValue();
            if (encounterTmpValue == null) {
                encounterTmpValue = "";
            }
            request.setAttribute("templateValue", encounterTmpValue);
        }

        String version = request.getParameter("version");
        if (version != null && version.equals("2")) {
            return "success2";
        } else {
            return SUCCESS;
        }

    }
}
