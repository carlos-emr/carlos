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


package io.github.carlos_emr.carlos.encounter.immunization.config.pageUtil;

import java.io.IOException;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import io.github.carlos_emr.carlos.encounter.immunization.config.data.EctImmImmunizationSetData;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

@PageController
public class EctImmInitConfigDeleteImmuSetController extends PageSupport {
    private static final String OPERATION_DELETE = "delete";
    private static final String OPERATION_RESTORE = "restore";

    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();


    private final SecurityInfoManager securityInfoManager;

    public EctImmInitConfigDeleteImmuSetController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    @RequestMapping(path = "/encounter/immunization/config/deleteImmunizationSet",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/immunization/config/AdministrateImmunizationSets.jsp")
    public String execute()
            throws ServletException, IOException {
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_demographic", "w", null)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }

        // The buttons send these fixed values; their labels are translated and are never compared here.
        boolean delete = OPERATION_DELETE.equals(operation);
        if (!delete && !OPERATION_RESTORE.equals(operation)) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }

        EctImmImmunizationSetData aSet = new EctImmImmunizationSetData();

        String[] strId = this.getChkSetId();
        int stat = delete ? 2 : 0; // 2-delete, 0-undelete
        if (strId != null && strId.length > 0) {
            for (int i = 0; i < strId.length; i++) {
                aSet.updateImmunizationSetStatus(strId[i], stat);
            }
        }

        if (stat == 0) request.setAttribute("stat", "2"); // like ?stat=2

        return SUCCESS;
    }

    @FormField
    String operation;
    @FormField
    String[] chkSetId;

    public String[] getChkSetId() {
        if (chkSetId == null)
            chkSetId = new String[]{
            };
        return chkSetId;
    }

    /**
     * @param operation {@code delete} or {@code restore}; any other value is refused
     */
    public void setOperation(String operation) {
        this.operation = operation;
    }

    public void setChkSetId(String[] str) {
        chkSetId = str;
    }
}
