<%-- Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later. --%>
<%--
    Patient portal booking box (shared fragment).

    Purpose    : Lets authorized staff ask a patient, through the patient portal, to book a
                 follow-up appointment, and see or withdraw earlier requests. Nothing is booked
                 here; the patient chooses a time on the portal.

    Included by: demographic/edit-view.jsp (master record, after Notes) and
                 appointment/editappointment.jsp (persisted appointments only), via jsp:include.

    Parameters : portalBookingPatient      - demographic number of the patient. A missing,
                                             non-numeric or non-positive value renders nothing.
                 portalBookingPatientInput - optional; only "#demographic_no" is accepted. Names
                                             the appointment's patient field, so the controls lock
                                             when that patient is changed before saving.

    Portal off : Renders nothing when the portal is switched off (PatientPortalSettings.isConfigured(),
                 the same test PortalJsonAction.portalService() makes). The box's first request would
                 otherwise be answered 503 portal_not_configured on every page that includes it, the
                 default for a clinic that does not use the portal.

    Security   : Renders nothing unless the user has _demographic read, circle-of-care access to
                 the patient and _portal.booking_prompt read. The create controls also need
                 _portal.booking_prompt write. The server action
                 (PortalBookingPrompt2Action) re-checks every request.

    Behaviour  : js/portalBookingPrompt.js loads the state through the action's panel method and
                 posts create/withdraw with the CSRF-TOKEN header. The csrf-token.jspf include is
                 required: the fragment has no non-GET form of its own. See
                 docs/patient-portal-client-security.md (booking prompt section).

    @since 2026-10-01
--%>
<%@ page import="io.github.carlos_emr.carlos.integration.patientportal.PatientPortalSettings" %>
<%@ page import="io.github.carlos_emr.carlos.integration.patientportal.PortalStaffContextResolver" %>
<%@ page import="io.github.carlos_emr.carlos.integration.patientportal.PatientPortalSettings" %>
<%@ page import="io.github.carlos_emr.carlos.managers.SecurityInfoManager" %>
<%@ page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<%
    // Portal switched off: no box, so nothing asks the booking prompt route, which would answer 503.
    if (!PatientPortalSettings.isConfigured()) { return; }
    int portalPatient;
    try { portalPatient = Integer.parseInt(request.getParameter("portalBookingPatient")); }
    catch (NumberFormatException invalid) { return; }
    LoggedInInfo portalSession = LoggedInInfo.getLoggedInInfoFromSession(request);
    SecurityInfoManager portalSecurity = SpringUtils.getBean(SecurityInfoManager.class);
    String portalPatientScope = String.valueOf(portalPatient);
    if (portalPatient <= 0 || portalSession == null
            || !PatientPortalSettings.isConfigured()
            || !portalSecurity.hasPrivilege(portalSession, "_demographic", SecurityInfoManager.READ, portalPatientScope)
            || !portalSecurity.isAllowedAccessToPatientRecord(portalSession, portalPatient)
            || !portalSecurity.hasPrivilege(portalSession, PortalStaffContextResolver.OBJECT_BOOKING_PROMPT,
                    SecurityInfoManager.READ, portalPatientScope)) { return; }
    boolean portalMayWrite = portalSecurity.hasPrivilege(portalSession,
            PortalStaffContextResolver.OBJECT_BOOKING_PROMPT, SecurityInfoManager.WRITE, portalPatientScope);
    boolean portalMayCreate = portalMayWrite;
%>
<%@ include file="/WEB-INF/jspf/csrf-token.jspf" %>
<link rel="stylesheet" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/css/portalBookingPrompt.css">
<%-- Its own box, like the record's Notes: the last request and how many are open, and a button
     that opens the controls in a dialog. --%>
