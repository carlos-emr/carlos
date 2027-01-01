/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2023. Magenta Health. All Rights Reserved.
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
 * This software was written for
 * Magenta Health
 * Toronto, Ontario, Canada
 */
package io.github.carlos_emr.carlos.documentManager.actions;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;

import org.apache.commons.lang3.math.NumberUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.documentManager.DocumentListAccess;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.documentManager.data.AttachmentLabResultData;
import io.github.carlos_emr.carlos.eform.EFormUtil;
import io.github.carlos_emr.carlos.encounter.data.EctFormData;
import io.github.carlos_emr.carlos.form.engine.history.HistoryUnavailable;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMUtil;
import io.github.carlos_emr.carlos.managers.FormsManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Lets the user choose what to attach to a consultation request, an eForm or a tickler. The answer is a part of a page,
 * which these three load into a window of their own.
 *
 * <p>Whoever may read the consultation, eForm or tickler of the patient may open it. Each kind of record is listed only
 * for a user who may read that kind for the patient.</p>
 *
 * @since 2026-12-31
 */
@Controller
public class AttachmentPickerController {
    private static final Logger logger = MiscUtils.getLogger();

    private static final String PICKER = "documentManager/attachDocument";
    private static final String CONSULTATIONS = "_con";
    private static final String EFORMS = "_eform";
    private static final String TICKLERS = "_tickler";
    /** The preview of a form in the administration of eForms belongs to no patient. */
    private static final int NO_PATIENT_OF_PREVIEW = -1;

    private final SecurityInfoManager rights;
    private final DocumentAttachmentManager attachments;
    private final FormsManager forms;

    public AttachmentPickerController(SecurityInfoManager rights, DocumentAttachmentManager attachments,
            FormsManager forms) {
        this.rights = rights;
        this.attachments = attachments;
        this.forms = forms;
    }

    /** @param demographicNo not there while the consultation request has no patient yet: the lists are empty then */
    @GetMapping("/chooseConsultationAttachments")
    @RequiresSignIn("checks _con for the patient, and for each list the right to that kind of record")
    public String chooseForConsultation(@RequestParam(defaultValue = "0") int demographicNo, LoggedInInfo user,
            HttpServletRequest request, Model model) {
        model.addAttribute("bundleLocale", LocaleUtils.resolveBundleLocale(request));
        if (demographicNo < 0) {
            throw noSuchPatient();
        }
        if (demographicNo == 0) {
            return showNothing(CONSULTATIONS, demographicNo, user, model);
        }
        showRecords(CONSULTATIONS, demographicNo, user, model);
        model.addAttribute("allEForms", currentEForms(demographicNo, user));
        return PICKER;
    }

    /** @param fdid the open eForm, which cannot be attached to itself */
    @GetMapping("/chooseEFormAttachments")
    @RequiresSignIn("checks _eform for the patient, and for each list the right to that kind of record")
    public String chooseForEForm(@RequestParam(defaultValue = "0") int demographicNo,
            @RequestParam(required = false) String fdid, LoggedInInfo user, HttpServletRequest request, Model model) {
        model.addAttribute("bundleLocale", LocaleUtils.resolveBundleLocale(request));
        if (demographicNo < NO_PATIENT_OF_PREVIEW) {
            throw noSuchPatient();
        }
        if (demographicNo <= 0) {
            return showNothing(EFORMS, demographicNo, user, model);
        }
        showRecords(EFORMS, demographicNo, user, model);
        // A form that has not been saved yet has no number, or a word instead of one.
        model.addAttribute("allEForms",
                attachments.getAllEFormsExpectFdid(user, demographicNo, NumberUtils.toInt(fdid, 0)));
        return PICKER;
    }

    @GetMapping("/chooseTicklerAttachments")
    @RequiresSignIn("checks _tickler for the patient, and for each list the right to that kind of record")
    public String chooseForTickler(@RequestParam int demographicNo, LoggedInInfo user, HttpServletRequest request,
            Model model) {
        model.addAttribute("bundleLocale", LocaleUtils.resolveBundleLocale(request));
        if (demographicNo <= 0) {
            throw noSuchPatient();
        }
        showRecords(TICKLERS, demographicNo, user, model);
        model.addAttribute("allEForms", currentEForms(demographicNo, user));
        return PICKER;
    }

