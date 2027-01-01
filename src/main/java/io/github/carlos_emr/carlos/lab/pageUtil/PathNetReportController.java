/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.lab.pageUtil;

import java.util.ArrayList;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince;
import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince.Province;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7LinkDao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.Hl7Link;
import io.github.carlos_emr.carlos.lab.service.LabAssignmentReviewService;
import io.github.carlos_emr.carlos.lab.service.PathNetReportService;
import io.github.carlos_emr.carlos.lab.service.PathnetPatientLinkService;
import io.github.carlos_emr.carlos.lab.service.PathnetPatientLinkService.Selection;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;

/**
 * The laboratory reports of PathNet (British Columbia): the list of those that still need a patient, the search, and
 * the window with one report, in which a provider signs it and writes notes.
 */
@Controller
@OnlyInProvince(Province.BRITISH_COLUMBIA)
@RequiresPrivilege(value = "_lab", level = SecurityInfoManager.WRITE)
public class PathNetReportController {

    private static final String LIST = "lab/CA/BC/index";

    private final SecurityInfoManager rights;
    private final PathnetPatientLinkService patients;
    private final Hl7LinkDao links;
    private final PathNetReportService reports;
    private final ProviderDao providers;

    public PathNetReportController(SecurityInfoManager rights, PathnetPatientLinkService patients, Hl7LinkDao links,
            PathNetReportService reports, ProviderDao providers) {
        this.rights = rights;
        this.patients = patients;
        this.links = links;
        this.reports = reports;
        this.providers = providers;
    }

    @GetMapping("/lab/CA/BC/ViewIndex")
    public String show() {
        return LIST;
    }

    @GetOrPostMapping("/lab/CA/BC/ViewDemoSelect")
    @RequiresPrivilege("_lab")
    public String choosePatient() {
        return "lab/CA/BC/demo_select";
    }

    /**
     * Links the report whose patient was just chosen, and the ticked ones, whose suggested patient is right. The page
     * sends with every report the state in which the user saw it.
     */
    @PostMapping("/lab/CA/BC/LinkPathnetPatients")
    public String linkPatients(@RequestParam(required = false) Integer pid,
            @RequestParam(name = "demo_id", required = false) Integer patient,
            @RequestParam(name = "chk", required = false) List<Integer> confirmed,
            HttpServletRequest request, LoggedInInfo user) {
        List<Selection> selections = new ArrayList<>();
        if (pid != null && patient != null) {
            selections.add(new Selection(pid, patient, request.getParameter("revision_" + pid)));
        }
        if (confirmed != null) {
            for (Integer report : confirmed) {
                selections.add(new Selection(report, null, request.getParameter("revision_" + report)));
            }
        }
        try {
            patients.linkAll(selections, user);
        } catch (LabAssignmentReviewService.Changed _) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        } catch (IllegalArgumentException _) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        return LIST;
    }

    @GetOrPostMapping("/lab/CA/BC/ViewSearchReports")
    @RequiresPrivilege("_lab")
    public String search() {
        return "lab/CA/BC/searchreports";
    }

    @GetMapping("/lab/CA/BC/ViewReport")
    public String showReport(@RequestParam Integer pid, LoggedInInfo user, Model model) {
        return report(requireReport(pid, user), model);
    }

    @PostMapping("/lab/CA/BC/SignPathnetReport")
    public String sign(@RequestParam Integer pid, LoggedInInfo user, Model model) {
        requireReport(pid, user);
        return report(reports.sign(pid, user.getLoggedInProviderNo()), model);
    }

    @PostMapping("/lab/CA/BC/SavePathnetReportNotes")
    public String saveNotes(@RequestParam Integer pid, @RequestParam String notes, LoggedInInfo user,
            Model model) {
        Hl7Link link = requireReport(pid, user);
        reports.saveNotes(pid, notes);
        return report(link, model);
    }

    private String report(Hl7Link link, Model model) {
        model.addAttribute("link", link);
        if (PathNetReportService.SIGNED.equals(link.getStatus())) {
            model.addAttribute("signer", providers.getProvider(link.getProviderNo()));
        }
        return "lab/CA/BC/report";
    }

    /** As long as a report has no patient, everybody who may change laboratory reports works on it. */
    private Hl7Link requireReport(Integer pid, LoggedInInfo user) {
        Hl7Link link = links.find(pid);
        if (link == null || link.getDemographicNo() < 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        if (link.getDemographicNo() > 0) {
            PatientRecordAccess.require(rights, user, String.valueOf(link.getDemographicNo()), "_lab",
                    SecurityInfoManager.WRITE);
        }
        return link;
    }
}
