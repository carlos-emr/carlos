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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.eform.actions;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.eform.SavedEFormAccess;
import io.github.carlos_emr.carlos.eform.actions.EFormResultPageComposer.StoredEForm;
import io.github.carlos_emr.carlos.eform.util.EFormRenderApproval;
import io.github.carlos_emr.carlos.eform.util.EFormRenderApprovalService;
import io.github.carlos_emr.carlos.eform.util.EFormRenderApprovalService.Operation;
import io.github.carlos_emr.carlos.eform.util.EFormRenderMessage;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.commons.lang3.StringUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

/**
 * Makes the PDF of a stored eForm after the user has agreed to what it leaves out, or after the renderer was busy. The
 * consent is good once, for a short time, and only for this user, session, form, patient and operation; anything else that
 * is missing asks again.
 */
@Controller
public class ApprovedEFormPdfController {

    private static final String EFORMS = "_eform";

    private final SecurityInfoManager security;
    private final EFormDataDao storedForms;
    private final EFormRenderApprovalService approvals;
    private final EFormResultPageComposer results;

    public ApprovedEFormPdfController(SecurityInfoManager security, EFormDataDao storedForms,
            EFormRenderApprovalService approvals, EFormResultPageComposer results) {
        this.security = security;
        this.storedForms = storedForms;
        this.approvals = approvals;
        this.results = results;
    }

    /** Files the PDF with the documents of the patient; the window closes after that. */
    @PostMapping("/eform/saveEFormAsEDoc")
    @RequiresSignIn("checks _eform for the patient of the stored form")
    public String addToDocuments(@RequestParam int fdid, @RequestParam int demographicNo,
            @RequestParam(required = false) String renderApproval, LoggedInInfo user, HttpServletRequest request,
            HttpServletResponse response) {
        EFormData form = storedForm(fdid, demographicNo);
        requireRight(user, SecurityInfoManager.UPDATE, demographicNo);
        requirePatientAndRole(user, form, demographicNo);
        EFormRenderApproval approval = StringUtils.isBlank(renderApproval) ? null
                : consume(request, user, fdid, demographicNo, Operation.EDOC, renderApproval);
        if (approval == null) {
            return results.fail(request, EFormRenderMessage.EDOC_APPROVAL_EXPIRED.text(request));
        }
        String unfiled = results.addToDocuments(request, response, user, stored(form, fdid, approval, true));
        return unfiled == null ? results.close(request) : unfiled;
    }

    /** @param autoClose {@code true} for a form that was submitted with its PDF: its window closes after the download */
    @PostMapping("/eform/downloadEFormPdf")
    @RequiresSignIn("checks _eform for the patient of the stored form")
    public String download(@RequestParam int fdid, @RequestParam int demographicNo,
            @RequestParam(required = false) String renderApproval, @RequestParam(required = false) String autoClose,
            LoggedInInfo user, HttpServletRequest request, HttpServletResponse response) {
        EFormData form = storedForm(fdid, demographicNo);
        requireRight(user, SecurityInfoManager.READ, demographicNo);
        requirePatientAndRole(user, form, demographicNo);
        EFormRenderApproval approval = consume(request, user, fdid, demographicNo, Operation.DOWNLOAD, renderApproval);
        if (renderApproval != null && approval == null) {
            // The list of omissions takes time to read, so this is no fault of the form.
            return results.fail(request, EFormRenderMessage.DOWNLOAD_APPROVAL_EXPIRED.text(request));
        }
        return results.download(request, response, user, stored(form, fdid, approval, "true".equals(autoClose)));
    }

    private void requirePatientAndRole(LoggedInInfo user, EFormData form, int demographicNo) {
        if ((!form.isPatientIndependent() || demographicNo > 0)
                && !security.isAllowedAccessToPatientRecord(user, demographicNo)) {
            throw new SecurityException("Patient record access denied");
        }
        SavedEFormAccess.requireRole(security, user, form);
    }

    private EFormData storedForm(int fdid, int patient) {
        EFormData form = storedForms.find(fdid);
        if (form == null || form.getDemographicId() == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        if (form.getDemographicId() != patient) {
            throw new SecurityException("Patient record access denied");
        }
        return form;
    }

    private void requireRight(LoggedInInfo user, String level, int patient) {
        if (!security.hasPrivilege(user, EFORMS, level, String.valueOf(patient))) {
            throw new SecurityException("missing required sec object (_eform)");
        }
    }

    private EFormRenderApproval consume(HttpServletRequest request, LoggedInInfo user, int fdid, int patient,
            Operation operation, String token) {
        return approvals.consume(request, user, fdid, String.valueOf(patient), operation, token);
    }

    private static StoredEForm stored(EFormData form, int fdid, EFormRenderApproval approval, boolean closes) {
        return new StoredEForm(fdid, form.getDemographicId(),
                form.getFormId() == null ? null : String.valueOf(form.getFormId()), approval, closes);
    }
}
