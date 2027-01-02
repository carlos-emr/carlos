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
package io.github.carlos_emr.carlos.prescript.web;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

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
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.RxPatientData;
import io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSearchDrugViewModelAssembler;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBeanResolver;
import io.github.carlos_emr.carlos.prescript.util.RxProfileViews;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Finding a patient and opening the prescribing page for this patient. Each patient has a workspace of their own in the
 * session, so a second window with another patient keeps its unsaved prescriptions (#3875).
 *
 * @since 2026-12-31
 */
@Controller
public class PatientSelectionController {

    private static final String PATIENT_UNAVAILABLE = "rx/PatientUnavailable";

    private final SecurityInfoManager securityInfoManager;
    private final DemographicManager demographics;
    private final UserPropertyDAO userProperties;
    private final RxSearchDrugViewModelAssembler searchDrugViewAssembler;

    PatientSelectionController(SecurityInfoManager securityInfoManager, DemographicManager demographics,
            UserPropertyDAO userProperties, RxSearchDrugViewModelAssembler searchDrugViewAssembler) {
        this.securityInfoManager = securityInfoManager;
        this.demographics = demographics;
        this.userProperties = userProperties;
        this.searchDrugViewAssembler = searchDrugViewAssembler;
    }

    /** The search by surname. It shows nothing about a patient; one whom the request names has to be a permitted one. */
    @GetMapping("/rx/ViewPrint")
    @RequiresPrivilege("_rx")
    public String showSearch(LoggedInInfo user, HttpServletRequest request) {
        requireRightToNamedPatient(user, request);
        return "rx/Print";
    }

    @GetMapping("/carlosrx/ViewPrint")
    @RequiresPrivilege("_rx")
    public String showSearchInCarlosRx(LoggedInInfo user, HttpServletRequest request) {
        requireRightToNamedPatient(user, request);
        return "carlosrx/Print";
    }

    /** The search with its results. The surname comes in a POST, so that it stands in no address and no access log. */
    @PostMapping("/rx/searchPatient")
    @RequiresPrivilege("_demographic")
    public String search(@RequestParam(defaultValue = "") String surname, LoggedInInfo user, Model model) {
        addResults(surname.strip(), user, model);
        return "rx/Print";
    }

    @PostMapping("/carlosrx/searchPatient")
    @RequiresPrivilege("_demographic")
    public String searchInCarlosRx(@RequestParam(defaultValue = "") String surname, LoggedInInfo user, Model model) {
        addResults(surname.strip(), user, model);
        return "carlosrx/Print";
    }

    /** The prescribing page of the patient whom the request names. */
    @GetMapping("/rx/choosePatient")
    @RequiresPrivilege("_demographic")
    public String open(LoggedInInfo user, HttpServletRequest request) {
        return openWorkspace(user, request)
                ? searchDrugViewAssembler.prepareView(user, request, false) : PATIENT_UNAVAILABLE;
    }

    @GetMapping("/carlosrx/prescribe")
    @RequiresPrivilege("_demographic")
    public String openInCarlosRx(LoggedInInfo user, HttpServletRequest request) {
        return openWorkspace(user, request)
                ? searchDrugViewAssembler.prepareView(user, request, true) : PATIENT_UNAVAILABLE;
    }

    /** The prescribing page as it was left, for a patient whose page is open in this session. */
    @GetOrPostMapping("/rx/prescribing")
    @RequiresPrivilege("_rx")
    public String show(LoggedInInfo user, HttpServletRequest request) {
        requireOpenWorkspace(request);
        return searchDrugViewAssembler.prepareView(user, request, false);
    }

    @GetOrPostMapping("/carlosrx/prescribing")
    @RequiresPrivilege("_rx")
    public String showInCarlosRx(LoggedInInfo user, HttpServletRequest request) {
        requireOpenWorkspace(request);
        return searchDrugViewAssembler.prepareView(user, request, true);
    }

    private void requireOpenWorkspace(HttpServletRequest request) {
        if (RxRequestedPatientAccess.resolveForRead(securityInfoManager, request, "_rx", "r") == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
    }

    private void requireRightToNamedPatient(LoggedInInfo user, HttpServletRequest request) {
        int demographicNo = RxSessionBeanResolver.requestedDemographicNo(request);
        if (demographicNo == RxSessionBeanResolver.INVALID) {
            throw new SecurityException("missing required sec object (_rx)");
        }
        if (demographicNo != RxSessionBeanResolver.NOT_REQUESTED) {
            RxRequestedPatientAccess.requirePatient(securityInfoManager, user, demographicNo, "_rx", "r");
        }
    }

    private void addResults(String surname, LoggedInInfo user, Model model) {
        List<RxPatientData.Patient> found = surname.isEmpty() ? List.of()
                : demographics.searchDemographic(user, surname + ",").stream().map(RxPatientData.Patient::new).toList();
        model.addAttribute("searchPerformed", true);
        model.addAttribute("searchSurname", surname);
        model.addAttribute("searchResults", found);
    }

    /**
     * Makes the workspace of the named patient the active one and keeps the unsaved prescriptions in it.
     *
     * @return whether this patient exists; without the record no workspace is opened and none is replaced
     */
    private boolean openWorkspace(LoggedInInfo user, HttpServletRequest request) {
        // Accepts the same number sent twice, which the pages do, and refuses two different ones.
        int demographicNo = RxSessionBeanResolver.requestedDemographicNo(request);
        if (demographicNo <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        if (!securityInfoManager.hasPrivilege(user, "_rx", "r", null)) {
            throw new SecurityException("missing required sec object (_rx)");
        }
        RxRequestedPatientAccess.requirePatient(securityInfoManager, user, demographicNo, "_rx", "r");
        if (RxSessionBeanResolver.loadPatient(request, demographicNo) == null) {
            return false;
        }
        RxSessionBeanResolver.activate(request, demographicNo, user.getLoggedInProviderNo());
        rememberProfileViews(user, request.getSession());
        return true;
    }

    /** Which links above the list of drugs the provider wants to see. */
    private void rememberProfileViews(LoggedInInfo user, HttpSession session) {
        UserProperty stored = userProperties.getProp(user.getLoggedInProviderNo(), UserProperty.RX_PROFILE_VIEW);
        List<String> shown = RxProfileViews.shown(stored == null ? null : stored.getValue());
        Map<String, Boolean> views = new HashMap<>();
        RxProfileViews.ALL.forEach(view -> views.put(view, shown.contains(view)));
        // nosemgrep: tainted-session-from-http-request -- holds only the constant view names and true/false
        session.setAttribute("profileViewSpec", views);
    }
}
