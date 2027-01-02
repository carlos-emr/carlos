/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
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
 * Modifications by CARLOS Contributors, 2026: rewritten from ViewTicklerMain2Action.java, ViewTicklerDemoMain2Action.java, ViewTicklerEdit2Action.java, ViewTicklerSuggestedText2Action.java, ViewAddTickler2Action.java, ForwardDemographicTickler2Action.java and ViewIndex2Action.java.
 */

package io.github.carlos_emr.carlos.tickler.pageUtil;

import java.util.List;
import java.util.Locale;
import java.util.Objects;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import org.apache.commons.lang3.StringUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.demographic.PatientReadAccess;
import io.github.carlos_emr.carlos.documentManager.TicklerAttachmentService;
import io.github.carlos_emr.carlos.documentManager.data.TicklerAttachmentParameters;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;

/**
 * The windows of the ticklers. Prepares each page's immutable view model after checking the user's rights for the
 * requested patient or tickler.
 */
@Controller
public class TicklerWindowController {

    /**
     * True when the patient of a link was left out because the document that it is about is not theirs. The form for a new
     * tickler then asks for the patient.
     */
    public static final String PATIENT_DROPPED_FOR_DOCUMENT = "ticklerPatientDroppedForDocument";

    private static final String TICKLER = "_tickler";
    private static final String NEW_TICKLER = "tickler/ticklerAdd";
    private static final String PAGE = "page";

    /** What the list of one patient sends for "no patient": this word, nothing, or the 0 of an appointment without one. */
    private static final String ALL_PATIENTS = "all";
    private static final int NO_PATIENT = 0;

    private final SecurityInfoManager security;
    private final TicklerManager ticklers;
    private final TicklerAttachmentService attachments;
    private final TicklerMainViewModelAssembler mainView;
    private final TicklerDemoMainViewModelAssembler demoMainView;
    private final TicklerAddViewModelAssembler addView;
    private final TicklerEditViewModelAssembler editView;
    private final TicklerSuggestedTextViewModelAssembler suggestedTextView;

    public TicklerWindowController(SecurityInfoManager security, TicklerManager ticklers,
            TicklerAttachmentService attachments, TicklerMainViewModelAssembler mainView,
            TicklerDemoMainViewModelAssembler demoMainView, TicklerAddViewModelAssembler addView,
            TicklerEditViewModelAssembler editView, TicklerSuggestedTextViewModelAssembler suggestedTextView) {
        this.security = security;
        this.ticklers = ticklers;
        this.attachments = attachments;
        this.mainView = mainView;
        this.demoMainView = demoMainView;
        this.addView = addView;
        this.editView = editView;
        this.suggestedTextView = suggestedTextView;
    }

    @GetMapping("/tickler/ViewTicklerMain")
    @RequiresPrivilege(TICKLER)
    public String list(LoggedInInfo user, HttpServletRequest request, Model model) {
        HttpSession session = request.getSession(false);
        String userRole = session == null ? "" : Objects.toString(session.getAttribute("userrole"), "");
        TicklerMainViewModelAssembler.Params params = new TicklerMainViewModelAssembler.Params(
                request.getParameter("Submit"),
                request.getParameter("demoview"),
                request.getParameter("scheduleNav"),
                request.getParameter("providerview"),
                request.getParameter("assignedTo"),
                request.getParameter("mrpview"),
                request.getParameter("ticklerview"),
                request.getParameter("xml_vdate"),
                request.getParameter("xml_appointment_date"),
                request.getParameter("parentAjaxId"),
                request.getParameter("site"));
        Locale locale = LocaleUtils.resolveBundleLocale(request);
        model.addAttribute(PAGE, mainView.assemble(user, userRole, params, session, locale, request.getContextPath()));
        return "tickler/ticklerMain";
    }

    /** The ticklers of one patient; without a patient the list is empty. */
    @GetMapping("/tickler/ViewTicklerDemoMain")
    @RequiresPrivilege(value = TICKLER, level = SecurityInfoManager.WRITE)
    public String listOfPatient(@RequestParam(name = "demoview", required = false) List<String> patients,
            LoggedInInfo user, HttpServletRequest request, Model model) {
        int patient = chosenPatient(patients);
        openFor(patient, SecurityInfoManager.READ, user, model);
        Integer authorizedPatient = patient > NO_PATIENT ? patient : null;
        TicklerDemoMainViewModelAssembler.Params params = new TicklerDemoMainViewModelAssembler.Params(
                request.getParameter("demoview"),
                request.getParameter("ticklerview"),
                request.getParameter("xml_vdate"),
                request.getParameter("xml_appointment_date"),
                request.getParameter("parentAjaxId"),
                request.getParameter("updateParent"));
        Locale locale = LocaleUtils.resolveBundleLocale(request);
        model.addAttribute(PAGE, demoMainView.assemble(user, authorizedPatient, params,
                request.getSession(false), request.getServletContext(), locale, request.getContextPath()));
        return "tickler/ticklerDemoMain";
    }

    /** A tickler that does not exist is answered like one that the user may not open. */
    @GetMapping("/tickler/ViewTicklerEdit")
    @RequiresPrivilege(value = TICKLER, level = SecurityInfoManager.WRITE)
    public String edit(@RequestParam("tickler_no") int number, LoggedInInfo user, HttpServletRequest request,
            Model model) {
        Tickler tickler = ticklers.getTickler(user, number);
        if (tickler == null || tickler.getDemographicNo() == null || tickler.getDemographicNo() <= NO_PATIENT) {
            throw new SecurityException("Tickler is not available");
        }
        PatientRecordAccess.require(security, user, tickler.getDemographicNo().toString(), TICKLER, SecurityInfoManager.WRITE);
        model.addAttribute("authorizedTickler", tickler);
        Locale locale = LocaleUtils.resolveBundleLocale(request);
        model.addAttribute(PAGE, editView.assemble(user, tickler, request.getParameter("parentAjaxId"),
                locale, request.getContextPath()));
        return "tickler/ticklerEdit";
    }

