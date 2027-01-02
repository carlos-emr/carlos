/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.eform.web;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.eform.EFormSubmissionGuard;
import io.github.carlos_emr.carlos.eform.data.EForm;
import io.github.carlos_emr.carlos.eform.util.LegacyMeasurementHistory;
import io.github.carlos_emr.carlos.encounter.data.EctFormData;
import io.github.carlos_emr.carlos.managers.EmailComposeManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.StringUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Prepares the rendered HTML for the eForm host pages ({@code efmformadd_data.jsp} and
 * {@code efmshowform_data.jsp}).
 *
 * <p>The returned markup intentionally contains the clinic's installed eForm HTML unencoded; callers
 * must serve it with {@code EFormContentSecurityPolicy.RENDERED_FORM} and
 * {@code X-Content-Type-Options: nosniff}.</p>
 *
 * @since 2027-01-01
 */
public final class EFormRenderedPageAssembler {

    private static final String NEW_FORM_ROUTE = "/eform/efmformadd_data";
    private static final String STORED_FORM_ROUTE = "/eform/efmshowform_data";

    private final SecurityInfoManager securityInfoManager;
    private final DocumentAttachmentManager documentAttachmentManager;
    private final EmailComposeManager emailComposeManager;

    /**
     * Creates an assembler with explicit service dependencies.
     *
     * @param securityInfoManager       SecurityInfoManager for measurement and form privilege checks
     * @param documentAttachmentManager DocumentAttachmentManager for attached documents, labs, HRM items, and forms
     * @param emailComposeManager       EmailComposeManager for email privilege and consent metadata
     */
    public EFormRenderedPageAssembler(
            SecurityInfoManager securityInfoManager,
            DocumentAttachmentManager documentAttachmentManager,
            EmailComposeManager emailComposeManager) {
        this.securityInfoManager = securityInfoManager;
        this.documentAttachmentManager = documentAttachmentManager;
        this.emailComposeManager = emailComposeManager;
    }

    /**
     * Builds the full HTML for a new (unsaved) eForm instance.
     *
     * @param request HttpServletRequest current request
     * @return String rendered eForm HTML document
     */
    public String buildNewFormHtml(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        String providerNo = session == null ? null : (String) session.getAttribute("user");
        String demographicNo = request.getParameter("demographic_no");
        String appointmentNo = numericOnly(request.getParameter("appointment"));
        String fid = request.getParameter("fid");
        String eformLink = request.getParameter("eform_link");
        String source = request.getParameter("source");

        EForm thisEForm;
        if (fid == null || demographicNo == null) {
            // If the info is in the request attribute.
            thisEForm = (EForm) request.getAttribute("curform");
        } else {
            // If the info is in the request parameter.
            thisEForm = new EForm(fid, demographicNo);
            thisEForm.setProviderNo(providerNo);
        }

        if (appointmentNo != null) {
            // appointmentNo is validated numeric above and re-validated before binding into DatabaseAP SQL.
            thisEForm.setAppointmentNo(appointmentNo);
        }
        if (eformLink != null) {
            thisEForm.setEformLink(eformLink);
        }

        String contextPath = request.getContextPath();
        thisEForm.setContextPath(contextPath);
        thisEForm.setImagePath(contextPath);
        thisEForm.setDatabaseAPs();
        thisEForm.setOscarOPEN(contextPath + NEW_FORM_ROUTE, session, providerNo);
        thisEForm.setAction();
        thisEForm.setSource(source);
        // A new (unsaved) form has no saved-instance id, so substitute the ${fdid} marker with empty text.
        // ORDER MATTERS: string-phase mutators must run BEFORE any add*() call (which populates the cached jsoup DOM).
        thisEForm.setFdid("");

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        boolean measurementsPermitted = securityInfoManager.hasPrivilege(
                loggedInInfo, "_measurement", "r",
                LegacyMeasurementHistory.measurementPrivilegeDemographic(thisEForm.getDemographicNo()));
        thisEForm.setFormHtml(LegacyMeasurementHistory.embed(
                thisEForm.getFormHtml(), thisEForm, measurementsPermitted));

        // A rendering is a new editing opportunity; a replay of its POST keeps the original identity.
        if (!"-1".equals(thisEForm.getDemographicNo())) {
            thisEForm.setSubmissionToken(EFormSubmissionGuard.issue(
                    session, thisEForm.getFid(), thisEForm.getDemographicNo(),
                    null, thisEForm.measurementFields()));
        }

        attachSharedAssets(thisEForm, contextPath, false);
        thisEForm.addHiddenInputElement("context", contextPath);
        thisEForm.addHiddenInputElement("demographicNo", demographicNo);
        thisEForm.addHiddenInputElement("fid", fid);
        // Start templates without a subject control empty rather than pre-filling the catalog description.
        thisEForm.ensureSubjectInput("");
        thisEForm.addHiddenInputElement("fdid", request.getParameter("fdid"));
        // Preserve the template's value and name: Galaxy forms test for exact "True" before initializing signatures.
        thisEForm.ensureNewFormInput();

        String emailDemographicNo = demographicNo != null ? demographicNo : thisEForm.getDemographicNo();
        addHiddenEmailProperties(loggedInInfo, thisEForm, emailDemographicNo);

        return thisEForm.renderForDisplay(); // CodeQL[java/xss] eform HTML is intentionally unencoded
    }

