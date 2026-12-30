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
<%@ page import="io.github.carlos_emr.carlos.managers.EmailComposeManager" %>
<%@ page import="io.github.carlos_emr.carlos.managers.SecurityInfoManager"%>
<%@ page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@ page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@ page import="io.github.carlos_emr.carlos.eform.data.EForm" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>

<%@ taglib uri="carlos" prefix="carlos" %>
<%--
	Addition of a floating global toolbar specifically for activation of the
	Fax and eDocument functions.
--%>

<c:if test="${ not empty requestScope.page_errors }">
    <script type='text/javascript'>
        function hideDiv() {
            if (document.getElementById) { // DOM3 = IE5, NS6
                document.getElementById('hideshow').style.display = 'none';
            } else {
                if (document.layers) { // Netscape 4
                    document.hideshow.display = 'none';
                } else { // IE 4
                    document.all.hideshow.style.display = 'none';
                }
            }
        }
    </script>

    <div id="hideshow" style="position: relative; z-index: 999;">
        <a href="javascript:hideDiv()">Hide Errors</a>
        <span style="font-size: 10px; font-color: darkred;"> <%
    java.util.List<String> actionErrors = (java.util.List<String>) request.getAttribute("actionErrors");
    if (actionErrors != null && !actionErrors.isEmpty()) {
%>
    <div class="action-errors">
        <ul>
            <% for (String error : actionErrors) { %>
                <li><carlos:encode value='<%= error %>' context="html"/></li>
            <% } %>
        </ul>
    </div>
<% } %> </span>
    </div>
</c:if>

<%!
    public void addHiddenEmailProperties(LoggedInInfo loggedInInfo, EForm thisEForm, String demographicNo) {
        EmailComposeManager emailComposeManager = SpringUtils.getBean(EmailComposeManager.class);
        if (!emailComposeManager.hasEmailPrivilege(loggedInInfo, SecurityInfoManager.WRITE)) {
            thisEForm.addHiddenInputElement("hasEmailPrivilege", Boolean.FALSE.toString());
            return;
        }

        Boolean hasValidRecipient = emailComposeManager.hasValidRecipient(loggedInInfo, Integer.parseInt(demographicNo));
        String[] emailConsent = emailComposeManager.getEmailConsentStatus(loggedInInfo, Integer.parseInt(demographicNo));

        thisEForm.addHiddenInputElement("hasValidRecipient", Boolean.toString(hasValidRecipient));
        thisEForm.addHiddenInputElement("emailConsentName", emailConsent[0]);
        thisEForm.addHiddenInputElement("emailConsentStatus", emailConsent[1]);
    }
%>