    private static ResponseStatusException noSuchPatient() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST);
    }

    private String showNothing(String securityObject, int patient, LoggedInInfo user, Model model) {
        require(user, securityObject, null);
        describe(securityObject, String.valueOf(patient), false, model);
        model.addAttribute("canReadLabs", false);
        for (String list : List.of("allDocuments", "allHRMDocuments", "allLabsSortedByVersions", "allForms", "allEForms")) {
            model.addAttribute(list, List.of());
        }
        return PICKER;
    }

    private static void describe(String securityObject, String patient, boolean canManage, Model model) {
        model.addAttribute("demographicNo", patient);
        model.addAttribute("attachmentSecurityObject", securityObject);
        model.addAttribute("canManageAttachments", canManage);
    }

    private void showRecords(String securityObject, int demographicNo, LoggedInInfo user, Model model) {
        if (!rights.isAllowedAccessToPatientRecord(user, demographicNo)) {
            throw new SecurityException("Patient record access denied");
        }
        String patient = String.valueOf(demographicNo);
        require(user, securityObject, patient);
        describe(securityObject, patient,
                rights.hasPrivilege(user, securityObject, SecurityInfoManager.WRITE, patient), model);

        model.addAttribute("allDocuments", documents(patient, user));
        model.addAttribute("allHRMDocuments", hospitalReports(patient, user));
        // The page needs this answer also when there are no results: it says so only to a user who may know it.
        boolean canReadLabs = mayRead(user, "_lab", patient);
        model.addAttribute("canReadLabs", canReadLabs);
        List<AttachmentLabResultData> labs = canReadLabs
                ? attachments.getAllLabsSortedByVersions(user, patient) : List.of();
        model.addAttribute("allLabsSortedByVersions", labs);
        showForms(demographicNo, user, model);
    }

    private List<EDoc> documents(String patient, LoggedInInfo user) {
        if (!mayRead(user, "_edoc", patient) || !mayRead(user, "_edoc", null)) {
            return List.of();
        }
        return DocumentListAccess.readableDocuments(user, rights, EDocUtil.listDocs(user, "demographic", patient, null,
                EDocUtil.PRIVATE, EDocUtil.EDocSort.OBSERVATIONDATE));
    }

    private List<HashMap<String, ? extends Object>> hospitalReports(String patient, LoggedInInfo user) {
        return mayRead(user, "_hrm", patient)
                ? HRMUtil.listHRMDocuments(user, "report_date", false, patient, true) : List.of();
    }

    private List<EFormData> currentEForms(int demographicNo, LoggedInInfo user) {
        return mayRead(user, EFORMS, String.valueOf(demographicNo))
                ? EFormUtil.listPatientEformsCurrent(demographicNo, true) : List.of();
    }

    /** A form that cannot be read is replaced by a warning. The rest of the window stays usable. */
    private void showForms(int demographicNo, LoggedInInfo user, Model model) {
        List<EctFormData.PatientForm> readable = new ArrayList<>();
        String warning = null;
        if (mayRead(user, "_form", String.valueOf(demographicNo))) {
            try {
                List<EctFormData.PatientForm> found =
                        forms.getEncounterFormsbyDemographicNumber(user, demographicNo, false, true);
                for (EctFormData.PatientForm form : found == null ? List.<EctFormData.PatientForm>of() : found) {
                    if (form.problem == null) {
                        readable.add(form);
                    } else if (warning == null) {
                        warning = form.problem;
                    }
                }
            } catch (HistoryUnavailable unavailable) {
                logger.warn("Encounter forms unavailable for attachment picker (state={})",
                        unavailable.problem().state());
                warning = unavailable.problem().clinical();
            }
        }
        model.addAttribute("allForms", readable);
        if (warning != null && !warning.isBlank()) {
            model.addAttribute("formsUnavailableWarning", warning);
        }
    }

    private boolean mayRead(LoggedInInfo user, String securityObject, String patient) {
        return rights.hasPrivilege(user, securityObject, SecurityInfoManager.READ, patient);
    }

    private void require(LoggedInInfo user, String securityObject, String patient) {
        if (!mayRead(user, securityObject, patient)) {
            throw new SecurityException("missing required sec object (" + securityObject + ")");
        }
    }
}
