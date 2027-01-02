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
 * Modifications by CARLOS Contributors, 2026: rewritten from ViewClinical2Action.java.
 */

package io.github.carlos_emr.carlos.casemgmt.web;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.chartspace.ChartViewRoute;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.demographic.NamedPatientAccess;
import io.github.carlos_emr.carlos.encounter.display.EchartCalculatorResolver;
import io.github.carlos_emr.carlos.encounter.display.EchartDisplayPreferenceResolver;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.SelectedRoleAccess;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.server.ResponseStatusException;

/**
 * The windows of a chart that show or forward a case-management view.
 *
 * <p>Performs session, privilege, and patient-lock checks before redirecting or assembling any view model so
 * unauthorized requests never render or query data (DEF-260).</p>
 */
@Controller
@RequiresPrivilege("_eChart")
public class ChartWindowController {

    private static final String USER_ROLE = "userrole";

    private final NamedPatientAccess patients;
    private final SecurityInfoManager securityInfoManager;
    private final NoteBrowserViewModelAssembler noteBrowserAssembler;
    private final SelectedRoleAccess selectedRoles;
    private final DemographicManager demographicManager;
    private final ProgramManager2 programManager2;
    private final EchartCalculatorResolver calculatorResolver;
    private final EchartDisplayPreferenceResolver preferenceResolver;
    private final SystemPreferencesDao systemPreferencesDao;
    private final GroupNoteCopies groupNoteCopies;

    /**
     * Creates the controller with patient access checking, security evaluation, and view model helpers.
     *
     * @param patients             NamedPatientAccess validates patient parameters and chart locks
     * @param securityInfoManager  SecurityInfoManager verifies module privileges
     * @param noteBrowserAssembler NoteBrowserViewModelAssembler builds {@code noteBrowser.jsp} page data
     * @param selectedRoles        SelectedRoleAccess session-selected role checks
     * @param demographicManager   DemographicManager patient and consent lookups
     * @param programManager2      ProgramManager2 active program lookups
     * @param calculatorResolver   EchartCalculatorResolver enabled calculator resolver
     * @param preferenceResolver   EchartDisplayPreferenceResolver viewer display settings
     * @param systemPreferencesDao SystemPreferencesDao clinic preference lookups
     * @param groupNoteCopies      GroupNoteCopies group note copy lookup service
     */
    @SuppressWarnings("java:S107")
    public ChartWindowController(NamedPatientAccess patients,
            SecurityInfoManager securityInfoManager,
            NoteBrowserViewModelAssembler noteBrowserAssembler,
            SelectedRoleAccess selectedRoles,
            DemographicManager demographicManager,
            ProgramManager2 programManager2,
            EchartCalculatorResolver calculatorResolver,
            EchartDisplayPreferenceResolver preferenceResolver,
            SystemPreferencesDao systemPreferencesDao,
            GroupNoteCopies groupNoteCopies) {
        this.patients = patients;
        this.securityInfoManager = securityInfoManager;
        this.noteBrowserAssembler = noteBrowserAssembler;
        this.selectedRoles = selectedRoles;
        this.demographicManager = demographicManager;
        this.programManager2 = programManager2;
        this.calculatorResolver = calculatorResolver;
        this.preferenceResolver = preferenceResolver;
        this.systemPreferencesDao = systemPreferencesDao;
        this.groupNoteCopies = groupNoteCopies;
    }