    /**
     * Builds the full HTML for a saved eForm instance or an admin library preview.
     *
     * @param request HttpServletRequest current request
     * @return String rendered eForm HTML document
     */
    public String buildStoredFormHtml(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        String fid = request.getParameter("fid");
        String fdid = StringUtils.isNullOrEmpty(request.getParameter("fdid"))
                ? (String) request.getAttribute("fdid")
                : request.getParameter("fdid");
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String signedInProvider = loggedInInfo.getLoggedInProviderNo();
        String contextPath = request.getContextPath();

        EForm eForm;
        if (fid == null) {
            String appointmentNo = numericOnly(request.getParameter("appointment"));
            String eformLink = request.getParameter("eform_link");

            eForm = new EForm(fdid);
            eForm.setContextPath(contextPath);
            eForm.setOscarOPEN(contextPath + STORED_FORM_ROUTE, session, signedInProvider);
            eForm.setImagePath(contextPath);

            if (fdid != null) {
                eForm.setFdid(fdid);
            }
            if (appointmentNo != null) {
                eForm.setAppointmentNo(appointmentNo);
            }
            if (eformLink != null) {
                eForm.setEformLink(eformLink);
            }

            String parentAjaxId = request.getParameter("parentAjaxId");
            if (parentAjaxId != null) {
                eForm.setAction(parentAjaxId);
            } else {
                eForm.setAction();
            }
        } else {
            // Form viewed from the admin library screen: demographic_no "-1" marks a non-submittable preview.
            eForm = new EForm(fid, "-1");
            eForm.setContextPath(contextPath);
            eForm.setOscarOPEN(contextPath + STORED_FORM_ROUTE, session, signedInProvider);
            eForm.setImagePath(contextPath);
            eForm.setFdid("");
        }

        // ORDER MATTERS: string-phase edit must precede every add*() call below.
        boolean measurementsPermitted = securityInfoManager.hasPrivilege(
                loggedInInfo, "_measurement", "r",
                LegacyMeasurementHistory.measurementPrivilegeDemographic(eForm.getDemographicNo()));
        eForm.setFormHtml(LegacyMeasurementHistory.embed(
                eForm.getFormHtml(), eForm, measurementsPermitted));

        // Bind only a saved instance to this rendering. The browser never receives restricted lab data.
        List<String> attachedLabIds = List.of();
        List<EctFormData.PatientForm> attachedForms = List.of();
        if (!"-1".equals(eForm.getDemographicNo())) {
            EFormSubmissionGuard.CopySource source = null;
            if (StringUtils.isInteger(fdid) && Integer.parseInt(fdid) > 0) {
                Integer sourceId = Integer.valueOf(fdid);
                Integer patientId = Integer.valueOf(eForm.getDemographicNo());
                attachedLabIds = documentAttachmentManager.getEFormAttachments(
                        loggedInInfo, sourceId, DocumentType.LAB, patientId);
                // Bind exactly the forms shown by this rendering so a hidden link cannot be removed by omission.
                if (securityInfoManager.hasPrivilege(loggedInInfo, "_form", SecurityInfoManager.READ, patientId)) {
                    attachedForms = documentAttachmentManager.getFormsAttachedToEForms(
                            loggedInInfo, sourceId, DocumentType.FORM, patientId);
                }
                source = new EFormSubmissionGuard.CopySource(
                        sourceId,
                        Set.copyOf(attachedLabIds),
                        attachedForms.stream().map(EctFormData.PatientForm::getFormId).collect(Collectors.toSet()));
            }
            eForm.setSubmissionToken(EFormSubmissionGuard.issue(
                    session, eForm.getFid(), eForm.getDemographicNo(),
                    source, eForm.measurementFields()));
        }

        attachSharedAssets(eForm, contextPath, true);
        eForm.addHiddenInputElement("context", contextPath);
        eForm.addHiddenInputElement("demographicNo", eForm.getDemographicNo());
        eForm.addHiddenInputElement("fdid", fdid);
        eForm.addHiddenInputElement("fid", eForm.getFid());
        // Saved instance preserves persisted subject; admin preview starts empty.
        eForm.ensureSubjectInput(fid == null ? eForm.getFormSubject() : "");

        eForm.addHiddenInputElement("error",
                request.getParameter("error") != null
                        ? request.getParameter("error")
                        : (String) request.getAttribute("error"));
        eForm.addHiddenInputElement("errorMessage", (String) request.getAttribute("errorMessage"));
        eForm.addHiddenInputElement("warningMessage", (String) request.getAttribute("warningMessage"));

        eForm.addHiddenInputElement("eFormPDFName", (String) request.getAttribute("eFormPDFName"));
        eForm.addHiddenInputElement("eFormPDF", (String) request.getAttribute("eFormPDF"));
        eForm.addHiddenInputElement("isDownloadEForm", (String) request.getAttribute("isDownload"));
        // Advisory conditions carry a count only; dialog and script text can contain PHI.
        Object advisoryIssues = request.getAttribute("advisoryIssues");
        eForm.addHiddenInputElement("advisoryIssues",
                advisoryIssues == null ? null : String.valueOf(advisoryIssues));
        eForm.addHiddenInputElement("isSuccess_Autoclose", (String) request.getAttribute("isSuccess_Autoclose"));

        addHiddenEFormAttachments(loggedInInfo, eForm, fdid, attachedLabIds, attachedForms);
        addHiddenEmailProperties(loggedInInfo, eForm, eForm.getDemographicNo());

        return eForm.renderForDisplay(); // CodeQL[java/xss] eform HTML is intentionally unencoded
    }

