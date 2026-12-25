<%-- Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later. --%>
<%--
    "Ask the patient to send something" box (shared fragment).

    Purpose    : Lets authorized staff ask a patient, through the patient's myCarlos app, to send
                 the clinic a file (for example a test result), and see what was asked before.
                 The request names the signed-in provider, what is needed and why. Nothing is
                 received here; what the patient sends arrives in the clinic's inbox.

    Included by: demographic/edit-view.jsp (master record, after the portal booking box), via
                 jsp:include.

    Request attribute : portalUploadPatient - demographic number of the patient, set by the
                 including page (not read from the URL). A missing, non-numeric or non-positive
                 value renders nothing.

    Security   : Renders nothing unless the user has _demographic read, circle-of-care access to
                 the patient and _portal.upload_request read. The ask controls also need
                 _portal.upload_request write. The server action (PortalUploadRequest2Action)
                 re-checks every request, and decides by itself who is asking.

    Behaviour  : js/portalUploadRequest.js loads the state through the action's panel method and
                 posts create with the CSRF-TOKEN header. The csrf-token.jspf include is
                 required: the fragment has no non-GET form of its own. Every value from the
                 server is written with textContent, never as markup.

    @since 2026-12-15
--%>
<%@ page import="io.github.carlos_emr.carlos.integration.patientportal.PortalStaffContextResolver" %>
<%@ page import="io.github.carlos_emr.carlos.integration.patientportal.PortalUploadRequestService" %>
<%@ page import="io.github.carlos_emr.carlos.managers.SecurityInfoManager" %>
<%@ page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<%
    int uploadPatient;
    try { uploadPatient = Integer.parseInt(String.valueOf(request.getAttribute("portalUploadPatient")).trim()); }
    catch (NumberFormatException invalid) { return; }
    LoggedInInfo uploadSession = LoggedInInfo.getLoggedInInfoFromSession(request);
    SecurityInfoManager uploadSecurity = SpringUtils.getBean(SecurityInfoManager.class);
    String uploadPatientScope = String.valueOf(uploadPatient);
    if (uploadPatient <= 0 || uploadSession == null
            || !uploadSecurity.hasPrivilege(uploadSession, "_demographic", SecurityInfoManager.READ, uploadPatientScope)
            || !uploadSecurity.isAllowedAccessToPatientRecord(uploadSession, uploadPatient)
            || !uploadSecurity.hasPrivilege(uploadSession, PortalStaffContextResolver.OBJECT_UPLOAD_REQUEST,
                    SecurityInfoManager.READ, uploadPatientScope)) { return; }
    // Off, or misconfigured: no box at all, so a clinic that never turned this on sees nothing.
    try {
        if (!SpringUtils.getBean(PortalUploadRequestService.class).isEnabled()) { return; }
    } catch (RuntimeException unavailable) { return; }
    boolean uploadMayWrite = uploadSecurity.hasPrivilege(uploadSession,
            PortalStaffContextResolver.OBJECT_UPLOAD_REQUEST, SecurityInfoManager.WRITE, uploadPatientScope);
%>
<%@ include file="/WEB-INF/jspf/csrf-token.jspf" %>
<%-- The booking box links portalBookingPrompt.css too, but only for a user who may see that box;
     this box borrows its layout, so it links the file itself. --%>