    @GetMapping("/casemgmt/ViewCaseManagementEntry")
    public String entry(HttpServletRequest request, LoggedInInfo user, Model model) {
        if (patients.require(request, user) == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        model.addAttribute("page", CaseManagementEntryViewModel.assemble(request, user, selectedRoles, groupNoteCopies));
        return "casemgmt/CaseManagementEntry";
    }

    /** The notes alone. Enforces the selected role's notes read privilege before loading patient data. */
    @GetMapping("/casemgmt/ViewChartNotes")
    public String notes(HttpServletRequest request, LoggedInInfo user, Model model) {
        Integer patientNo = patients.require(request, user);
        if (patientNo == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        HttpSession session = request.getSession(false);
        String userRole = session == null ? null : (String) session.getAttribute(USER_ROLE);
        String sessionUser = session == null ? null : (String) session.getAttribute("user");
        if (!selectedRoles.allows(user, userRole, sessionUser, "_casemgmt.notes", SecurityInfoManager.READ)) {
            return "redirect:/securityError?type=_casemgmt.notes";
        }
        String chartPatientNo = Integer.toString(patientNo);
        model.addAttribute("page", ChartNotesViewModel.assemble(
                request, user, chartPatientNo, null,
                demographicManager, programManager2, calculatorResolver, preferenceResolver, systemPreferencesDao));
        return "casemgmt/ChartNotes";
    }

    /**
     * Forwards encounter navigation to the case-management chart directly in Java without rendering {@code forward.jsp}.
     *
     * @param request HttpServletRequest carrying encounter navigation parameters
     * @param user    LoggedInInfo authenticated clinician session
     * @return String redirect destination targeting {@code /CaseManagementEntrySetUpMainEncounter}
     */
    @GetMapping("/casemgmt/ViewForward")
    public String openChart(HttpServletRequest request, LoggedInInfo user) {
        patients.require(request, user);
        LocalAddress target = LocalAddress.of("/CaseManagementEntrySetUpMainEncounter")
                .with("from", "casemgmt")
                .with("chain", "list")
                .withOptional("chartContext", ChartProgramContext.token(request));
        // An acknowledged Rx paste names its committed revision; retain the hint across this redirect.
        String selectedNote = request.getParameter("noteId");
        if (selectedNote != null && selectedNote.matches("[1-9][0-9]{0,9}")) {
            target.with("noteId", selectedNote).with("openingNote", "true");
        }
        target.with("demographicNo", valueOrEmpty(request, "demographicNo"))
                .with("providerNo", valueOrEmpty(request, "providerNo"))
                .with("reason", valueOrEmpty(request, "reason"))
                .withOptional("msgId", request.getParameter("msgId"))
                .with("reasonCode", valueOrEmpty(request, "reasonCode"))
                .with("appointmentNo", valueOrEmpty(request, "appointmentNo"))
                .with("appointmentDate", valueOrEmpty(request, "appointmentDate"))
                .with("start_time", valueOrEmpty(request, "start_time"))
                .with("apptProvider", valueOrEmpty(request, "apptProvider"))
                .with("providerview", valueOrEmpty(request, "providerview"));
        if (ChartViewRoute.notesOnlyRequested(request)) {
            target.with("chartspaceNotes", "true");
        }
        return "redirect:" + target;
    }

    /**
     * Displays the Note Browser popup after checking session, patient lock, and chart read privilege (DEF-260).
     *
     * @param request HttpServletRequest carrying {@code demographic_no} and filter parameters
     * @param user    LoggedInInfo authenticated clinician session
     * @param model   Model receiving {@code page} ({@link NoteBrowserViewModel})
     * @return String view name or redirect destination
     */
    @GetMapping("/casemgmt/ViewNoteBrowser")
    public String noteBrowser(HttpServletRequest request, LoggedInInfo user, Model model) {
        HttpSession session = request.getSession(false);
        if (session == null || session.getAttribute(USER_ROLE) == null) {
            return "redirect:/logoutPage";
        }
        Integer patientNumber = patients.require(request, user);
        String demographicId = request.getParameter("demographic_no");
        if (patientNumber == null || demographicId == null || !demographicId.matches("[0-9]+")) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        if (user == null || !securityInfoManager.isAllowedAccessToPatientRecord(user, patientNumber)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        if (!securityInfoManager.hasPrivilege(user, "_eChart", SecurityInfoManager.READ, demographicId)) {
            return "redirect:/noRights.html";
        }
        model.addAttribute("page", noteBrowserAssembler.assemble(request, user, patientNumber));
        return "casemgmt/noteBrowser";
    }

    /**
     * Displays the Client Image Manager popup for uploading or clearing a patient photo.
     *
     * @param request HttpServletRequest carrying optional {@code demographicNo}
     * @param user    LoggedInInfo authenticated clinician session
     * @param model   Model receiving {@code photoDemographicNo}
     * @return String view name or security redirect
     */
    @GetMapping("/casemgmt/ViewUploadimage")
    public String patientPhoto(HttpServletRequest request, LoggedInInfo user, Model model) {
        patients.require(request, user);
        if (!securityInfoManager.hasPrivilege(user, "_demographic", SecurityInfoManager.READ, null)) {
            return "redirect:/securityError?type=_demographic";
        }
        model.addAttribute("photoDemographicNo",
                ClientPhotoTarget.validPatientNo(request.getParameterValues("demographicNo")));
        return "casemgmt/uploadimage";
    }

    @GetMapping("/casemgmt/ViewGroupNoteSelectAction")
    public String closeGroupNote(HttpServletRequest request, LoggedInInfo user) {
        patients.require(request, user);
        return "casemgmt/groupNoteSelectAction";
    }

    @GetMapping("/casemgmt/ViewError")
    public String error(HttpServletRequest request, LoggedInInfo user) {
        patients.require(request, user);
        return "casemgmt/error";
    }

    private static String valueOrEmpty(HttpServletRequest request, String name) {
        String value = request.getParameter(name);
        return value == null ? "" : value;
    }
}