    @GetMapping("/tickler/ViewTicklerSuggestedText")
    @RequiresPrivilege(value = TICKLER, level = SecurityInfoManager.WRITE)
    public String suggestedTexts(HttpServletRequest request, Model model) {
        Locale locale = LocaleUtils.resolveBundleLocale(request);
        model.addAttribute(PAGE, suggestedTextView.assemble(locale));
        return "tickler/ticklerSuggestedText";
    }

    /** What the address of the folder shows: that nothing is there. */
    @GetMapping("/tickler/ViewIndex")
    @RequiresPrivilege(TICKLER)
    public String nothingHere() {
        return "tickler/index";
    }

    /** The form for a new tickler. The search for its patient sends the text that was begun back to it as a POST. */
    @GetOrPostMapping("/tickler/ViewAddTickler")
    @RequiresPrivilege(value = TICKLER, level = SecurityInfoManager.WRITE)
    public String create(HttpServletRequest request, LoggedInInfo user, Model model) {
        int patient;
        try {
            patient = PatientReadAccess.requestedPatient(request, false);
        } catch (IllegalArgumentException invalid) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, null, invalid);
        }
        openFor(patient, SecurityInfoManager.WRITE, user, model);
        String authorizedPatient = patient > NO_PATIENT ? Integer.toString(patient) : null;
        addPageModel(user, false, authorizedPatient, request, model);
        return NEW_TICKLER;
    }

    /**
     * The form for a new tickler about a document, a lab result or a report. The link of a document names a patient by
     * number, and that patient stays only when the document is theirs, as when it is attached (#4839).
     */
    @GetMapping("/tickler/ForwardDemographicTickler")
    @RequiresPrivilege(value = TICKLER, level = SecurityInfoManager.UPDATE)
    public String createAbout(@RequestParam(name = "demographic_no", required = false) String patient,
            @RequestParam(required = false) String docType, @RequestParam(required = false) String docId,
            LoggedInInfo user, HttpServletRequest request, Model model) {
        boolean patientDropped = StringUtils.isNotBlank(patient)
                && TicklerAttachmentParameters.fromLegacyDocType(docType) == DocumentType.DOC
                && !isDocumentOf(patient, docId, user);
        String authorizedPatient = null;
        if (patientDropped) {
            model.addAttribute(PATIENT_DROPPED_FOR_DOCUMENT, true);
        } else {
            try {
                authorizedPatient = PatientReadAccess.authorizedOptionalPatient(request, security, user,
                        TICKLER, SecurityInfoManager.WRITE);
            } catch (IllegalArgumentException invalid) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, null, invalid);
            }
        }
        addPageModel(user, patientDropped, authorizedPatient, request, model);
        return NEW_TICKLER;
    }

    private void addPageModel(LoggedInInfo user, boolean patientDropped, String authorizedPatient,
            HttpServletRequest request, Model model) {
        TicklerAddViewModelAssembler.Params params = new TicklerAddViewModelAssembler.Params(
                request.getParameter("bFirstDisp"),
                request.getParameter("name"),
                request.getParameter("chart_no"),
                request.getParameter("parentAjaxId"),
                request.getParameter("updateParent"),
                request.getParameter("taskTo"),
                request.getParameter("priority"),
                request.getParameter("ticklerDraftPriority"),
                request.getParameter("xml_appointment_date"),
                request.getParameter("ticklerDraftDate"),
                request.getParameter("ticklerMessage"),
                request.getParameter("search_mode"),
                request.getParameter("docType"),
                request.getParameter("docId"));
        Locale locale = LocaleUtils.resolveBundleLocale(request);
        model.addAttribute(PAGE, addView.assemble(user, patientDropped, authorizedPatient, params,
                locale, request.getContextPath()));
    }

    private boolean isDocumentOf(String patient, String document, LoggedInInfo user) {
        try {
            return document != null && attachments.belongsToPatient(user, DocumentType.DOC, Integer.parseInt(document.trim()),
                    null, Integer.valueOf(patient.trim()));
        } catch (NumberFormatException _) {
            return false;
        }
    }

    /** The page takes the patient only from this attribute, so that it shows nobody else than the one checked here. */
    private void openFor(int patient, String right, LoggedInInfo user, Model model) {
        if (patient != NO_PATIENT) {
            PatientReadAccess.requirePatient(security, user, patient, TICKLER, right);
            model.addAttribute(PatientReadAccess.AUTHORIZED_PATIENT_ATTRIBUTE, Integer.toString(patient));
        }
    }

    /** All values have to mean the same patient. */
    private static int chosenPatient(List<String> values) {
        if (values == null || values.isEmpty()) return NO_PATIENT;
        List<Integer> patients = values.stream().map(TicklerWindowController::patientNumber).distinct().toList();
        if (patients.size() > 1) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        return patients.getFirst();
    }

    private static int patientNumber(String value) {
        if (StringUtils.isEmpty(value) || value.equals(ALL_PATIENTS)) return NO_PATIENT;
        try {
            if (value.matches("[0-9]+")) return Integer.parseInt(value);
        } catch (NumberFormatException tooLarge) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, null, tooLarge);
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
    }
}
