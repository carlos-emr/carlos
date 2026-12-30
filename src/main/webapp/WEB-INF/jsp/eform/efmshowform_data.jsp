<%--

    Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
    This software is published under the GPL GNU General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU General Public License
    as published by the Free Software Foundation; either version 3
    of the License, or (at your option) any later version.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
    GNU General Public License for more details.

    You should have received a copy of the GNU General Public License
    along with this program; if not, write to the Free Software
    Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.

    This software was written for the
    Department of Family Medicine
    McMaster University
    Hamilton
    Ontario, Canada


    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

--%>


<%@ page import="io.github.carlos_emr.carlos.eform.EFormContentSecurityPolicy" %>
<%@ page import="io.github.carlos_emr.carlos.eform.data.*" %>
<%@ page import="io.github.carlos_emr.carlos.eform.util.LegacyMeasurementHistory" %>
<%@ page import="io.github.carlos_emr.carlos.eform.EFormSubmissionGuard" %>
<%@ page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@ page import="io.github.carlos_emr.carlos.encounter.data.EctFormData" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType" %>
<%@ page import="io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager" %>
<%@ page import="io.github.carlos_emr.carlos.managers.EmailComposeManager" %>
<%@ page import="io.github.carlos_emr.carlos.managers.SecurityInfoManager"%>
<%@ page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@ page import="io.github.carlos_emr.carlos.util.StringUtils" %>
<%@ page import="java.util.List" %>
<%@ page import="io.github.carlos_emr.carlos.eform.data.EForm" %>

<%!
    public void addHiddenEFormAttachments(LoggedInInfo loggedInInfo, EForm eForm, String eFormId, List<String> attachedLabIds,
                                          List<EctFormData.PatientForm> attachedForms) {
        Integer demographicNo = StringUtils.isInteger(eForm.getDemographicNo()) ? Integer.parseInt(eForm.getDemographicNo()) : null;
        Integer fdid = StringUtils.isInteger(eFormId) ? Integer.parseInt(eFormId) : null;
        if (demographicNo == null || fdid == null) {
            return;
        }

        DocumentAttachmentManager documentAttachmentManager = SpringUtils.getBean(DocumentAttachmentManager.class);
        List<String> attachedDocumentIds = documentAttachmentManager.getEFormAttachments(loggedInInfo, fdid, DocumentType.DOC, demographicNo);
        List<String> attachedEFormIds = documentAttachmentManager.getEFormAttachments(loggedInInfo, fdid, DocumentType.EFORM, demographicNo);
        List<String> attachedHRMDocumentIds = documentAttachmentManager.getEFormAttachments(loggedInInfo, fdid, DocumentType.HRM, demographicNo);
        eForm.addHiddenAttachments(attachedDocumentIds, attachedEFormIds, attachedHRMDocumentIds, attachedLabIds, attachedForms);
    }

    public void addHiddenEmailProperties(LoggedInInfo loggedInInfo, EForm eForm, String demographicNo) {
        EmailComposeManager emailComposeManager = SpringUtils.getBean(EmailComposeManager.class);
        if (!emailComposeManager.hasEmailPrivilege(loggedInInfo, SecurityInfoManager.WRITE)) {
            eForm.addHiddenInputElement("hasEmailPrivilege", Boolean.FALSE.toString());
            return;
        }

        Boolean hasValidRecipient = emailComposeManager.hasValidRecipient(loggedInInfo, Integer.parseInt(demographicNo));
        String[] emailConsent = emailComposeManager.getEmailConsentStatus(loggedInInfo, Integer.parseInt(demographicNo));

        eForm.addHiddenInputElement("hasValidRecipient", Boolean.toString(hasValidRecipient));
        eForm.addHiddenInputElement("emailConsentName", emailConsent[0]);
        eForm.addHiddenInputElement("emailConsentStatus", emailConsent[1]);
    }
%>


