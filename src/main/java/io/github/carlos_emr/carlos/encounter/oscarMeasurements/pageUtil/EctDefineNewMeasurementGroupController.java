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
import java.util.Objects;

import jakarta.servlet.http.HttpServletRequest;

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.MeasurementGroupCreationService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * First step of Customize Measurements ▸ Add Measurement Group: checks the new group's name
 * and hands the name and style sheet on to the type-selection page.
 *
 * <p>Nothing is written here. The group is created together with its first measurement
 * types by {@link EctAddMeasurementGroupController}, so closing the type-selection page, or any
 * failure before it, leaves no empty group in the charts' measurement menus (issue #3335).
 * The name is still checked here, including against existing groups, so a duplicate is
 * reported before the administrator chooses types.</p>
 *
 * <p>POST only: it is the target of the Define form.</p>
 */
@PageController
public class EctDefineNewMeasurementGroupController extends PageSupport {

    private final transient MeasurementGroupCreationService creationService;

    public EctDefineNewMeasurementGroupController(MeasurementGroupCreationService creationService) {
        this.creationService = creationService;
    }

    @PostMapping("/encounter/oscarMeasurements/DefineNewMeasurementGroup")
    @RequiresPrivilege(value = {"_admin", "_admin.measurements"}, level = SecurityInfoManager.WRITE)
    @Outcome(name = "continue", view = "/WEB-INF/jsp/encounter/oscarMeasurements/ProcessAddMeasurementGroupAction.jsp")
    @Outcome(name = "error", forward = "/encounter/oscarMeasurements/SetupStyleSheetList", onFailure = true)
    public String execute(HttpServletRequest request,
            @RequestParam(required = false) String groupName, @RequestParam(required = false) String styleSheet,
            PageMessages messages) throws IOException {
        if (!MeasurementGroupCreationService.isValidGroupName(groupName)) {
            messages.addError("errors.invalid", Objects.toString(groupName, ""));
            return "error";
        }
        if (creationService.groupExists(groupName)) {
            messages.addError("error.encounter.addNewMeasurementGroup.duplicateGroupName", groupName);
            return "error";
        }

        // nosemgrep: tainted-session-from-http-request -- groupName passed isValidGroupName ([\w ,.?], at most 100 characters); admin-only action
        request.getSession().setAttribute("groupName", groupName);
        // Carried to the type-selection page and posted back with the chosen types.
        request.setAttribute("styleSheet", MeasurementGroupCreationService.parseCssId(styleSheet));
        return "continue";
    }
}
