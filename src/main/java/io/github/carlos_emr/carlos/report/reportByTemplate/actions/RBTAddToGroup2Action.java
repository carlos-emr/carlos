/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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

package io.github.carlos_emr.carlos.report.reportByTemplate.actions;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.managers.RBTGroupManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;


import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

public class RBTAddToGroup2Action extends ActionSupport {
    private SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);

    HttpServletRequest request = ServletActionContext.getRequest();
    HttpServletResponse response = ServletActionContext.getResponse();


    private RBTGroupManager rbtGroupManager = SpringUtils.getBean(RBTGroupManager.class);

    public String execute() {
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_report", "r", null)) {
            throw new SecurityException("missing required sec object (_report)");
        }


        String[] templateIdArray = request.getParameterValues("tid");
        String groupName = request.getParameter("groupName");

        if (templateIdArray != null && templateIdArray.length > 0) {
            int[] templateIds = new int[templateIdArray.length];
            for (int index = 0; index < templateIdArray.length; index++) {
                templateIds[index] = Integer.parseInt(templateIdArray[index]);
                // Zero is reserved for creating a group; membership IDs must name a template.
                if (templateIds[index] <= 0) {
                    request.setAttribute("errormsg", "Report by Template template IDs must be positive");
                    return INPUT;
                }
            }
            for (int id : templateIds) {
                try {
                    rbtGroupManager.addTemplateToGroup(loggedInInfo, groupName, id);
                } catch (RBTGroupManager.GroupNameValidationException e) {
                    request.setAttribute("errormsg", e.getMessage());
                    return INPUT;
                }
            }
        }

        request.setAttribute("groupName", groupName);
        return SUCCESS;
    }
}