<section class="portal-booking demographicSection" data-portal-booking
         data-endpoint="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/demographic/portalBookingPrompt"
         data-patient="<%= portalPatient %>"
         data-patient-input="<%= "#demographic_no".equals(request.getParameter("portalBookingPatientInput")) ? "#demographic_no" : "" %>"
         data-actor="<carlos:encode value='<%= portalSession.getLoggedInProviderNo() %>' context="htmlAttribute"/>">
    <h3>&nbsp;<fmt:message key="portal.booking.boxTitle"/>
        <button type="button" class="h3-pill" data-role="open" aria-haspopup="dialog" hidden><fmt:message key="portal.booking.manage"/></button></h3>
    <div class="portal-booking-summary">
        <p data-role="summary"><fmt:message key="portal.booking.loading"/></p>
        <p data-role="openCount" class="portal-booking-muted" hidden></p>
        <p data-role="note" class="portal-booking-note" hidden></p>
        <noscript><p><fmt:message key="portal.booking.noscript"/></p></noscript>
    </div>
    <dialog data-role="dialog" class="portal-booking-dialog" aria-labelledby="portalBookingTitle">
    <div class="portal-booking-dialog-header">
        <h2 id="portalBookingTitle"><fmt:message key="portal.booking.title"/></h2>
        <fmt:message key="portal.booking.close" var="portalBookingCloseLabel"/>
        <button type="button" class="portal-booking-dismiss" data-role="close" aria-label="${carlos:forHtmlAttribute(portalBookingCloseLabel)}">&times;</button>
    </div>
    <div class="portal-booking-dialog-body">
    <p data-role="status" role="status" aria-live="polite"><fmt:message key="portal.booking.loading"/></p>
    <% if (portalMayCreate) { %>
    <div data-role="create" hidden>
        <label><fmt:message key="portal.booking.urgency"/>
            <select data-role="urgency">
                <option value="routine"><fmt:message key="portal.booking.routine"/></option>
                <option value="soon"><fmt:message key="portal.booking.soon"/></option>
                <option value="as_soon_as_possible"><fmt:message key="portal.booking.as_soon_as_possible"/></option>
            </select>
        </label>
        <label><fmt:message key="portal.booking.appointmentType"/>
            <select data-role="appointmentType">
                <option value="follow_up"><fmt:message key="portal.booking.follow_up"/></option>
                <option value="annual_exam"><fmt:message key="portal.booking.annual_exam"/></option>
                <option value="lab_review"><fmt:message key="portal.booking.lab_review"/></option>
            </select>
        </label>
        <%-- Offering open times with the request (#3850): shown only while the panel says this user may
             offer (booking-prompt write and schedule write). The provider list is built by the server
             for the chosen window; the browser only sends back a number from it. --%>
        <div class="portal-booking-offer" data-role="offer" hidden>
            <label class="portal-booking-check"><input type="checkbox" data-role="offerToggle">
                <fmt:message key="portal.booking.offer.toggle"/></label>
            <p class="portal-booking-note" data-role="offerNote" hidden></p>
            <div class="portal-booking-offer-fields" data-role="offerFields" hidden>
                <label><fmt:message key="portal.booking.offer.provider"/>
                    <select data-role="offerProvider">
                        <option value=""><fmt:message key="portal.booking.offer.providerChoose"/></option>
                    </select>
                </label>
                <label><fmt:message key="portal.booking.offer.after"/>
                    <input type="number" inputmode="numeric" min="0" max="365" value="0" data-role="offerAfter">
                </label>
                <label><fmt:message key="portal.booking.offer.within"/>
                    <input type="number" inputmode="numeric" min="1" max="92" value="14" data-role="offerWithin">
                </label>
                <label><fmt:message key="portal.booking.offer.count"/>
                    <input type="number" inputmode="numeric" min="1" max="8" value="4" data-role="offerCount">
                </label>
                <%-- One enabled visit mode: said read-only. Several: staff choose, from the modes the server listed. --%>
                <label data-role="offerVisitModeField" hidden><fmt:message key="portal.booking.offer.modeLabel"/>
                    <select data-role="offerVisitMode"></select>
                </label>
                <p class="portal-booking-muted" data-role="offerMode"></p>
            </div>
        </div>
        <button type="button" class="portal-booking-button" data-role="send" disabled><fmt:message key="portal.booking.send"/></button>
    </div>
    <% } %>
    <table class="portal-booking-history">
        <thead><tr>
            <th scope="col"><fmt:message key="portal.booking.request"/></th>
            <th scope="col"><fmt:message key="portal.booking.urgency"/></th>
            <th scope="col"><fmt:message key="portal.booking.status"/></th>
            <th scope="col"><fmt:message key="portal.booking.created"/></th>
            <th scope="col"><span class="portal-booking-visually-hidden"><fmt:message key="portal.booking.withdraw"/></span></th>
        </tr></thead>
        <tbody data-role="prompts"></tbody>
    </table>
    <div class="portal-booking-dialog-footer">
        <button type="button" class="portal-booking-button secondary" data-role="refresh"><fmt:message key="portal.booking.refresh"/></button>
        <button type="button" class="portal-booking-button secondary" data-role="close"><fmt:message key="portal.booking.close"/></button>
    </div>
    </div>
    <div data-role="messages" hidden>
        <span data-message="ready"><fmt:message key="portal.booking.ready"/></span>
        <span data-message="patientChanged"><fmt:message key="portal.booking.patientChanged"/></span>
        <span data-message="title"><fmt:message key="portal.booking.title"/></span>
        <span data-message="loading"><fmt:message key="portal.booking.loading"/></span>
        <span data-message="inactive"><fmt:message key="portal.booking.inactive"/></span>
        <span data-message="unavailable"><fmt:message key="portal.booking.unavailable"/></span>
        <span data-message="urgency"><fmt:message key="portal.booking.urgency"/></span>
        <span data-message="appointmentType"><fmt:message key="portal.booking.appointmentType"/></span>
        <span data-message="routine"><fmt:message key="portal.booking.routine"/></span>
        <span data-message="soon"><fmt:message key="portal.booking.soon"/></span>
        <span data-message="as_soon_as_possible"><fmt:message key="portal.booking.as_soon_as_possible"/></span>
        <span data-message="follow_up"><fmt:message key="portal.booking.follow_up"/></span>
        <span data-message="annual_exam"><fmt:message key="portal.booking.annual_exam"/></span>
        <span data-message="lab_review"><fmt:message key="portal.booking.lab_review"/></span>
        <span data-message="send"><fmt:message key="portal.booking.send"/></span>
        <span data-message="retry"><fmt:message key="portal.booking.retry"/></span>
        <span data-message="refresh"><fmt:message key="portal.booking.refresh"/></span>
        <span data-message="sending"><fmt:message key="portal.booking.sending"/></span>
        <span data-message="sent"><fmt:message key="portal.booking.sent"/></span>
        <span data-message="uncertain"><fmt:message key="portal.booking.uncertain"/></span>
        <span data-message="notSent"><fmt:message key="portal.booking.notSent"/></span>
        <span data-message="storage"><fmt:message key="portal.booking.storage"/></span>
        <span data-message="empty"><fmt:message key="portal.booking.empty"/></span>
        <span data-message="read"><fmt:message key="portal.booking.read"/></span>
        <span data-message="unread"><fmt:message key="portal.booking.unread"/></span>
        <span data-message="withdraw"><fmt:message key="portal.booking.withdraw"/></span>
        <span data-message="withdrawing"><fmt:message key="portal.booking.withdrawing"/></span>
        <span data-message="withdrawn"><fmt:message key="portal.booking.withdrawn"/></span>
        <span data-message="withdrawFailed"><fmt:message key="portal.booking.withdrawFailed"/></span>
        <span data-message="state.sent"><fmt:message key="portal.booking.state.sent"/></span>
        <span data-message="state.read"><fmt:message key="portal.booking.state.read"/></span>
        <span data-message="state.choice_pending"><fmt:message key="portal.booking.state.choice_pending"/></span>
        <span data-message="state.booked"><fmt:message key="portal.booking.state.booked"/></span>
        <span data-message="state.declined_all"><fmt:message key="portal.booking.state.declined_all"/></span>
        <span data-message="state.withdrawn"><fmt:message key="portal.booking.state.withdrawn"/></span>
        <span data-message="state.expired"><fmt:message key="portal.booking.state.expired"/></span>
        <span data-message="reviewFollowUp"><fmt:message key="portal.booking.reviewFollowUp"/></span>
        <span data-message="noscript"><fmt:message key="portal.booking.noscript"/></span>
        <span data-message="last"><fmt:message key="portal.booking.last"/></span>
        <span data-message="openCount"><fmt:message key="portal.booking.openCount"/></span>
        <span data-message="offer.providerChoose"><fmt:message key="portal.booking.offer.providerChoose"/></span>
        <span data-message="offer.modeLabel"><fmt:message key="portal.booking.offer.modeLabel"/></span>
        <span data-message="offer.mode.in_person"><fmt:message key="portal.booking.offer.mode.in_person"/></span>
        <span data-message="offer.mode.phone"><fmt:message key="portal.booking.offer.mode.phone"/></span>
        <span data-message="offer.mode.video"><fmt:message key="portal.booking.offer.mode.video"/></span>
        <span data-message="offer.loadingProviders"><fmt:message key="portal.booking.offer.loadingProviders"/></span>
        <span data-message="offer.noProviders"><fmt:message key="portal.booking.offer.noProviders"/></span>
        <span data-message="offer.providersFailed"><fmt:message key="portal.booking.offer.providersFailed"/></span>
        <span data-message="offer.off"><fmt:message key="portal.booking.offer.off"/></span>
        <span data-message="offer.noOpenTimes"><fmt:message key="portal.booking.offer.noOpenTimes"/></span>
        <span data-message="offer.sentTimes"><fmt:message key="portal.booking.offer.sentTimes"/></span>
        <span data-message="offer.noSchedule"><fmt:message key="portal.booking.offer.noSchedule"/></span>
        <span data-message="offer.syncOff"><fmt:message key="portal.booking.offer.syncOff"/></span>
        <span data-message="offer.modeChanged"><fmt:message key="portal.booking.offer.modeChanged"/></span>
    </div>
    <template data-role="withdraw-template">
        <% if (portalMayWrite) { %><button type="button" class="portal-booking-button small"><fmt:message key="portal.booking.withdraw"/></button><% } %>
    </template>
    </dialog>
</section>
<script defer src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/portalBookingPrompt.js"></script>