<%
    /**
     * TODO: Move all JSP scriptlet code from efmshowform_data and efmformadd_data to the ShowEFormAction.java (create if necessary) action file.
     */
    String fid = request.getParameter("fid");
    String fdid = StringUtils.isNullOrEmpty(request.getParameter("fdid")) ? ((String) request.getAttribute("fdid")) : request.getParameter("fdid");
    String messageOnFailure = "No eform or appointment is available";
    String signedInProvider = LoggedInInfo.getLoggedInInfoFromSession(request).getLoggedInProviderNo();
    EForm eForm = null;
    if (fid == null) {  // form exists in patient
        String appointmentNo = request.getParameter("appointment");
        if (appointmentNo != null && !appointmentNo.matches("\\d+")) { appointmentNo = null; } // validate numeric to prevent SQL injection
        String eformLink = request.getParameter("eform_link");

        eForm = new EForm(fdid);
        eForm.setContextPath(request.getContextPath());
        eForm.setOscarOPEN(request.getContextPath() + "/eform/efmshowform_data", session, signedInProvider);
        eForm.setImagePath(request.getContextPath());

        if (fdid != null) {
            eForm.setFdid(fdid);
        }

        // appointmentNo is validated numeric above and re-validated before binding into DatabaseAP SQL.
        if (appointmentNo != null) eForm.setAppointmentNo(appointmentNo);
        if (eformLink != null) eForm.setEformLink(eformLink);

        String parentAjaxId = request.getParameter("parentAjaxId");
        if (parentAjaxId != null) {
            eForm.setAction(parentAjaxId);
        } else {
            eForm.setAction();
        }
    } else {  //if form is viewed from admin screen
        eForm = new EForm(fid, "-1"); //form cannot be submitted, demographic_no "-1" indicate this specialty
        eForm.setContextPath(request.getContextPath());
        eForm.setOscarOPEN(request.getContextPath() + "/eform/efmshowform_data", session, signedInProvider);
        eForm.setImagePath(request.getContextPath());
        eForm.setFdid("");
    }

    // Serve the measurement history to forms that still fetch it from the pre-migration route, the
    // same way the PDF renderer does. Without it the identical growth chart plotted correctly in a
    // downloaded PDF and stayed empty here on screen.
    //
    // ORDER MATTERS: this is a string-phase edit and must precede every add*() call below. Those
    // populate a cached jsoup document that getFormHtml() re-serializes at print, which would
    // discard anything written to the string afterwards. setFormHtml() also clears that cache, which
    // is correct at this point because no document has been built yet.
    //
    // Placed after the if/else above so it covers both the saved-instance and the admin-preview
    // branch; the latter passes demographic "-1", which resolves to no rows and embeds an empty
    // series, so the chart renders empty rather than failing a network fetch.
    // Measurement data reached through an eForm still requires measurement rights: the route this
    // replaces enforces _measurement, while this page requires only _eform read. Without the check a
    // user with eForm access alone received the patient's full dated HT/WT/HEAD series.
    boolean measurementsPermitted = SpringUtils.getBean(SecurityInfoManager.class).hasPrivilege(
            LoggedInInfo.getLoggedInInfoFromSession(request), "_measurement", "r",
            LegacyMeasurementHistory.measurementPrivilegeDemographic(eForm.getDemographicNo()));
    eForm.setFormHtml(LegacyMeasurementHistory.embed(
            eForm.getFormHtml(), eForm, measurementsPermitted));

    // Bind only a saved instance to this rendering. The browser never receives restricted lab data.
    LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
    List<String> attachedLabIds = List.of();
    List<EctFormData.PatientForm> attachedForms = List.of();
    if (!"-1".equals(eForm.getDemographicNo())) {
        EFormSubmissionGuard.CopySource source = null;
        if (StringUtils.isInteger(fdid) && Integer.parseInt(fdid) > 0) {
            Integer sourceId = Integer.valueOf(fdid);
            Integer patientId = Integer.valueOf(eForm.getDemographicNo());
            DocumentAttachmentManager attachments = SpringUtils.getBean(DocumentAttachmentManager.class);
            attachedLabIds = attachments.getEFormAttachments(loggedInInfo, sourceId, DocumentType.LAB, patientId);
            // Bind exactly the forms shown by this rendering. A hidden link cannot be removed by omission.
            if (SpringUtils.getBean(SecurityInfoManager.class).hasPrivilege(loggedInInfo, "_form", SecurityInfoManager.READ, patientId)) {
                attachedForms = attachments.getFormsAttachedToEForms(loggedInInfo, sourceId, DocumentType.FORM, patientId);
            }
            source = new EFormSubmissionGuard.CopySource(sourceId, java.util.Set.copyOf(attachedLabIds),
                    attachedForms.stream().map(EctFormData.PatientForm::getFormId).collect(java.util.stream.Collectors.toSet()));
        }
        eForm.setSubmissionToken(EFormSubmissionGuard.issue(session, eForm.getFid(), eForm.getDemographicNo(),
                source, eForm.measurementFields()));
    }

    /*
     * Modifying EForm by directly incorporating libraries and adding hidden fields.
     * Ordering is very important.
     * For Javascript: First is last.
     */

    eForm.addHeadJavascript(request.getContextPath()+"/js/jquery.are-you-sure.js");
    // "First is last": emitted directly after jQuery UI, before the template's own scripts. It keeps
    // this jQuery (the one with jQuery UI) for the toolbar, because a form that loads its own jQuery
    // replaces window.jQuery with a copy that has no .dialog(); see eform_page_jquery.js.
    eForm.addHeadJavascript(request.getContextPath()+"/eform/eformFloatingToolbar/eform_page_jquery.js");
    eForm.addHeadJavascript(request.getContextPath()+"/library/jquery/jquery-ui-1.14.2.min.js");
    // The jQuery 1.x APIs OSCAR-era eForm scripts still call; see the matching note in
    // efmformadd_data.jsp. A saved form runs the same script as a new one, so it needs the same
    // jQuery. "First is last": registered BEFORE jQuery so that it is emitted directly AFTER it.
    eForm.addHeadJavascript(request.getContextPath()+"/library/jquery/jquery-compat.js");
    eForm.addHeadJavascript(request.getContextPath()+"/library/jquery/jquery-3.7.1.min.js");
    // DOMPurify is editControl2.js's sanitize gate for loading a saved letter back into the editor.
    // Without it sanitizeHtml() returns null and the editor falls back to textContent, so the
    // clinician sees their letter as escaped markup and the next save stores it double-escaped.
    // "First is last": this must be added AFTER jQuery so it lands BEFORE it in the document.
    eForm.addHeadJavascript(request.getContextPath()+"/library/dompurify/purify.min.js");

    // Bootstrap for the CARLOS chrome only (toolbar, save alert, attachment picker): every rule in
    // this copy is confined to .carlos-eform-ui. The plain bootstrap.min.css must not be added here;
    // its reboot (body margin and font, box-sizing on every element, table and heading margins)
    // moves the fields of legacy, absolutely positioned eForms on screen and in print (#3944).
    // Regenerate the copy with scripts/build-eform-scoped-bootstrap.js.
    eForm.addCSS(request.getContextPath()+"/eform/eformFloatingToolbar/bootstrap-eform-scoped.min.css", "all");
    // Once only: a second copy registers Bootstrap's data-api handlers twice, so a data-bs-toggle
    // collapse or dropdown in the form opens and immediately closes again.
    eForm.addHeadJavascript(request.getContextPath()+"/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js");
    eForm.addHeadJavascript(request.getContextPath()+"/eform/eform-runtime-compat.js");

    // Load fax compatibility before template ready/onload handlers and before the asynchronous toolbar.
    eForm.addHeadJavascript(request.getContextPath()+"/library/eforms/faxControl.js");
    eForm.addHeadJavascript(request.getContextPath()+"/share/javascript/carlosPhoneInput.js");
    eForm.addHeadJavascript(request.getContextPath()+"/js/faxRecipientAutocomplete.js");
    eForm.addCSS(request.getContextPath()+"/eform/eformFloatingToolbar/eform_floating_toolbar_custom.css", "all");

    eForm.addCSS(request.getContextPath()+"/css/oscar_alert.css", "all");
    eForm.addBodyJavascript(request.getContextPath()+"/js/oscar-alert.js");

    eForm.addCSS(request.getContextPath() + "/library/jquery/jquery-ui-1.14.2.min.css", "all");
    eForm.addBodyJavascript(request.getContextPath() + "/eform/eformFloatingToolbar/eform_floating_toolbar.js");
    eForm.addFontLibrary(request.getContextPath() + "/share/javascript/eforms/dejavufonts/ttf/DejaVuSans.ttf");
    eForm.addHiddenInputElement("context", request.getContextPath());
    eForm.addHiddenInputElement("demographicNo", eForm.getDemographicNo());
    eForm.addHiddenInputElement("fdid", fdid);
    eForm.addHiddenInputElement("fid", eForm.getFid());
    // Saved instance: supply its persisted subject. Admin preview (fid branch): the form was loaded
    // from the catalog, whose subject is the template's description rather than a letter subject.
    eForm.ensureSubjectInput(fid == null ? eForm.getFormSubject() : "");

    // Add EForm error message
    eForm.addHiddenInputElement("error", request.getParameter("error") != null ? request.getParameter("error") : (String) request.getAttribute("error"));
    eForm.addHiddenInputElement("errorMessage", (String) request.getAttribute("errorMessage"));
    eForm.addHiddenInputElement("warningMessage", (String) request.getAttribute("warningMessage"));

    // Add EForm properties for handling download operation
    eForm.addHiddenInputElement("eFormPDFName", (String) request.getAttribute("eFormPDFName"));
    eForm.addHiddenInputElement("eFormPDF", (String) request.getAttribute("eFormPDF"));
    eForm.addHiddenInputElement("isDownloadEForm", (String) request.getAttribute("isDownload"));
    // Advisory conditions (suppressed dialogs and failed legacy timers) deliver the PDF rather than
    // blocking it, so the reader is told here instead of silently losing that context. A count only:
    // dialog and script text are form-authored and can carry PHI, which is why the completeness
    // report is counts-and-booleans in the first place. Severe page-script errors block separately.
    Object advisoryIssues = request.getAttribute("advisoryIssues");
    eForm.addHiddenInputElement("advisoryIssues",
            advisoryIssues == null ? null : String.valueOf(advisoryIssues));
    eForm.addHiddenInputElement("isSuccess_Autoclose", (String) request.getAttribute("isSuccess_Autoclose"));
    // Add EForm attachments
    addHiddenEFormAttachments(loggedInInfo, eForm, fdid, attachedLabIds, attachedForms);

    // Add email consent properties
    addHiddenEmailProperties(loggedInInfo, eForm, eForm.getDemographicNo());

    // Existing templates use inline scripts, handlers, and styles. Library write access
    // controls who can author templates. The shared policy limits the resources they can load.
    response.setHeader("Content-Security-Policy", EFormContentSecurityPolicy.RENDERED_FORM);
    response.setHeader("X-Content-Type-Options", "nosniff");
    out.print(eForm.renderForDisplay()); // CodeQL[java/xss] eform HTML is intentionally unencoded
%>
