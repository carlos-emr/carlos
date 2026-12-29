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


package io.github.carlos_emr.carlos.waitinglist.pageUtil;

import jakarta.servlet.http.HttpServletRequest;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import io.github.carlos_emr.carlos.demographic.data.DemographicData;
import io.github.carlos_emr.carlos.waitinglist.bean.WLPatientWaitingListBeanHandler;

@PageController
public final class WLSetupDisplayPatientWaitingListController extends PageSupport {
    @GetOrPostMapping("/waitinglist/SetupDisplayPatientWaitingList")
    @RequiresPrivilege("_demographic")
    @Outcome(name = "continue", view = "/WEB-INF/jsp/waitinglist/DisplayPatientWaitingList.jsp")
    @Outcome(name = "error", view = "/WEB-INF/jsp/error/errorpage.jsp")
    public String execute(HttpServletRequest request, PageMessages messages)
            throws Exception {

        String rawDemographicNo = request.getParameter("demographic_no");
        if (rawDemographicNo == null || rawDemographicNo.trim().isEmpty()) {
            MiscUtils.getLogger().warn("WLSetupDisplayPatientWaitingListController: demographic_no parameter is missing");
            messages.addErrorText("demographic_no is required");
            return ERROR;
        }

        int demographicNoInt;
        try {
            demographicNoInt = Integer.parseInt(rawDemographicNo.trim());
        } catch (NumberFormatException e) {
            MiscUtils.getLogger().warn("WLSetupDisplayPatientWaitingListController: non-numeric demographic_no='{}'",
                    LogSafe.sanitize(rawDemographicNo.trim()));
            messages.addErrorText("Invalid demographic_no: must be numeric");
            return ERROR;
        }

        if (demographicNoInt <= 0) {
            MiscUtils.getLogger().warn("WLSetupDisplayPatientWaitingListController: non-positive demographic_no={}",
                    demographicNoInt);
            messages.addErrorText("Invalid demographic_no: must be a positive integer");
            return ERROR;
        }

        // Use the validated integer string for all subsequent operations
        String demographicNo = String.valueOf(demographicNoInt);

        DemographicData demoData = new DemographicData();
        Demographic demo = demoData.getDemographic(LoggedInInfo.getLoggedInInfoFromSession(request), demographicNo);
        if (demo == null) {
            MiscUtils.getLogger().warn("WLSetupDisplayPatientWaitingListController: demographic not found for demographicNo={}",
                    demographicNoInt);
            messages.addErrorText("Demographic record not found");
            return ERROR;
        }

        String demoInfo = demo.getLastName() + ", " + demo.getFirstName() + " " + demo.getSex() + " " + demo.getAge();
        WLPatientWaitingListBeanHandler hd = new WLPatientWaitingListBeanHandler(demographicNo);
        // Request attributes, which DisplayPatientWaitingList.jsp reads through ${...}. In the session
        // they outlived the page as the last-opened patient's name, waiting list and number, and that
        // demographicNo leaked into every other page that resolves ${demographicNo} from session
        // scope (issue #4673).
        request.setAttribute("demoInfo", demoInfo);
        request.setAttribute("patientWaitingList", hd);
        request.setAttribute("demographicNo", demographicNo);

        return "continue";
    }
}
