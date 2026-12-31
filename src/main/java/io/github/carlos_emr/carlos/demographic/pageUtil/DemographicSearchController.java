/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.demographic.PatientReadAccess;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/** Finds patients, to open their records or to choose one of them for an appointment, a tickler or a contact. */
@Controller
public class DemographicSearchController {

    private final SecurityInfoManager securityInfoManager;

    public DemographicSearchController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    /** The window in which the search begins. */
    @GetMapping("/demographic/ViewSearch")
    @RequiresPrivilege("_search")
    public String show() {
        return "demographic/search";
    }

    /** The search field that the pages of the patient record show at the top. They include it, whatever their own method is. */
    @GetOrPostMapping("/demographic/ViewZdemographicFullTitleSearch")
    @RequiresPrivilege("_search")
    public String showSearchBar() {
        return "demographic/zdemographicfulltitlesearch";
    }

    /** The search of the schedule: each patient in the list has links to the record, the chart and the prescriptions. */
    @GetOrPostMapping(value = "/demographic/DemographicSearch", params = "displaymode!=Search ")
    @RequiresPrivilege("_demographic")
    public String search(HttpServletRequest request, LoggedInInfo user, Model model) {
        prepareList(request, user, model);
        return "demographic/demographicsearchresults";
    }

    /** The search that another form starts: the chosen patient goes back to that form. */
    @GetOrPostMapping("/demographic/DemographicSearchChoosePatient")
    @RequiresPrivilege("_demographic")
    public String choosePatient(HttpServletRequest request, LoggedInInfo user, Model model) {
        prepareList(request, user, model);
        return "demographic/demographicsearch2apptresults";
    }

    /** Finds the patient for a year-end statement; the page goes through its list with a form. */
    @GetOrPostMapping("/demographic/ViewDemographicSearch2ReportResults")
    @RequiresPrivilege("_search")
    public String choosePatientForReport() {
        return "demographic/demographicsearch2reportresults";
    }

    /** Finds the patient for a message. */
    @GetMapping("/demographic/DemographicLinkMsg")
    @RequiresPrivilege("_demographic")
    public String choosePatientForMessage() {
        return "messenger/msgSearchDemo";
    }

    /** Both pages do the search themselves; what may refuse it has to happen before the first line is sent. */
    private void prepareList(HttpServletRequest request, LoggedInInfo user, Model model) {
        PatientReadAccess.deniedPatientsFromRequest(request, securityInfoManager, user, "_demographic", SecurityInfoManager.READ);
        model.addAttribute("showRecentPatients",
                asksForRecentPatients(request.getParameter("keyword"), request.getParameter("ptstatus")));
    }

    /** An empty keyword lists the patients seen last, unless the inactive ones or all of them (empty status) are asked for. */
    private static boolean asksForRecentPatients(String keyword, String patientStatus) {
        return "".equals(keyword) && (patientStatus == null || "active".equals(patientStatus));
    }
}
