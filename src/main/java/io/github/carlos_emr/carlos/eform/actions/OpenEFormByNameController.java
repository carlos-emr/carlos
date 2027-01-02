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


package io.github.carlos_emr.carlos.eform.actions;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.commn.model.EForm;
import io.github.carlos_emr.carlos.eform.EFormNotice;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.commons.lang3.StringUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * Opens a new instance of the eForm with a given name for a patient
 * ({@code eform/efmOpenEformByName?eform_name=…&demographic_no=…}).
 *
 * <p><strong>Caller: eForms that chain to another eForm by name.</strong> The OSCAR 19 "Rourke Baby
 * Record" script ({@code rbr2014.js}) replaces its own window with this route straight after Sign
 * &amp; Save, asking for the next well-baby form ("NDDS 4 Months", "Summary Report: Well Baby
 * Visit", …). Those forms are separate packages, so at a clinic that has not installed them, or has
 * them under another name, this route is reached for a form that does not exist.</p>
 *
 * <p>That case, and a missing or unusable {@code demographic_no}, are answered with a page that says
 * so ({@link EFormNotice}). They used to redirect to {@code /eform_name_not_found},
 * {@code /demographic_no_not_provided} and {@code /demographic_no_invalid}, none of which was ever
 * mapped: the clinician landed on a bare 404 seconds after saving, which reads as a failed save.</p>
 */
@Controller
public class OpenEFormByNameController {

    static final String NOTICE = "eform/efmNotice";

    static final String TITLE_KEY = "eform.openByName.title";
    static final String NOT_INSTALLED_KEY = "eform.openByName.notInstalled";
    static final String NO_FORM_NAME_KEY = "eform.openByName.noFormName";
    static final String NO_PATIENT_KEY = "eform.openByName.noPatient";
    /** Says the form the clinician just saved is safe: this route is reached seconds after a save. */
    static final String ALREADY_SAVED_KEY = "eform.openByName.alreadySaved";

    private final EFormDao forms;

    public OpenEFormByNameController(EFormDao forms) {
        this.forms = forms;
    }

    /** The OSCAR 19 Rourke Baby Record opens the next well-baby form at the .do address. */
    @GetOrPostMapping({"/eform/efmOpenEformByName", "/eform/efmOpenEformByName.do"})
    @RequiresPrivilege(value = "_eform", level = SecurityInfoManager.WRITE)
    public String open(@RequestParam(name = "eform_name", required = false) String formName,
            @RequestParam(name = "demographic_no", required = false) String demographicNo,
            HttpServletRequest request, HttpServletResponse response) {
        if (StringUtils.isBlank(formName)) {
            return unavailable(request, response, HttpStatus.BAD_REQUEST, NO_FORM_NAME_KEY, null);
        }
        EForm form = forms.findByName(formName);
        if (form == null) {
            return unavailable(request, response, HttpStatus.NOT_FOUND, NOT_INSTALLED_KEY, formName);
        }
        // Whether the number is on file is decided by the page of the new form, which checks the access to that record.
        String patient = PatientRecordAccess.canonicalizePositiveDemographicNo(demographicNo);
        if (patient == null) {
            return unavailable(request, response, HttpStatus.BAD_REQUEST, NO_PATIENT_KEY, formName);
        }
        return "redirect:" + LocalAddress.of("/eform/efmformadd_data")
                .with("fid", form.getId()).with("demographic_no", patient);
    }

    /** Answers with a page that says why no form is opened. */
    private static String unavailable(HttpServletRequest request, HttpServletResponse response, HttpStatus status,
            String messageKey, String formName) {
        EFormNotice.describe(request, response, status.value(), TITLE_KEY, messageKey, formName, ALREADY_SAVED_KEY);
        return NOTICE;
    }
}
