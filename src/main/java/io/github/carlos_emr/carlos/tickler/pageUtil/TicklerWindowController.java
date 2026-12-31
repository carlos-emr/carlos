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

import jakarta.servlet.http.HttpServletRequest;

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
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;

/**
 * The windows of the ticklers. The pages read what they show themselves; the patient or the tickler that a link names is
 * checked before.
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

    /** What the list of one patient sends for "no patient": this word, nothing, or the 0 of an appointment without one. */
    private static final String ALL_PATIENTS = "all";
    private static final int NO_PATIENT = 0;

    private final SecurityInfoManager security;
    private final TicklerManager ticklers;
    private final TicklerAttachmentService attachments;

    public TicklerWindowController(SecurityInfoManager security, TicklerManager ticklers, TicklerAttachmentService attachments) {
        this.security = security;
        this.ticklers = ticklers;
        this.attachments = attachments;
    }

    @GetMapping("/tickler/ViewTicklerMain")
    @RequiresPrivilege(TICKLER)
    public String list() {
        return "tickler/ticklerMain";
    }

    /** The ticklers of one patient; without a patient the list is empty. */
    @GetMapping("/tickler/ViewTicklerDemoMain")
    @RequiresPrivilege(value = TICKLER, level = SecurityInfoManager.WRITE)
    public String listOfPatient(@RequestParam(name = "demoview", required = false) List<String> patients, LoggedInInfo user,
            Model model) {
        openFor(chosenPatient(patients), SecurityInfoManager.READ, user, model);
        return "tickler/ticklerDemoMain";
    }

    /** A tickler that does not exist is answered like one that the user may not open. */
    @GetMapping("/tickler/ViewTicklerEdit")
    @RequiresPrivilege(value = TICKLER, level = SecurityInfoManager.WRITE)
    public String edit(@RequestParam("tickler_no") int number, LoggedInInfo user, Model model) {
        Tickler tickler = ticklers.getTickler(user, number);
        if (tickler == null || tickler.getDemographicNo() == null || tickler.getDemographicNo() <= NO_PATIENT) {
            throw new SecurityException("Tickler is not available");
        }
        PatientRecordAccess.require(security, user, tickler.getDemographicNo().toString(), TICKLER, SecurityInfoManager.WRITE);
        model.addAttribute("authorizedTickler", tickler);
        return "tickler/ticklerEdit";
    }

    @GetMapping("/tickler/ViewTicklerSuggestedText")
    @RequiresPrivilege(value = TICKLER, level = SecurityInfoManager.WRITE)
    public String suggestedTexts() {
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
        return NEW_TICKLER;
    }

    /**
     * The form for a new tickler about a document, a lab result or a report. The link of a document names a patient by
     * number, and that patient stays only when the document is theirs, as when it is attached (#4839).
     */
    @GetMapping("/tickler/ForwardDemographicTickler")
    @RequiresPrivilege(value = TICKLER, level = SecurityInfoManager.UPDATE)
    public String createAbout(@RequestParam(name = "demographic_no", required = false) String patient,
            @RequestParam(required = false) String docType, @RequestParam(required = false) String docId, LoggedInInfo user,
            Model model) {
        if (StringUtils.isNotBlank(patient) && TicklerAttachmentParameters.fromLegacyDocType(docType) == DocumentType.DOC
                && !isDocumentOf(patient, docId, user)) {
            model.addAttribute(PATIENT_DROPPED_FOR_DOCUMENT, true);
        }
        return NEW_TICKLER;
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