<%
    /**
     * TODO: Move all JSP scriptlet code from efmshowform_data and efmformadd_data to the ShowEFormAction.java (create if necessary) action file.
     */
    String provider_no = (String) session.getAttribute("user");
    String demographic_no = request.getParameter("demographic_no");
    String appointment_no = request.getParameter("appointment");
    if (appointment_no != null && !appointment_no.matches("\\d+")) { appointment_no = null; } // validate numeric to prevent SQL injection
    String fid = request.getParameter("fid");
    String eform_link = request.getParameter("eform_link");
    String source = request.getParameter("source");


    EForm thisEForm = null;
    if (fid == null || demographic_no == null) {
        //if the info is in the request attribute
        thisEForm = (EForm) request.getAttribute("curform");
    } else {
        //if the info is in the request parameter
        thisEForm = new EForm(fid, demographic_no);
        thisEForm.setProviderNo(provider_no);  //needs providers for the action
    }

    if (appointment_no != null) {
        // appointment_no is validated numeric above and re-validated before binding into DatabaseAP SQL.
        thisEForm.setAppointmentNo(appointment_no);
    }

    if (eform_link != null) {
        thisEForm.setEformLink(eform_link);
    }

    thisEForm.setContextPath(request.getContextPath());
    thisEForm.setImagePath(request.getContextPath());
    thisEForm.setDatabaseAPs();
    thisEForm.setOscarOPEN(request.getContextPath() + "/eform/efmformadd_data", session, provider_no);
    thisEForm.setAction();
    thisEForm.setSource(source);
    // A NEW (unsaved) form has no saved-instance id, so substitute the ${fdid} marker with an empty
    // value (same call the admin view makes). Left raw, corpus JS that builds fetch URLs from the
    // marker (e.g. the Rich Text Letter's attached-files panel: displayAttachedFiles?requestId=${fdid})
    // sends literal curly braces, which Tomcat's strict HTTP validation rejects with a raw 400 —
    // surfacing as "Error loading attachments" on every new letter. An empty value instead reaches
    // the JSP's graceful "No attachments" branch, and corpus marker-guard idioms treat it as unsaved.
    // ORDER MATTERS: this string-level substitution must run with the other string-phase mutators
    // (setContextPath/setSource/...), BEFORE any add*() call — those mutate the jsoup document, and
    // getFormHtml() re-serializes that document at print, discarding later string-level edits.
    thisEForm.setFdid("");

    // Serve the measurement history to forms that still fetch it from the pre-migration route, the
    // same way the PDF renderer does. Subject to the ORDER MATTERS rule stated just above: this is a
    // string-phase edit and must run before the add*() calls below, whose jsoup document
    // getFormHtml() would otherwise re-serialize over it.
    // Measurement data reached through an eForm still requires measurement rights: the route this
    // replaces enforces _measurement, while this page requires only _eform read. Without the check a
    // user with eForm access alone received the patient's full dated HT/WT/HEAD series.
    boolean measurementsPermitted = SpringUtils.getBean(SecurityInfoManager.class).hasPrivilege(
            LoggedInInfo.getLoggedInInfoFromSession(request), "_measurement", "r",
            LegacyMeasurementHistory.measurementPrivilegeDemographic(thisEForm.getDemographicNo()));
    thisEForm.setFormHtml(LegacyMeasurementHistory.embed(
            thisEForm.getFormHtml(), thisEForm, measurementsPermitted));

    // A rendering is a new editing opportunity; a replay of its POST keeps the original identity.
    if (!"-1".equals(thisEForm.getDemographicNo())) {
        thisEForm.setSubmissionToken(EFormSubmissionGuard.issue(session, thisEForm.getFid(), thisEForm.getDemographicNo(),
                null, thisEForm.measurementFields()));
    }

    /*
     * Modifying EForm by directly incorporating libraries and adding hidden fields.
     * Ordering is very important.
     * For Javascript: First is last.
     */
    thisEForm.addHeadJavascript(request.getContextPath()+"/js/jquery.are-you-sure.js");
    // "First is last": emitted directly after jQuery UI, before the template's own scripts. It keeps
    // this jQuery (the one with jQuery UI) for the toolbar, because a form that loads its own jQuery
    // replaces window.jQuery with a copy that has no .dialog(); see eform_page_jquery.js.
    thisEForm.addHeadJavascript(request.getContextPath()+"/eform/eformFloatingToolbar/eform_page_jquery.js");
    thisEForm.addHeadJavascript(request.getContextPath()+"/library/jquery/jquery-ui-1.14.2.min.js");
    // The jQuery 1.x APIs OSCAR-era eForm scripts still call ($.browser, .live(), jqXHR.success()).
    // "First is last": registered BEFORE jQuery so that it is emitted directly AFTER it. Registered
    // after jQuery, as it used to be, it ran first, found no jQuery and restored nothing.
    thisEForm.addHeadJavascript(request.getContextPath()+"/library/jquery/jquery-compat.js");
    thisEForm.addHeadJavascript(request.getContextPath()+"/library/jquery/jquery-3.7.1.min.js");
    // editControl2.js's sanitize gate; see the matching note in efmshowform_data.jsp. Required on
    // the add page too, because a template-seeded letter takes the same load path.
    thisEForm.addHeadJavascript(request.getContextPath()+"/library/dompurify/purify.min.js");

    // Scoped Bootstrap for the CARLOS chrome only, never the plain stylesheet: see the matching
    // note in efmshowform_data.jsp (#3944).
    thisEForm.addCSS(request.getContextPath()+"/eform/eformFloatingToolbar/bootstrap-eform-scoped.min.css", "all");
    thisEForm.addHeadJavascript(request.getContextPath()+"/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js");
    thisEForm.addHeadJavascript(request.getContextPath()+"/eform/eform-runtime-compat.js");

    // Load fax compatibility before template ready/onload handlers and before the asynchronous toolbar.
    thisEForm.addHeadJavascript(request.getContextPath()+"/library/eforms/faxControl.js");
    thisEForm.addHeadJavascript(request.getContextPath()+"/share/javascript/carlosPhoneInput.js");
    thisEForm.addHeadJavascript(request.getContextPath()+"/js/faxRecipientAutocomplete.js");
    thisEForm.addCSS(request.getContextPath()+"/eform/eformFloatingToolbar/eform_floating_toolbar_custom.css", "all");

    thisEForm.addCSS(request.getContextPath()+"/css/oscar_alert.css", "all");
    thisEForm.addCSS(request.getContextPath()+"/library/jquery/jquery-ui-1.14.2.min.css", "all");
    thisEForm.addBodyJavascript(request.getContextPath()+"/eform/eformFloatingToolbar/eform_floating_toolbar.js");
    thisEForm.addBodyJavascript(request.getContextPath()+"/js/oscar-alert.js");
    thisEForm.addHiddenInputElement("context", request.getContextPath());
    thisEForm.addHiddenInputElement("demographicNo", demographic_no);
    thisEForm.addHiddenInputElement("fid", fid);
    // A new instance has no saved subject. thisEForm was loaded from the catalog, so its
    // getFormSubject() is the template's catalog description; supplying that would pre-fill
    // (and save) a subject the clinician never chose. Start templates without a control empty.
    thisEForm.ensureSubjectInput("");
    thisEForm.addHiddenInputElement("fdid", request.getParameter("fdid"));
    // Preserve the template's value and name: Galaxy forms commonly test for the exact "True"
    // spelling before initializing signatures and fax numbers, then submit "False" on save.
    thisEForm.ensureNewFormInput();

    // Add email consent properties
    LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
    addHiddenEmailProperties(loggedInInfo, thisEForm, demographic_no);

    // Existing templates use inline scripts, handlers, and styles. Library write access
    // controls who can author templates. The shared policy limits the resources they can load.
    response.setHeader("Content-Security-Policy", EFormContentSecurityPolicy.RENDERED_FORM);
    response.setHeader("X-Content-Type-Options", "nosniff");
    out.print(thisEForm.renderForDisplay()); // CodeQL[java/xss] eform HTML is intentionally unencoded
%>
