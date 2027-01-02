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
 * Modifications by CARLOS Contributors, 2026: rewritten from Contact2Action.java.
 */
package io.github.carlos_emr.carlos.commn.web;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.lang3.StringUtils;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.method.HandlerMethod;

import io.github.carlos_emr.carlos.app.mvc.IncidentLog;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.commn.model.DemographicContact;
import io.github.carlos_emr.carlos.commn.service.PatientContactService;
import io.github.carlos_emr.carlos.demographic.pageUtil.HealthCareTeamDisplayViewModelAssembler;
import io.github.carlos_emr.carlos.demographic.pageUtil.ManageContactsViewModelAssembler;
import io.github.carlos_emr.carlos.demographic.pageUtil.ManageHealthCareTeamViewModelAssembler;
import io.github.carlos_emr.carlos.demographic.pageUtil.PersonalContactRowViewModel;
import io.github.carlos_emr.carlos.demographic.pageUtil.ProContactRowViewModel;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;

/**
 * The contacts of a patient: the window with both lists, and the health care team in the master record.
 *
 * @since 2026-12-29
 */
@Controller
@RequiresSignIn("checks _demographic for the patient")
public class PatientContactsController {

    private static final int MOST_ROWS = 1000;
    private static final String DEMOGRAPHIC = "_demographic";
    /** The team panel takes its new list out of the master record. */
    private static final String MASTER_RECORD = "forward:/demographic/DemographicEdit";

    private final PatientContactService contacts;
    private final SecurityInfoManager security;
    private final ManageHealthCareTeamViewModelAssembler teamEditor;
    private final HealthCareTeamDisplayViewModelAssembler teamDisplay;
    private final ManageContactsViewModelAssembler manageContacts;

    public PatientContactsController(PatientContactService contacts, SecurityInfoManager security,
            ManageHealthCareTeamViewModelAssembler teamEditor,
            HealthCareTeamDisplayViewModelAssembler teamDisplay,
            ManageContactsViewModelAssembler manageContacts) {
        this.contacts = contacts;
        this.security = security;
        this.teamEditor = teamEditor;
        this.teamDisplay = teamDisplay;
        this.manageContacts = manageContacts;
    }

    @GetMapping(value = "/demographic/Contact", params = {"method!=addContact", "method!=addProContact",
            "method!=editContact", "method!=editHealthCareTeam", "method!=editProContact", "method!=removeContact",
            "method!=saveContact", "method!=saveManage", "method!=saveProContact", "method!=searchAllContacts",
            "method!=viewContact", "postMethod!=ajax"})
    public String showContacts(@RequestParam("demographic_no") int patient, LoggedInInfo user,
            HttpServletRequest request, Model model) {
        requireRecord(user, patient, SecurityInfoManager.READ);
        List<DemographicContact> personal = contacts.contacts(user, patient, DemographicContact.CATEGORY_PERSONAL);
        List<DemographicContact> professional = contacts.contacts(user, patient, DemographicContact.CATEGORY_PROFESSIONAL);
        model.addAttribute("demographic_no", patient);
        model.addAttribute("contacts", personal);
        model.addAttribute("procontacts", professional);
        model.addAttribute("page", manageContacts.assemble(
                request.getContextPath(), patient, personal, professional, LocaleUtils.resolveBundleLocale(request)));
        return "demographic/ManageContacts";
    }

    /** One empty row, which the script of the window puts at the end of the list. */
    @GetMapping("/demographic/ViewContact")
    @RequiresPrivilege("_demographic")
    public String addPersonalRow(@RequestParam(required = false) String id,
            @RequestParam(required = false) String search, Model model) {
        model.addAttribute("page", PersonalContactRowViewModel.of(id, search));
        return "demographic/contact";
    }

    @GetMapping("/demographic/ViewProContact")
    @RequiresPrivilege("_demographic")
    public String addProfessionalRow(@RequestParam(required = false) String id,
            @RequestParam(required = false) String search, Model model) {
        model.addAttribute("page", ProContactRowViewModel.of(id, search));
        return "demographic/procontact";
    }

    /** Saves both lists. The window sends every row, and the ids of those that the user took off. */
    @PostMapping("/demographic/ContactSaveList")
    public String saveList(@RequestParam("demographic_no") int patient, LoggedInInfo user, HttpServletRequest request) {
        requireRecord(user, patient, SecurityInfoManager.WRITE);
        List<Integer> removed = Stream.of("contact.delete", "procontact.delete").map(request::getParameterValues)
                .filter(Objects::nonNull).flatMap(Arrays::stream).map(Integer::valueOf).toList();
        contacts.saveLists(user, patient, rows(request, "contact"), rows(request, "procontact"), removed);
        return "demographic/close";
    }

