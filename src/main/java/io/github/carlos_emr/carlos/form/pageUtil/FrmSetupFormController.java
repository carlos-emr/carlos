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

package io.github.carlos_emr.carlos.form.pageUtil;

import java.util.*;
import java.util.regex.Pattern;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.EncounterFormDao;
import io.github.carlos_emr.carlos.commn.model.EncounterForm;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.encounter.pageUtil.EncounterPatientContext;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;

/*
 * @Author: Ivy Chan
 * @Company: iConcept Technologes Inc.
 * @Created on: October 31, 2004
 */
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

@PageController
public final class FrmSetupFormController extends PageSupport {
    private transient HttpServletRequest request = CurrentRequest.getRequest();
    private transient HttpServletResponse response = CurrentRequest.getResponse();

    private final transient SecurityInfoManager securityInfoManager;
    private final transient EncounterFormDao encounterFormDao;
    private final transient SetupFormPageService setupForms;

    public FrmSetupFormController(SecurityInfoManager securityInfoManager, EncounterFormDao encounterFormDao,
            SetupFormPageService setupForms) {
        this.securityInfoManager = securityInfoManager;
        this.encounterFormDao = encounterFormDao;
        this.setupForms = setupForms;
    }

    // Pattern to validate form names - only alphanumeric characters and underscores allowed
    private static final Pattern VALID_FORM_NAME_PATTERN = Pattern.compile("^[a-zA-Z0-9_]+$");

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    // FindSecBugs PATH_TRAVERSAL_IN: path validated for directory containment via PathValidationUtils before use
    // FindSecBugs UNVALIDATED_REDIRECT: redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL.
    // FindSecBugs HRS_REQUEST_PARAMETER_TO_HTTP_HEADER: formName reaches the redirect Location header, but only after isAllowedSetupFormName() has matched it against VALID_FORM_NAME_PATTERN (^[a-zA-Z0-9_]+$) and returned 400 otherwise, so CR/LF can never reach the header.
    @RequestMapping(path = "/form/SetupForm", method = {RequestMethod.GET, RequestMethod.POST})
    @SuppressFBWarnings(value = {"IMPROPER_UNICODE", "PATH_TRAVERSAL_IN", "UNVALIDATED_REDIRECT", "HRS_REQUEST_PARAMETER_TO_HTTP_HEADER"}, justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision; and path validated for directory containment via PathValidationUtils before use. UNVALIDATED_REDIRECT: redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL. HRS_REQUEST_PARAMETER_TO_HTTP_HEADER: formName is allowlisted against ^[a-zA-Z0-9_]+$ before the redirect, so it cannot carry CR/LF")
    public String execute() throws Exception {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        final String demo;
        final String formId;
        try {
            demo = EncounterPatientContext.requireDemographicNo(request);
            formId = requireFormId(request);
        } catch (IllegalArgumentException invalidContext) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid form patient or record");
            return NONE;
        }
        PatientRecordAccess.require(securityInfoManager, loggedInInfo, demo, "_demographic", "w");
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_form", "r", demo)) {
            throw new SecurityException("missing required sec object (_form)");
        }

        /**
         * To create a new form which can write to measurement, you need to ...
         * Create a xml file with all the measurement types named <formName>.xml (check form/VTForm.xml as an example)
         * Create a new jsp file named <formName>.jsp (check form/formVT.jsp)
         * Create a new table named form<formName> which include the name of all the input elements in the <formName>.jsp
         * Add the form description to encounterForm table of the database
         **/
        //System.gc();
        MiscUtils.getLogger().debug("SetupFormAction is called");
        String formName = request.getParameter("formName");
        
        // Validate formName before using it as a file stem, redirect target, or table suffix.
        if (formName == null || !isAllowedSetupFormName(formName)) {
            MiscUtils.getLogger().warn("Invalid form name attempted");
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid form name");
            return NONE;
        }

        return setupForms.show(request, response, loggedInInfo, demo, formId, formName, null);
    }

    /** Both legacy form-ID spellings must identify the same record, or a new form (0). */
    static String requireFormId(HttpServletRequest request) {
        String formId = null;
        for (String name : new String[]{"formId", "value(formId)"}) {
            String[] submitted = request.getParameterValues(name);
            if (submitted == null) continue;
            for (String value : submitted) {
                if (value == null || !value.matches("[0-9]{1,10}")) {
                    throw new IllegalArgumentException("Invalid form record");
                }
                String candidate = Integer.toString(Integer.parseInt(value));
                if (formId != null && !formId.equals(candidate)) {
                    throw new IllegalArgumentException("Conflicting form records");
                }
                formId = candidate;
            }
        }
        return formId == null ? "0" : formId;
    }

    /**
     * Validates that a form name contains only safe characters to prevent path traversal attacks.
     * Only allows alphanumeric characters and underscores.
     * 
     * @param formName The form name to validate
     * @return true if the form name is valid, false otherwise
     */
    private boolean isValidFormName(String formName) {
        if (formName == null || formName.isEmpty()) {
            return false;
        }
        
        // Check for path traversal attempts
        if (formName.contains("..") || formName.contains("/") || formName.contains("\\")) {
            return false;
        }
        
        // Only allow alphanumeric characters and underscores
        return VALID_FORM_NAME_PATTERN.matcher(formName).matches();
    }

    private boolean isAllowedSetupFormName(String formName) {
        return validateSetupFormName(formName) != null;
    }

    private String validateSetupFormName(String formName) {
        if (!isValidFormName(formName)) {
            return null;
        }

        String expectedTable = "form" + formName;
        List<EncounterForm> configuredForms = encounterFormDao.findByFormTable(expectedTable);
        for (EncounterForm configuredForm : configuredForms) {
            String formValue = configuredForm.getFormValue();
            if (isSetupFormEndpoint(formValue) && containsFormNameParameter(formValue, formName)) {
                return formName;
            }
        }
        return null;
    }

    private boolean isSetupFormEndpoint(String formValue) {
        if (formValue == null) {
            return false;
        }

        int index = formValue.indexOf("SetupForm");
        while (index >= 0) {
            boolean hasRoutePrefix = index == 0 || formValue.charAt(index - 1) == '/';
            int next = index + "SetupForm".length();
            if (formValue.startsWith(".do", next)) next += 3;
            boolean hasRouteSuffix = next == formValue.length()
                    || formValue.charAt(next) == '?'
                    || formValue.charAt(next) == '&'
                    || formValue.charAt(next) == '#';
            if (hasRoutePrefix && hasRouteSuffix) {
                return true;
            }
            index = formValue.indexOf("SetupForm", next);
        }
        return false;
    }

    private boolean containsFormNameParameter(String formValue, String formName) {
        String marker = "formName=" + formName;
        int index = formValue.indexOf(marker);
        if (index < 0) {
            return false;
        }
        if (index > 0 && formValue.charAt(index - 1) != '?' && formValue.charAt(index - 1) != '&') {
            return false;
        }
        int next = index + marker.length();
        return next == formValue.length() || formValue.charAt(next) == '&' || formValue.charAt(next) == '#';
    }
}