    private void attachSharedAssets(EForm eForm, String contextPath, boolean includeFont) {
        // Ordering is load-bearing because EForm.addHeadJavascript prepends ("First is last").
        eForm.addHeadJavascript(contextPath + "/js/jquery.are-you-sure.js");
        eForm.addHeadJavascript(contextPath + "/eform/eformFloatingToolbar/eform_page_jquery.js");
        eForm.addHeadJavascript(contextPath + "/library/jquery/jquery-ui-1.14.2.min.js");
        eForm.addHeadJavascript(contextPath + "/library/jquery/jquery-compat.js");
        eForm.addHeadJavascript(contextPath + "/library/jquery/jquery-3.7.1.min.js");
        eForm.addHeadJavascript(contextPath + "/library/dompurify/purify.min.js");

        // Scoped Bootstrap for CARLOS chrome only so legacy absolutely positioned eForms do not shift (#3944).
        eForm.addCSS(contextPath + "/eform/eformFloatingToolbar/bootstrap-eform-scoped.min.css", "all");
        eForm.addHeadJavascript(contextPath + "/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js");
        eForm.addHeadJavascript(contextPath + "/eform/eform-runtime-compat.js");

        eForm.addHeadJavascript(contextPath + "/library/eforms/faxControl.js");
        eForm.addHeadJavascript(contextPath + "/share/javascript/carlosPhoneInput.js");
        eForm.addHeadJavascript(contextPath + "/js/faxRecipientAutocomplete.js");
        eForm.addCSS(contextPath + "/eform/eformFloatingToolbar/eform_floating_toolbar_custom.css", "all");

        eForm.addCSS(contextPath + "/css/oscar_alert.css", "all");
        eForm.addCSS(contextPath + "/library/jquery/jquery-ui-1.14.2.min.css", "all");
        eForm.addBodyJavascript(contextPath + "/eform/eformFloatingToolbar/eform_floating_toolbar.js");
        eForm.addBodyJavascript(contextPath + "/js/oscar-alert.js");
        if (includeFont) {
            eForm.addFontLibrary(contextPath + "/share/javascript/eforms/dejavufonts/ttf/DejaVuSans.ttf");
        }
    }

    private void addHiddenEFormAttachments(
            LoggedInInfo loggedInInfo,
            EForm eForm,
            String eFormId,
            List<String> attachedLabIds,
            List<EctFormData.PatientForm> attachedForms) {
        Integer demographicNo = StringUtils.isInteger(eForm.getDemographicNo())
                ? Integer.parseInt(eForm.getDemographicNo())
                : null;
        Integer fdid = StringUtils.isInteger(eFormId) ? Integer.parseInt(eFormId) : null;
        if (demographicNo == null || fdid == null) {
            return;
        }
        List<String> attachedDocumentIds = documentAttachmentManager.getEFormAttachments(
                loggedInInfo, fdid, DocumentType.DOC, demographicNo);
        List<String> attachedEFormIds = documentAttachmentManager.getEFormAttachments(
                loggedInInfo, fdid, DocumentType.EFORM, demographicNo);
        List<String> attachedHRMDocumentIds = documentAttachmentManager.getEFormAttachments(
                loggedInInfo, fdid, DocumentType.HRM, demographicNo);
        eForm.addHiddenAttachments(
                attachedDocumentIds, attachedEFormIds, attachedHRMDocumentIds, attachedLabIds, attachedForms);
    }

    private void addHiddenEmailProperties(LoggedInInfo loggedInInfo, EForm eForm, String demographicNo) {
        if (!emailComposeManager.hasEmailPrivilege(loggedInInfo, SecurityInfoManager.WRITE)) {
            eForm.addHiddenInputElement("hasEmailPrivilege", Boolean.FALSE.toString());
            return;
        }
        int patientId = Integer.parseInt(demographicNo);
        Boolean hasValidRecipient = emailComposeManager.hasValidRecipient(loggedInInfo, patientId);
        String[] emailConsent = emailComposeManager.getEmailConsentStatus(loggedInInfo, patientId);
        eForm.addHiddenInputElement("hasValidRecipient", Boolean.toString(hasValidRecipient));
        eForm.addHiddenInputElement("emailConsentName", emailConsent[0]);
        eForm.addHiddenInputElement("emailConsentStatus", emailConsent[1]);
    }

    private static String numericOnly(String value) {
        return value != null && value.matches("\\d+") ? value : null;
    }
}
