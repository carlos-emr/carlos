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

import java.io.IOException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.commn.model.EForm;
import io.github.carlos_emr.carlos.eform.EFormNotice;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import io.github.carlos_emr.carlos.utility.SafeEncode;


import org.apache.commons.lang3.StringUtils;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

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
@PageController
public class OpenEFormByNameController extends PageSupport {

    /** Result that renders the {@link EFormNotice} page; see {@code struts-eform.xml}. */
    static final String NOTICE = "notice";

    static final String TITLE_KEY = "eform.openByName.title";
    static final String NOT_INSTALLED_KEY = "eform.openByName.notInstalled";
    static final String NO_FORM_NAME_KEY = "eform.openByName.noFormName";
    static final String NO_PATIENT_KEY = "eform.openByName.noPatient";
    /** Says the form the clinician just saved is safe: this route is reached seconds after a save. */
    static final String ALREADY_SAVED_KEY = "eform.openByName.alreadySaved";

    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();


    private final SecurityInfoManager securityInfoManager;
    private final EFormDao eformDao;

    public OpenEFormByNameController(SecurityInfoManager securityInfoManager, EFormDao eformDao) {
        this.securityInfoManager = securityInfoManager;
        this.eformDao = eformDao;
    }

    // FindSecBugs UNVALIDATED_REDIRECT: redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL.
    // The OSCAR 19 Rourke Baby Record opens the next well-baby form at the .do address.
    @RequestMapping(path = {"/eform/efmOpenEformByName", "/eform/efmOpenEformByName.do"},
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "notice", view = "/WEB-INF/jsp/eform/efmNotice.jsp")
    @SuppressFBWarnings(value = "UNVALIDATED_REDIRECT", justification = "redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL")
    public String execute() throws IOException {
        String eform_name = request.getParameter("eform_name");
        String demographic_no = request.getParameter("demographic_no");

        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_eform", "w", null)) {
            throw new SecurityException("missing required sec object (_eform)");
        }

        if (StringUtils.isBlank(eform_name)) {
            return unavailable(HttpServletResponse.SC_BAD_REQUEST, NO_FORM_NAME_KEY, null);
        }

        EForm eform = eformDao.findByName(eform_name);
        if (eform == null) {
            return unavailable(HttpServletResponse.SC_NOT_FOUND, NOT_INSTALLED_KEY, eform_name);
        }

        // A positive whole number in canonical form, or the notice: missing, non-numeric, zero and
        // negative values name no patient. Whether the number is on file is decided by the add
        // page this redirects to, which checks the caller's access to that record.
        String demoNo = PatientRecordAccess.canonicalizePositiveDemographicNo(demographic_no);
        if (demoNo == null) {
            return unavailable(HttpServletResponse.SC_BAD_REQUEST, NO_PATIENT_KEY, eform_name);
        }

        // Use context path only — avoids host-header spoofing via getRequestURL()
        response.sendRedirect(request.getContextPath()
                + "/eform/efmformadd_data?fid=" + SafeEncode.forUriComponent(eform.getId().toString())
                + "&demographic_no=" + SafeEncode.forUriComponent(demoNo));
        // The redirect is the whole response: a null or named result here could let Struts write a
        // page after it (see "Direct Responses" in CLAUDE.md).
        return NONE;
    }

    /**
     * Answers a request that cannot open a form with a readable page instead of a redirect.
     *
     * @param status     the HTTP status the page is served with
     * @param messageKey resource key of the explanation
     * @param formName   the requested form name, or {@code null} when none was given
     * @return {@link #NOTICE}
     */
    private String unavailable(int status, String messageKey, String formName) {
        EFormNotice.describe(request, response, status, TITLE_KEY, messageKey, formName, ALREADY_SAVED_KEY);
        return NOTICE;
    }
}