    private static List<PatientContactService.Entry> rows(HttpServletRequest request, String list) {
        int count = Integer.parseInt(request.getParameter(list + "_num"));
        if (count < 0 || count > MOST_ROWS) throw new IllegalArgumentException("Invalid number of contacts");
        return IntStream.rangeClosed(1, count).mapToObj(number -> list + "_" + number + ".")
                // Nothing is sent of a row that was taken off, and 0 as long as no contact was chosen.
                .filter(row -> !StringUtils.defaultIfBlank(request.getParameter(row + "contactId"), "0").equals("0"))
                .map(row -> row(request, row)).toList();
    }

    private static PatientContactService.Entry row(HttpServletRequest request, String row) {
        int id = Integer.parseInt(request.getParameter(row + "id"));
        if (id < 0) throw new IllegalArgumentException("Invalid number of a stored contact");
        return new PatientContactService.Entry(id, id == 0 ? Integer.valueOf(request.getParameter(row + "type")) : null,
                request.getParameter(row + "contactId"), request.getParameter(row + "role"),
                request.getParameter(row + "note"), request.getParameter(row + "sdm") != null,
                request.getParameter(row + "ec") != null,
                ContactConsentParser.parse(request.getParameter(row + "consentToContact")),
                !"0".equals(request.getParameter(row + "active")));
    }

    @GetMapping("/demographic/ViewDisplayHealthCareTeam")
    public String showTeam(@RequestParam("demographicNo") String patient, LoggedInInfo user, Model model) {
        PatientRecordAccess.require(security, user, patient, DEMOGRAPHIC, SecurityInfoManager.READ);
        model.addAttribute("teamDisplay", teamDisplay.assemble(patient));
        return "demographic/displayHealthCareTeam";
    }

    @GetMapping("/demographic/ViewManageHealthCareTeam")
    public String editTeam(@RequestParam("demographicNo") String patient, LoggedInInfo user, Model model) {
        PatientRecordAccess.require(security, user, patient, DEMOGRAPHIC, SecurityInfoManager.WRITE);
        model.addAttribute("teamEditor", teamEditor.assemble(patient));
        return "demographic/manageHealthCareTeam";
    }

    /** @param id the member whose role changes, 0 to add one */
    @PostMapping("/demographic/ContactSaveTeamMember")
    public String saveTeamMember(@RequestParam("demographic_no") int patient, @RequestParam int id,
                                 @RequestParam int type, @RequestParam String contactId,
                                 @RequestParam(defaultValue = "") String role, LoggedInInfo user) {
        requireRecord(user, patient, SecurityInfoManager.WRITE);
        if (id == 0) {
            contacts.addTeamMember(user, patient, type, contactId, role);
        } else {
            contacts.changeTeamRole(user, patient, id, contactId, role);
        }
        return MASTER_RECORD;
    }

    @PostMapping("/demographic/ContactRemove")
    public String removeContact(@RequestParam("demographic_no") int patient, @RequestParam int id, LoggedInInfo user) {
        requireRecord(user, patient, SecurityInfoManager.WRITE);
        contacts.remove(patient, id);
        return MASTER_RECORD;
    }

    private void requireRecord(LoggedInInfo user, int patient, String right) {
        PatientRecordAccess.require(security, user, Integer.toString(patient), DEMOGRAPHIC, right);
    }

    /** A number that is none, or a contact that its list cannot hold. */
    @ExceptionHandler
    public void unusableEntry(IllegalArgumentException failure, HandlerMethod handler, HttpServletRequest request,
                              HttpServletResponse response) throws IOException {
        IncidentLog.expected(failure, handler, request);
        response.sendError(HttpServletResponse.SC_BAD_REQUEST);
    }

    /** Somebody else removed the team member, or the panel shows another contact than the stored one. */
    @ExceptionHandler
    public void outdatedPanel(OptimisticLockingFailureException failure, HandlerMethod handler,
                              HttpServletRequest request, HttpServletResponse response) throws IOException {
        IncidentLog.expected(failure, handler, request);
        response.sendError(HttpServletResponse.SC_CONFLICT);
    }
}