<link rel="stylesheet" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/css/portalBookingPrompt.css">
<link rel="stylesheet" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/css/portalUploadRequest.css">
<section class="portal-booking portal-upload demographicSection" data-portal-upload
         data-endpoint="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/demographic/portalUploadRequest"
         data-patient="<carlos:encode value='<%= uploadPatientScope %>' context="htmlAttribute"/>">
    <h3>&nbsp;<fmt:message key="portal.upload.boxTitle"/>
        <button type="button" class="h3-pill" data-role="open" aria-haspopup="dialog" hidden><fmt:message key="portal.upload.ask"/></button></h3>
    <div class="portal-booking-summary">
        <p data-role="summary"><fmt:message key="portal.upload.loading"/></p>
        <noscript><p><fmt:message key="portal.upload.noscript"/></p></noscript>
    </div>
    <dialog data-role="dialog" class="portal-booking-dialog" aria-labelledby="portalUploadTitle">
    <div class="portal-booking-dialog-header">
        <h2 id="portalUploadTitle"><fmt:message key="portal.upload.boxTitle"/></h2>
        <fmt:message key="portal.upload.close" var="portalUploadCloseLabel"/>
        <button type="button" class="portal-booking-dismiss" data-role="close" aria-label="${carlos:forHtmlAttribute(portalUploadCloseLabel)}">&times;</button>
    </div>
    <div class="portal-booking-dialog-body">
    <p data-role="status" role="status" aria-live="polite"></p>
    <% if (uploadMayWrite) { %>
    <div data-role="create" class="portal-upload-form" hidden>
        <p class="portal-booking-muted"><fmt:message key="portal.upload.hint"/></p>
        <label for="portalUploadNeed"><fmt:message key="portal.upload.need"/></label>
        <textarea id="portalUploadNeed" data-role="need" rows="3" maxlength="512"></textarea>
        <label for="portalUploadWhy"><fmt:message key="portal.upload.why"/></label>
        <textarea id="portalUploadWhy" data-role="why" rows="3" maxlength="512"></textarea>
        <fieldset data-role="files">
            <legend><fmt:message key="portal.upload.files"/></legend>
            <label><input type="radio" name="portalUploadFiles" value="1"> 1</label>
            <label><input type="radio" name="portalUploadFiles" value="3" checked> 3</label>
            <label><input type="radio" name="portalUploadFiles" value="5"> 5</label>
            <label><input type="radio" name="portalUploadFiles" value="10"> 10</label>
        </fieldset>
        <fieldset data-role="days">
            <legend><fmt:message key="portal.upload.days"/></legend>
            <label><input type="radio" name="portalUploadDays" value="3"> 3</label>
            <label><input type="radio" name="portalUploadDays" value="7" checked> 7</label>
            <label><input type="radio" name="portalUploadDays" value="14"> 14</label>
            <label><input type="radio" name="portalUploadDays" value="30"> 30</label>
        </fieldset>
        <button type="button" class="portal-booking-button" data-role="send"><fmt:message key="portal.upload.send"/></button>
    </div>
    <% } %>
    <table class="portal-booking-history">
        <thead><tr>
            <th scope="col"><fmt:message key="portal.upload.asked"/></th>
            <th scope="col"><fmt:message key="portal.upload.status"/></th>
            <th scope="col"><fmt:message key="portal.upload.created"/></th>
            <th scope="col"><fmt:message key="portal.upload.until"/></th>
        </tr></thead>
        <tbody data-role="requests"></tbody>
    </table>
    <div class="portal-booking-dialog-footer">
        <button type="button" class="portal-booking-button secondary" data-role="close"><fmt:message key="portal.upload.close"/></button>
    </div>
    </div>
    <div data-role="messages" hidden>
        <span data-message="loading"><fmt:message key="portal.upload.loading"/></span>
        <span data-message="off"><fmt:message key="portal.upload.off"/></span>
        <span data-message="empty"><fmt:message key="portal.upload.empty"/></span>
        <span data-message="openCount"><fmt:message key="portal.upload.openCount"/></span>
        <span data-message="unavailable"><fmt:message key="portal.upload.unavailable"/></span>
        <span data-message="sending"><fmt:message key="portal.upload.sending"/></span>
        <span data-message="sent"><fmt:message key="portal.upload.sent"/></span>
        <span data-message="failed"><fmt:message key="portal.upload.failed"/></span>
        <span data-message="fill"><fmt:message key="portal.upload.fill"/></span>
        <%-- One sentence per reason the action can give; the script falls back to the action's
             own English sentence for a reason that has none here. --%>
        <span data-message="refusal.disabled"><fmt:message key="portal.upload.refusal.disabled"/></span>
        <span data-message="refusal.not_connected"><fmt:message key="portal.upload.refusal.not_connected"/></span>
        <span data-message="refusal.patient_limit"><fmt:message key="portal.upload.refusal.patient_limit"/></span>
        <span data-message="refusal.provider_limit"><fmt:message key="portal.upload.refusal.provider_limit"/></span>
        <span data-message="refusal.signing_unavailable"><fmt:message key="portal.upload.refusal.signing_unavailable"/></span>
        <span data-message="refusal.devices_changed"><fmt:message key="portal.upload.refusal.devices_changed"/></span>
        <span data-message="refusal.too_many_devices"><fmt:message key="portal.upload.refusal.too_many_devices"/></span>
        <span data-message="refusal.portal_refused"><fmt:message key="portal.upload.refusal.portal_refused"/></span>
        <span data-message="refusal.outcome_unknown"><fmt:message key="portal.upload.refusal.outcome_unknown"/></span>
        <span data-message="refusal.need_empty"><fmt:message key="portal.upload.refusal.need_empty"/></span>
        <span data-message="refusal.why_empty"><fmt:message key="portal.upload.refusal.why_empty"/></span>
        <span data-message="refusal.need_too_long"><fmt:message key="portal.upload.refusal.need_too_long"/></span>
        <span data-message="refusal.why_too_long"><fmt:message key="portal.upload.refusal.why_too_long"/></span>
        <span data-message="refusal.object_too_large"><fmt:message key="portal.upload.refusal.object_too_large"/></span>
        <span data-message="refusal.lifetime_too_long"><fmt:message key="portal.upload.refusal.lifetime_too_long"/></span>
        <span data-message="refusal.bad_limit"><fmt:message key="portal.upload.refusal.bad_limit"/></span>
        <span data-message="refusal.text"><fmt:message key="portal.upload.refusal.text"/></span>
        <span data-message="refusal.name"><fmt:message key="portal.upload.refusal.name"/></span>
        <span data-message="refusal.other"><fmt:message key="portal.upload.refusal.other"/></span>
        <span data-message="state.open"><fmt:message key="portal.upload.state.open"/></span>
        <span data-message="state.answered"><fmt:message key="portal.upload.state.answered"/></span>
        <span data-message="state.withdrawn"><fmt:message key="portal.upload.state.withdrawn"/></span>
        <span data-message="state.declined"><fmt:message key="portal.upload.state.declined"/></span>
        <span data-message="state.expired"><fmt:message key="portal.upload.state.expired"/></span>
        <span data-message="state.answer_refused"><fmt:message key="portal.upload.state.answer_refused"/></span>
    </div>
    </dialog>
</section>
<script defer src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/portalUploadRequest.js"></script>
