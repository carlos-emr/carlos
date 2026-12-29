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


package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import java.io.IOException;
import java.util.List;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.commn.dao.MeasurementGroupDao;
import io.github.carlos_emr.carlos.commn.model.MeasurementGroup;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;



import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

@PageController
public class EctEditMeasurementGroupController extends PageSupport {
    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();


    private final MeasurementGroupDao dao;
    private final SecurityInfoManager securityInfoManager;

    public EctEditMeasurementGroupController(MeasurementGroupDao dao, SecurityInfoManager securityInfoManager) {
        this.dao = dao;
        this.securityInfoManager = securityInfoManager;
    }

    @RequestMapping(path = "/encounter/oscarMeasurements/EditMeasurementGroup",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/ProcessEditMeasurementGroupAction.jsp")
    public String execute()
            throws ServletException, IOException {
        // Writes only from the form's POST: a link, image tag or prefetch must never change the
        // measurement configuration (issue #3335).
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        if (securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_admin", "w", null) || securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_admin.measurements", "w", null)) {
            if (this.getForward() != null) {
                if (this.getForward().compareTo("add") == 0) {
                    MiscUtils.getLogger().debug("the add button is pressed");
                    String[] selectedAddTypes = this.getSelectedAddTypes();
                    if (selectedAddTypes != null) {
                        for (int i = 0; i < selectedAddTypes.length; i++) {
                            MiscUtils.getLogger().debug(selectedAddTypes[i]);
                            MeasurementGroup mg = new MeasurementGroup();
                            mg.setName(groupName);
                            mg.setTypeDisplayName(selectedAddTypes[i]);
                            dao.persist(mg);
                        }
                    }
                } else if (this.getForward().compareTo("delete") == 0) {
                    MiscUtils.getLogger().debug("the delete button is pressed");
                    String[] selectedDeleteTypes = this.getSelectedDeleteTypes();
                    List<MeasurementGroup> mesList = null;
                    if (selectedDeleteTypes != null) {
                        for (int i = 0; i < selectedDeleteTypes.length; i++) {
                            MiscUtils.getLogger().debug(selectedDeleteTypes[i]);

                            List<MeasurementGroup> mgList = dao.findByNameAndTypeDisplayName(groupName, selectedDeleteTypes[i]);
                            if (mgList != null && mgList.size() == 1)
                                dao.remove(mgList.get(0).getId());
                        }
                    }
                }


            }

            return SUCCESS;

        } else {
            throw new SecurityException("missing required sec object (_admin.measurements)");
        }
    }

    @FormField
    private String[] selectedAddTypes;

    public String[] getSelectedAddTypes() {
        return selectedAddTypes;
    }

    public void setSelectedAddTypes(String[] selectedAddTypes) {
        this.selectedAddTypes = selectedAddTypes;
    }

    @FormField
    private String[] selectedDeleteTypes;

    public String[] getSelectedDeleteTypes() {
        return selectedDeleteTypes;
    }

    public void setSelectedDeleteTypes(String[] selectedDeleteTypes) {
        this.selectedDeleteTypes = selectedDeleteTypes;
    }

    @FormField
    private String forward;

    public String getForward() {
        return forward;
    }

    public void setForward(String forward) {
        this.forward = forward;
    }

    @FormField
    private String groupName;

    public String getGroupName() {
        return groupName;
    }

    public void setGroupName(String groupName) {
        this.groupName = groupName;
    }
}
