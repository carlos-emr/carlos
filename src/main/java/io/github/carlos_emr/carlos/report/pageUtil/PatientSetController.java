/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
package io.github.carlos_emr.carlos.report.pageUtil;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.data.ReportCohortAccessResolver;
import io.github.carlos_emr.carlos.report.service.PatientSetService;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/** The patient sets: the page with the patients of a set, the page with the sets of a patient, and the new members. */
@Controller
public class PatientSetController {

    /** The most patients that one request can put into a set. */
    static final int MAX_PATIENTS = 10_000;

    private final PatientSetService patientSets;
    private final DemographicManager patients;
    private final SecurityInfoManager rights;
    private final ReportCohortAccessResolver cohortAccessResolver;

    public PatientSetController(PatientSetService patientSets, DemographicManager patients, SecurityInfoManager rights,
            ReportCohortAccessResolver cohortAccessResolver) {
        this.patientSets = patientSets;
        this.patients = patients;
        this.rights = rights;
        this.cohortAccessResolver = cohortAccessResolver;
    }

    @PostMapping("/report/CreateDemographicSet")
    @RequiresPrivilege(value = "_report", level = SecurityInfoManager.WRITE)
    public String create(@RequestParam String setName, @RequestParam List<Integer> demoNo) {
        if (demoNo.size() > MAX_PATIENTS || demoNo.contains(null)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        add(setName, demoNo);
        return "redirect:/oscarReport/ViewReportDemographicReport";
    }

    @GetOrPostMapping("/report/DemographicSetEdit")
    @RequiresPrivilege("_report")
    public String showMembers(@RequestParam(required = false) String patientSet, LoggedInInfo user,
            HttpServletRequest request, Model model) {
        List<PatientSetService.Member> members = patientSets.members(user, patientSet);
        model.addAttribute("setName", patientSet);
        model.addAttribute("members", members);
        model.addAttribute("providerNames", providerNames(members, request.getSession(false)));
        return chooseSet(model);
    }

    @PostMapping(value = "/report/SetEligibility", params = "!delete")
    @RequiresPrivilege(value = "_report", level = SecurityInfoManager.WRITE)
    public String markNotEligible(@RequestParam String setName, @RequestParam(required = false) List<Integer> demoNo,
            LoggedInInfo user, Model model) {
        if (demoNo != null) {
            requireAccess(user, demoNo);
            patientSets.markNotEligible(setName, demoNo);
        }
        return chooseSet(model);
    }

    @PostMapping("/report/DemographicSetRemovePatients")
    @RequiresPrivilege(value = "_report", level = SecurityInfoManager.WRITE)
    public String remove(@RequestParam String setName, @RequestParam(required = false) List<Integer> demoNo,
            LoggedInInfo user, Model model) {
        if (demoNo != null) {
            requireAccess(user, demoNo);
            patientSets.remove(setName, demoNo);
        }
        return chooseSet(model);
    }

    /** One patient whose record is closed to the user, or who is outside the user's team or site, refuses the whole form. */
    private void requireAccess(LoggedInInfo user, List<Integer> demographicNos) {
        Set<Integer> chosen = new LinkedHashSet<>(demographicNos);
        if (!chosen.stream().allMatch(patient -> rights.hasPrivilege(user, "_report", SecurityInfoManager.WRITE, String.valueOf(patient)))) {
            throw new SecurityException("missing required sec object (_report)");
        }
        if (!cohortAccessResolver.filterAllowedDemographics(user, chosen).containsAll(chosen)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }
    }

    private String chooseSet(Model model) {
        model.addAttribute("setNames", patientSets.names());
        return "oscarReport/demographicSetEdit";
    }

    @GetMapping(value = "/demographic/ViewDemographicCohort", params = "!setName")
    @RequiresPrivilege(value = "_demographic", level = SecurityInfoManager.WRITE)
    public String showSetsOfPatient(@RequestParam("demographic_no") Integer demographicNo, Model model) {
        model.addAttribute("demographicNo", demographicNo);
        model.addAttribute("currentSets", patientSets.namesFor(demographicNo));
        model.addAttribute("setNames", patientSets.names());
        return "demographic/demographicCohort";
    }

    /** Puts the patient into a set, a new one or one of the list. Without a name it only shows the page again. */
    @PostMapping("/demographic/DemographicCohortAddPatient")
    @RequiresPrivilege(value = "_demographic", level = SecurityInfoManager.WRITE)
    public String addToSetOfPage(@RequestParam("demographic_no") Integer demographicNo, @RequestParam String setName,
            LoggedInInfo user, Model model) {
        if (!setName.isBlank()) {
            Demographic patient = patients.getDemographic(user, String.valueOf(demographicNo));
            if (patient == null) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND);
            }
            add(setName, List.of(demographicNo));
            model.addAttribute("savedPatient", patient);
            model.addAttribute("savedSet", setName);
        }
        return showSetsOfPatient(demographicNo, model);
    }

    /** The same for a small window, which closes afterwards. */
    @PostMapping("/demographic/ViewAddDemoToPatientSet")
    @RequiresPrivilege(value = "_demographic", level = SecurityInfoManager.WRITE)
    public String addToSet(@RequestParam Integer demoNo, @RequestParam String patientSet) {
        add(patientSet, List.of(demoNo));
        return "redirect:/close.html";
    }

    private void add(String setName, List<Integer> demographicNos) {
        if (!PatientSetService.isName(setName)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        patientSets.add(setName, demographicNos);
    }

    private static Map<String, String> providerNames(List<PatientSetService.Member> members, HttpSession session) {
        if (members == null || session == null
                || !(session.getAttribute("providerBean") instanceof Properties props)) {
            return Map.of();
        }
        Map<String, String> names = new HashMap<>();
        for (PatientSetService.Member member : members) {
            if (member.patient() != null && member.patient().getProviderNo() != null) {
                String providerNo = member.patient().getProviderNo();
                String name = props.getProperty(providerNo);
                if (name != null) {
                    names.put(providerNo, name);
                }
            }
        }
        return names;
    }
}
