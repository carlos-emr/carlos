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


package io.github.carlos_emr.carlos.report.pageUtil;

import java.io.IOException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import io.github.carlos_emr.carlos.report.data.DemographicSets;

/**
 * @author Jay Gallagher
 */
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;

/**
 * Marks the patients sent from the set edit page ineligible in a patient set, or deletes them from it when the
 * request says {@code Delete}. Needs {@code _report} write and a POST; any other method gets 405 before anything
 * is read.
 */
public class DemographicSetEligibility2Action extends ActionSupport {
    HttpServletRequest request = ServletActionContext.getRequest();
    HttpServletResponse response = ServletActionContext.getResponse();


    private SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);

    @Override
    public String execute() {
        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_report", "w", null)) {
            throw new SecurityException("missing required sec object (_report)");
        }

        // Marking patients ineligible or deleting them from a set is a mutation: refuse GET/HEAD before the
        // request fields are read or the set store is touched (the guard filter does not infer this route
        // from its name, which does not start with a mutator verb).
        if (!"POST".equals(request.getMethod())) {
            try {
                response.setHeader("Allow", "POST");
                response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            } catch (IOException e) {
                MiscUtils.getLogger().warn("Unable to send 405 for non-POST patient set eligibility change", e);
            }
            return NONE;
        }

        String[] s = request.getParameterValues("demoNo");
        String setName = request.getParameter("setName");
        DemographicSets dsets = new DemographicSets();

        if (request.getParameter("delete") != null && request.getParameter("delete").equals("Delete")) {
            if (s != null) {
                for (int i = 0; i < s.length; i++) {
                    dsets.setDemographicDelete(setName, s[i]);
                }
            }
        } else {

            if (s != null) {
                for (int i = 0; i < s.length; i++) {
                    dsets.setDemographicIneligible(setName, s[i]);
                }
            }

        }

        return SUCCESS;
    }

    public DemographicSetEligibility2Action() {
    }

}
