<%--


    Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
    This software is published under the GPL GNU General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU General Public License
    as published by the Free Software Foundation; either version 2
    of the License, or (at your option) any later version.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
    GNU General Public License for more details.

    You should have received a copy of the GNU General Public License
    along with this program; if not, write to the Free Software
    Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.

    This software was written for
    Centre for Research on Inner City Health, St. Michael's Hospital,
    Toronto, Ontario, Canada


    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

--%>
<%--
    E-Chart encounter layout: assembles chart modules, note editing and the print dialog.
    Print extensions register before their controls are added and report registration failures.
    Parameters: demographicNo, appointmentNo and encounter view preferences from the action.
    @since 2026-07-07
--%>



<%@ taglib uri="carlos" prefix="carlos" %>

<%@ include file="/WEB-INF/jsp/casemgmt/taglibs.jsp" %>
<%@ page import="io.github.carlos_emr.carlos.utility.LocaleUtils" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>
<%-- The same negotiation the header and note fragments perform, so this page's own
     <fmt:message> text, the header include and the html lang attribute all answer the
     browser's Accept-Language with one policy (see LocaleUtils.resolveBundleLocale). --%>
<fmt:setLocale value="<%= LocaleUtils.resolveBundleLocale(request) %>"/>
<fmt:setBundle basename="oscarResources"/>

<%@page import="io.github.carlos_emr.carlos.casemgmt.web.formbeans.*" %>
<%@page import="io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO, io.github.carlos_emr.CarlosProperties" %>
<%@page import="io.github.carlos_emr.carlos.commn.model.UserProperty" %>
<%@page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@page import="io.github.carlos_emr.carlos.encounter.display.EchartDisplayPreferenceResolver" %>
<%@ page import="io.github.carlos_emr.carlos.provider.web.CppPreferencesUIBean" %>
<%@page import="io.github.carlos_emr.carlos.casemgmt.common.Colour" %>
<%@page import="java.util.Random" %>
<%@ page import="io.github.carlos_emr.carlos.encounter.pageUtil.EctSessionBean" %>
<%@ page import="io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteExt" %>
<%@ page import="io.github.carlos_emr.carlos.casemgmt.web.formbeans.CaseManagementEntryFormBean" %>


<%
    LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

    String roleName = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");

    EctSessionBean bean = null;
    String beanName = "casemgmt_oscar_bean" + (String) request.getAttribute("demographicNo");

    pageContext.setAttribute("providerNo", request.getParameter("providerNo"), PageContext.PAGE_SCOPE);
    pageContext.setAttribute("demographicNo", request.getParameter("demographicNo"), PageContext.PAGE_SCOPE);

    CaseManagementNoteExt cme = new CaseManagementNoteExt();

    String frmName = io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext.formKey(request, request.getParameter("demographicNo"));
    CaseManagementEntryFormBean cform = (CaseManagementEntryFormBean) session.getAttribute(frmName);

    String encTimeMandatoryValue = CarlosProperties.getInstance().getProperty("ENCOUNTER_TIME_MANDATORY", "false");
    // ChartSpace's notes frame (#4349): the notes and note editor only. ChartSpace shows the
    // patient header and every box itself, so the header, navbars and CPP boxes are not loaded and
    // are hidden (their elements stay, so the scripts that refresh them still find them).
    boolean chartSpaceNotesOnly = io.github.carlos_emr.carlos.chartspace.ChartViewRoute.notesOnlyRequested(request);

    CppPreferencesUIBean cppPreferences = new CppPreferencesUIBean(loggedInInfo.getLoggedInProviderNo());
    cppPreferences.loadValues();
    pageContext.setAttribute("cppPreferences", cppPreferences, PageContext.PAGE_SCOPE);

    // The note editor's formatting bar (#4349) is OSCAR 19's opt-in, as the formatted notes are:
    // the clinic property encounter.render_markdown, then the provider's own "Format notes" setting.
    pageContext.setAttribute("noteFormattingShown", SpringUtils.getBean(EchartDisplayPreferenceResolver.class)
            .isNoteFormattingShown(loggedInInfo.getLoggedInProviderNo()), PageContext.PAGE_SCOPE);

    // The header's launch link uses the same flags; without it the workflow dialog is never opened.
    pageContext.setAttribute("chartUpdatesEnabled",
            io.github.carlos_emr.carlos.clinical.summary.ChartUpdateContext.enabled(), PageContext.PAGE_SCOPE);
%>
<!DOCTYPE html>
<%-- lang is the negotiated chart language: assistive technology reads the page in the right
     language (WCAG 3.1.1), and a field report of a chart "in the wrong language" can name
     which language the server actually chose for that load (see newEncounterHeader.jsp). --%>
<html lang="<%= SafeEncode.forHtmlAttribute(LocaleUtils.resolveBundleLocale(request).toLanguageTag()) %>">
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <%-- OSCAR 19's eChart window title, "E - LAST, FIRST M 41 years": the patient's name, sex and
             age in the popup's title bar and taskbar entry, so a provider with several charts open
             can tell them apart. oscar:nameage encodes the text for HTML. --%>
        <title><fmt:message key="encounter.Index.windowTitle"/> - <oscar:nameage demographicNo="${demographicNo}"/></title>
        <c:set var="ctx" value="${pageContext.request.contextPath}" scope="request"/>
        <link rel="stylesheet" href="${carlos:forHtmlAttribute(ctx)}/css/encounterStyles.css?v=<%= System.currentTimeMillis() %>" type="text/css">
        <%-- The note editor's formatting bar (#4349): Markdown marks in the note text, offered only
             when formatting is on for this provider (noteFormattingShown above). --%>
        <c:if test="${noteFormattingShown}">
        <fmt:message key="encounter.noteFormat.toolbar" var="noteFormat_toolbar"/>
        <fmt:message key="encounter.noteFormat.bold" var="noteFormat_bold"/>
        <fmt:message key="encounter.noteFormat.italic" var="noteFormat_italic"/>
        <fmt:message key="encounter.noteFormat.heading" var="noteFormat_heading"/>
        <fmt:message key="encounter.noteFormat.bullets" var="noteFormat_bullets"/>
        <fmt:message key="encounter.noteFormat.numbers" var="noteFormat_numbers"/>
        <fmt:message key="encounter.noteFormat.link" var="noteFormat_link"/>
        <fmt:message key="encounter.noteFormat.linkText" var="noteFormat_linkText"/>
        <script src="${carlos:forHtmlAttribute(ctx)}/js/noteFormatToolbar.js?v=<%= System.currentTimeMillis() %>" integrity="sha384-wpaoQUISsq894RocbpJdcon9DDcX0CKPdz4zV0FLGgFKf6KnIuCXrOxHSvArsOo+"
                data-toolbar="${carlos:forHtmlAttribute(noteFormat_toolbar)}"
                data-bold="${carlos:forHtmlAttribute(noteFormat_bold)}"
                data-italic="${carlos:forHtmlAttribute(noteFormat_italic)}"
                data-heading="${carlos:forHtmlAttribute(noteFormat_heading)}"
                data-bullets="${carlos:forHtmlAttribute(noteFormat_bullets)}"
                data-numbers="${carlos:forHtmlAttribute(noteFormat_numbers)}"
                data-link="${carlos:forHtmlAttribute(noteFormat_link)}"
                data-link-text="${carlos:forHtmlAttribute(noteFormat_linkText)}"></script>
        </c:if>
        <%-- Font Awesome 6 (bundled locally): the header bar's phone, cell and work-phone glyphs, the
             same icon family OSCAR 19's header used. --%>
        <link rel="stylesheet" href="${carlos:forHtmlAttribute(ctx)}/css/fontawesome-all.min.css" type="text/css">

        <link rel="stylesheet" type="text/css" href="${carlos:forHtmlAttribute(ctx)}/library/jquery/jquery-ui-1.14.2.min.css"/>
        <link rel="stylesheet" type="text/css" href="${carlos:forHtmlAttribute(ctx)}/css/oscarRx.css">
        <c:if test="${chartUpdatesEnabled}">
        <%-- The cache-busting number is a java.util.Date's time in EL, not a raw scriptlet output (the JSP raw-output
             baseline only goes down); the two AI chart-update assets below share it. --%>
        <jsp:useBean id="aiAssetClock" class="java.util.Date"/>
        <link rel="stylesheet" href="${carlos:forHtmlAttribute(ctx)}/css/ai-chart-updates-navigation.css?v=${aiAssetClock.time}">
        </c:if>
        <!-- calendar stylesheet -->
        <link rel="stylesheet" type="text/css" media="all" href="${carlos:forHtmlAttribute(ctx)}/share/calendar/calendar.css"
              title="win2k-cold-1">
        <link rel="stylesheet" type="text/css" href="${carlos:forHtmlAttribute(ctx)}/css/print.css" media="print">

        <script type="text/javascript" src="${carlos:forHtmlAttribute(ctx)}/library/jquery/jquery-3.7.1.min.js" integrity="sha384-rrYZg18h8Kng0xHt9B6RkvjX4SYWmG8jlKHtH2q2PvoEk9S6Y4afq1Y5t9ouXU6b"></script>
        <script type="text/javascript" src="${carlos:forHtmlAttribute(ctx)}/library/jquery/jquery-ui-1.14.2.min.js" integrity="sha384-tBcEcHGtNy7/Mx08+YxuvQ6v6s0N2jgehtFiT+bLtGwTj/txXtB/L5GqXfggm5sS"></script>
        <script src="${carlos:forHtmlAttribute(ctx)}/js/formOpenGuard.js" integrity="sha384-kswxZmIj9BSv+MrhXvPaMdI+26QmGB8Myb+LegaRQPbL6gvMHZMFCuCEkFLfXsGC"></script>
        <script src="${carlos:forHtmlAttribute(ctx)}/js/jqueryNoConflict.js" integrity="sha384-NNpYV7ZAkR4YoPA1ZOe//TKqTCvLTH/XO/HErgOSLEsSK3TuWViMgzbhr3ef7qa+"></script>
        <!-- Prototype.js/Scriptaculous removed — using prototype-compat.js shim + carlos-ajax.js (Phase 4d migration) -->
        <!-- jQuery.noConflict() frees $ for the Prototype shim; use jQuery() or jQuery.ajax() for jQuery calls -->
        <script src="${carlos:forHtmlAttribute(ctx)}/share/javascript/prototype-compat.js" integrity="sha384-UmUWpdGwoVuWAAx8BvA2b2TydiI8j7mND41MT0UTcE0aND6luc5D7DQln0OZ0yde" type="text/javascript"></script>
        <script src="${carlos:forHtmlAttribute(ctx)}/share/javascript/carlos-ajax.js" integrity="sha384-4bWWcdrLahQh0XWa86G5VejZ9H2eLq9YxeVbt3cVUvbkDECaRga5KzkVzzUjsOsU" type="text/javascript"></script>
        <!-- CSRFGuard must load AFTER prototype-compat.js so its XHR.send() interception
             takes final precedence for automatic CSRF token injection -->
        <script src="${carlos:forHtmlAttribute(ctx)}/csrfguard"></script>

        <script type="text/javascript" src="${carlos:forHtmlAttribute(ctx)}/casemgmt/ViewNewEncounterLayoutJs?v=<%= System.currentTimeMillis() %>"></script>

            <%-- for popup menu of forms --%>
        <script src="${carlos:forHtmlAttribute(ctx)}/share/javascript/popupmenu.js" integrity="sha384-4SP+6LqgYmgMih3k/ZwK/8VP8isiL7tK6njEUxw842g2AitBeTJNxMJ1ezDy8FVy" type="text/javascript"></script>
        <script src="${carlos:forHtmlAttribute(ctx)}/share/javascript/menutility.js" integrity="sha384-jZ4kOU0+Bw6RLGU0DJQ9HpoI3t8ZzXpfPQVJ6zMMTA9J6hiY43V8zwrS41xC1QVi" type="text/javascript"></script>

        <!-- main calendar program -->
        <script type="text/javascript" src="${carlos:forHtmlAttribute(ctx)}/share/calendar/calendar.js" integrity="sha384-jRfsgCDR3DW0N6FyUgjv4PlJ2Z7AFV5qUsaV9DD4/94YFmfYIrfDomSuOJIPNnrl"></script>

        <!-- language for the calendar -->
        <fmt:message key="global.javascript.calendar" var="calendarFile"/>
        <c:choose>
            <c:when test="${calendarFile == 'calendar-fr.js'}"><script src="${carlos:forHtmlAttribute(ctx)}/share/calendar/lang/calendar-fr.js" integrity="sha384-k8eMZCPyiuKh1agD3iffEndGNRBaDZVeNVPkDHydFQXjHAvT6n/yyVar+GIo1NH4"></script></c:when>
            <c:when test="${calendarFile == 'calendar-es.js'}"><script src="${carlos:forHtmlAttribute(ctx)}/share/calendar/lang/calendar-es.js" integrity="sha384-Lb1gYlkdjMz9f5vhpYl2W8pxZqCOM+tKQo3LLdpH/pS+zVo+hYaqy8p0UI6NNqSq"></script></c:when>
            <c:when test="${calendarFile == 'calendar-pl.js'}"><script src="${carlos:forHtmlAttribute(ctx)}/share/calendar/lang/calendar-pl.js" integrity="sha384-dQfR4TBd+/0l8fSndVrJku3k6glv7Tyd4zPXNS14TTxDUdeNKxxHrPE2p5I4PzMh"></script></c:when>
            <c:when test="${calendarFile == 'calendar-pt.js'}"><script src="${carlos:forHtmlAttribute(ctx)}/share/calendar/lang/calendar-pt.js" integrity="sha384-iNkqCI1dgA5ocCcsYZs2Ec6Hd9SVm6O4ku/dnve3hitUX9pSrNCAC2pSF1fzNWYV"></script></c:when>
            <c:otherwise><script src="${carlos:forHtmlAttribute(ctx)}/share/calendar/lang/calendar-en.js" integrity="sha384-1JC4POvcettMRVqLR2yzBpavtL8mFCMpfTqJ5ifXy88W5b/L7qHEMIPJ7cBInblI"></script></c:otherwise>
        </c:choose>

        <!-- the following script defines the Calendar.setup helper function, which makes adding a calendar a matter of 1 or 2 lines of code. -->
        <script type="text/javascript" src="${carlos:forHtmlAttribute(ctx)}/share/calendar/calendar-setup.js" integrity="sha384-p79JAlrz6shqNfeOrxvD51N45bVn1xEjJK0frlpYC9ScIStMJw3vOmtD+yRekl17"></script>

        <!-- js window size utility funcs -->
        <script type="text/javascript" src="${carlos:forHtmlAttribute(ctx)}/share/javascript/screen.js" integrity="sha384-ZNq08LPxRsneB3oQ8xpDmltLc8ZustkDo0WM62SSi4pRyD71nbGOjaFsAl90EAaR"></script>

        <!-- vanilla JS autocomplete select box (replaces Scriptaculous Autocompleter.SelectBox) -->
        <script type="text/javascript" src="${carlos:forHtmlAttribute(ctx)}/share/javascript/select.js?v=<%= System.currentTimeMillis() %>" integrity="sha384-QU9y4/sOQbK5/UuabRg2OUHakE6PPMngz4w9Ah/TGIAlHOMmiG259vL6stigFm1H"></script>

        <script src="${carlos:forHtmlAttribute(ctx)}/js/validateTextInputs.js" integrity="sha384-uuu6j03ZBCP5XmM8s5JgsVyC3Yc0cv+Kusq7iWkfBQ3t8LDzwGl6HtnWXtpJ/10a"></script>
        <script src="${carlos:forHtmlAttribute(ctx)}/js/encounterContext.js" integrity="sha384-RYY6j2ITlgjSbso0uInmttl5Gk1wshAICTWhsm5iRA9EyP3Zv4emiY2Mu4gRhezM"
                data-chart-context="<%= SafeEncode.forHtmlAttribute(io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext.token(request)) %>"
                data-prevention="<%= SafeEncode.forHtmlAttribute(Colour.getInstance().prevention) %>"
                data-tickler="<%= SafeEncode.forHtmlAttribute(Colour.getInstance().tickler) %>"
                data-disease="<%= SafeEncode.forHtmlAttribute(Colour.getInstance().disease) %>"
                data-forms="<%= SafeEncode.forHtmlAttribute(Colour.getInstance().forms) %>"
                data-e-forms="<%= SafeEncode.forHtmlAttribute(Colour.getInstance().eForms) %>"
                data-documents="<%= SafeEncode.forHtmlAttribute(Colour.getInstance().documents) %>"
                data-labs="<%= SafeEncode.forHtmlAttribute(Colour.getInstance().labs) %>"
                data-messages="<%= SafeEncode.forHtmlAttribute(Colour.getInstance().messages) %>"
                data-measurements="<%= SafeEncode.forHtmlAttribute(Colour.getInstance().measurements) %>"
                data-consultation="<%= SafeEncode.forHtmlAttribute(Colour.getInstance().consultation) %>"
                data-hrm-documents="<%= SafeEncode.forHtmlAttribute(Colour.getInstance().hrmDocuments) %>"
                data-allergy="<%= SafeEncode.forHtmlAttribute(Colour.getInstance().allergy) %>"
                data-rx="<%= SafeEncode.forHtmlAttribute(Colour.getInstance().rx) %>"
                data-omed="<%= SafeEncode.forHtmlAttribute(Colour.getInstance().omed) %>"
                data-risk-factors="<%= SafeEncode.forHtmlAttribute(Colour.getInstance().riskFactors) %>"
                data-family-history="<%= SafeEncode.forHtmlAttribute(Colour.getInstance().familyHistory) %>"
                data-unresolved-issues="<%= SafeEncode.forHtmlAttribute(Colour.getInstance().unresolvedIssues) %>"
                data-resolved-issues="<%= SafeEncode.forHtmlAttribute(Colour.getInstance().resolvedIssues) %>"
                data-episode="<%= SafeEncode.forHtmlAttribute(Colour.getInstance().episode) %>"
                data-pregancies="<%= SafeEncode.forHtmlAttribute(Colour.getInstance().episode) %>"
                data-contacts="<%= SafeEncode.forHtmlAttribute(Colour.getInstance().contacts) %>"></script>
<!--js code for newCaseManagementView.jsp -->
<script type="text/javascript" src="${carlos:forHtmlAttribute(ctx)}/js/newCaseManagementView.js.jsp"></script>

            <%
                int appointmentNoVal = 0;
                String appointmentNoParam = request.getParameter("appointmentNo");
                if (appointmentNoParam != null && !appointmentNoParam.isEmpty()) {
                    try { appointmentNoVal = Integer.parseInt(appointmentNoParam); } catch (NumberFormatException ignored) {}
                }
            %>
        <%
            UserPropertyDAO uPropDao = SpringUtils.getBean(UserPropertyDAO.class);
            String providerNo = loggedInInfo.getLoggedInProviderNo();
            UserProperty widthP = uPropDao.getProp(providerNo, "encounterWindowWidth");
            UserProperty heightP = uPropDao.getProp(providerNo, "encounterWindowHeight");
            UserProperty maximizeP = uPropDao.getProp(providerNo, "encounterWindowMaximize");

        %>
        <c:forEach var="entry" items="${param}">
            <c:if test="${entry.key != 'method' and entry.key != 'fullChart'}">
                <meta name="chart-param" data-key="${carlos:forHtmlAttribute(entry.key)}" content="${carlos:forHtmlAttribute(entry.value)}">
            </c:if>
        </c:forEach>
        <!-- Instead of importing cme.js using the CME tag (as done in Oscar19/OscarPro), we are opting to directly import cme.js without utilizing the CME tag. -->
        <%-- Matches OSCAR19's CustomInterfaceTag: cme_js alone gates the script tag. The
             echart_show_ocean admin toggle instead gates the #ocean_placeholder div the
             script looks for (see newCaseManagementView.jsp), same as OSCAR19. --%>
        <%-- ChartSpace hosts Ocean in its own widget, so its notes frame does not load it again. --%>
        <% if (!chartSpaceNotesOnly && "ocean".equals(CarlosProperties.getInstance().get("cme_js"))) {
            pageContext.setAttribute("oceanHost", CarlosProperties.getInstance().getProperty("ocean_host"));
            int randomNo = new Random().nextInt();%>
        <script id="mainScript"
                src="${ pageContext.request.contextPath }/js/custom/ocean/cme.js?no-cache=<%=randomNo%>&autoRefresh=true" integrity="sha384-Ht63mH9bhUwpM07L7rEwBn7FpCNV+JzkwLD9qNpGhlfsyqliDKH5xpMWTLVTxUkc"
                ocean-host="${carlos:forUriComponent(oceanHost)}"></script>
        <% } %>

        <base href="<%= io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlAttribute(request.getContextPath() + "/") %>">
        <fmt:message key="encounter.quickChart.msg" var="enc_quickChartMsg"/>
        <fmt:message key="encounter.fullChart.msg" var="enc_fullChartMsg"/>
        <fmt:message key="encounter.templateError.msg" var="enc_insertTemplateError"/>
        <fmt:message key="encounter.unsavedNoteWarning.msg" var="enc_unsavedNoteWarning"/>
        <fmt:message key="encounter.sessionExpiredError.msg" var="enc_sessionExpiredError"/>
        <fmt:message key="encounter.filterError.msg" var="enc_filterError"/>
        <fmt:message key="encounter.pastObservationDateError.msg" var="enc_pastObservationDateError"/>
        <fmt:message key="encounter.encounterTimeError.msg" var="enc_encTimeError"/>
        <fmt:message key="encounter.encounterMinuteError.msg" var="enc_encMinError"/>
        <fmt:message key="encounter.assignIssueError.msg" var="enc_assignIssueError"/>
        <fmt:message key="encounter.assignObservationDateError.msg" var="enc_assignObservationDateError"/>
        <fmt:message key="encounter.encounterTimeMandatory.msg" var="enc_encTimeMandatoryMsg"/>
        <fmt:message key="encounter.assignEncTypeError.msg" var="enc_assignEncTypeError"/>
        <fmt:message key="encounter.savingNoteError.msg" var="enc_savingNoteError"/>
        <fmt:message key="encounter.noteLockLostError.msg" var="enc_noteLockLostError"/>
        <fmt:message key="encounter.change.title" var="enc_changeIssueMsg"/>
        <fmt:message key="encounter.closeWithoutSave.msg" var="enc_closeWithoutSaveMsg"/>
        <fmt:message key="encounter.pickIssue.msg" var="enc_pickIssueMsg"/>
        <fmt:message key="encounter.assign.title" var="enc_assignIssueMsg"/>
        <fmt:message key="encounter.unsavedNote.msg" var="enc_unsavedNoteMsg"/>
        <fmt:message key="encounter.printDate.msg" var="enc_printDateMsg"/>
        <fmt:message key="encounter.printDateOrder.msg" var="enc_printDateOrderMsg"/>
        <fmt:message key="encounter.nothingToPrint.msg" var="enc_nothing2PrintMsg"/>
        <fmt:message key="encounter.editUnsignedNote.msg" var="enc_editUnsignedMsg"/>
        <fmt:message key="encounter.draftSaved.msg" var="enc_msgDraftSaved"/>
        <fmt:message key="encounter.edit.msgEdit" var="enc_editLabel"/>
        <fmt:message key="encounter.Index.btnAnnotation" var="enc_annotationLabel"/>
        <fmt:message key="share.CalendarPopUp.msgJan" var="enc_month0"/>
        <fmt:message key="share.CalendarPopUp.msgFeb" var="enc_month1"/>
        <fmt:message key="share.CalendarPopUp.msgMar" var="enc_month2"/>
        <fmt:message key="share.CalendarPopUp.msgApr" var="enc_month3"/>
        <fmt:message key="share.CalendarPopUp.msgMay" var="enc_month4"/>
        <fmt:message key="share.CalendarPopUp.msgJun" var="enc_month5"/>
        <fmt:message key="share.CalendarPopUp.msgJul" var="enc_month6"/>
        <fmt:message key="share.CalendarPopUp.msgAug" var="enc_month7"/>
        <fmt:message key="share.CalendarPopUp.msgSep" var="enc_month8"/>
        <fmt:message key="share.CalendarPopUp.msgOct" var="enc_month9"/>
        <fmt:message key="share.CalendarPopUp.msgNov" var="enc_month10"/>
        <fmt:message key="share.CalendarPopUp.msgDec" var="enc_month11"/>
        <fmt:message key="encounter.updateIssueError.msg" var="updateIssueErrorText"/>
        <fmt:message key="encounter.issueSaveError.msg" var="issueSaveErrorText"/>
        <fmt:message key="encounter.cppSaveError.msg" var="cppSaveErrorText"/>
        <fmt:message key="encounter.chartLoadError.msg" var="chartLoadErrorText"/>
        <fmt:message key="encounter.issueSidebarRefreshError.msg" var="issueSidebarRefreshErrorText"/>
        <script src="${carlos:forHtmlAttribute(ctx)}/js/encounterLayout.js" integrity="sha384-5WKbXUzuXv4uc1D85iU6axeUIArVLms90LeX4ak9za+vorrUldbS1xSJ8Q7uwVi1"
                data-context-path="${carlos:forHtmlAttribute(ctx)}"
                data-demographic="${carlos:forHtmlAttribute(demographicNo)}"
                data-provider="${carlos:forHtmlAttribute(providerNo)}"
                data-resident="<%= "resident".equals(loggedInInfo.getLoggedInProvider().getProviderType()) %>"
                data-notes-only="<%= chartSpaceNotesOnly %>"
                data-message="${carlos:forHtmlAttribute(requestScope.encounterMessage)}"
                data-date-error="${carlos:forHtmlAttribute(DateError)}"
                data-appointment="<%= appointmentNoVal %>"
                data-maximize="<%= SafeEncode.forHtmlAttribute(maximizeP == null ? "" : maximizeP.getValue()) %>"
                data-width="<%= SafeEncode.forHtmlAttribute(widthP == null ? "" : widthP.getValue()) %>"
                data-height="<%= SafeEncode.forHtmlAttribute(heightP == null ? "" : heightP.getValue()) %>"
                data-time-mandatory="<%= Boolean.parseBoolean(encTimeMandatoryValue) %>"
                data-quick-chart-msg="${carlos:forHtmlAttribute(enc_quickChartMsg)}"
                data-full-chart-msg="${carlos:forHtmlAttribute(enc_fullChartMsg)}"
                data-insert-template-error="${carlos:forHtmlAttribute(enc_insertTemplateError)}"
                data-unsaved-note-warning="${carlos:forHtmlAttribute(enc_unsavedNoteWarning)}"
                data-session-expired-error="${carlos:forHtmlAttribute(enc_sessionExpiredError)}"
                data-filter-error="${carlos:forHtmlAttribute(enc_filterError)}"
                data-past-observation-date-error="${carlos:forHtmlAttribute(enc_pastObservationDateError)}"
                data-enc-time-error="${carlos:forHtmlAttribute(enc_encTimeError)}"
                data-enc-min-error="${carlos:forHtmlAttribute(enc_encMinError)}"
                data-assign-issue-error="${carlos:forHtmlAttribute(enc_assignIssueError)}"
                data-assign-observation-date-error="${carlos:forHtmlAttribute(enc_assignObservationDateError)}"
                data-enc-time-mandatory-msg="${carlos:forHtmlAttribute(enc_encTimeMandatoryMsg)}"
                data-assign-enc-type-error="${carlos:forHtmlAttribute(enc_assignEncTypeError)}"
                data-saving-note-error="${carlos:forHtmlAttribute(enc_savingNoteError)}"
                data-note-lock-lost-error="${carlos:forHtmlAttribute(enc_noteLockLostError)}"
                data-change-issue-msg="${carlos:forHtmlAttribute(enc_changeIssueMsg)}"
                data-close-without-save-msg="${carlos:forHtmlAttribute(enc_closeWithoutSaveMsg)}"
                data-pick-issue-msg="${carlos:forHtmlAttribute(enc_pickIssueMsg)}"
                data-assign-issue-msg="${carlos:forHtmlAttribute(enc_assignIssueMsg)}"
                data-unsaved-note-msg="${carlos:forHtmlAttribute(enc_unsavedNoteMsg)}"
                data-print-date-msg="${carlos:forHtmlAttribute(enc_printDateMsg)}"
                data-print-date-order-msg="${carlos:forHtmlAttribute(enc_printDateOrderMsg)}"
                data-nothing2-print-msg="${carlos:forHtmlAttribute(enc_nothing2PrintMsg)}"
                data-edit-unsigned-msg="${carlos:forHtmlAttribute(enc_editUnsignedMsg)}"
                data-msg-draft-saved="${carlos:forHtmlAttribute(enc_msgDraftSaved)}"
                data-edit-label="${carlos:forHtmlAttribute(enc_editLabel)}"
                data-annotation-label="${carlos:forHtmlAttribute(enc_annotationLabel)}"
                data-month0="${carlos:forHtmlAttribute(enc_month0)}"
                data-month1="${carlos:forHtmlAttribute(enc_month1)}"
                data-month2="${carlos:forHtmlAttribute(enc_month2)}"
                data-month3="${carlos:forHtmlAttribute(enc_month3)}"
                data-month4="${carlos:forHtmlAttribute(enc_month4)}"
                data-month5="${carlos:forHtmlAttribute(enc_month5)}"
                data-month6="${carlos:forHtmlAttribute(enc_month6)}"
                data-month7="${carlos:forHtmlAttribute(enc_month7)}"
                data-month8="${carlos:forHtmlAttribute(enc_month8)}"
                data-month9="${carlos:forHtmlAttribute(enc_month9)}"
                data-month10="${carlos:forHtmlAttribute(enc_month10)}"
                data-month11="${carlos:forHtmlAttribute(enc_month11)}"
                data-update-issue-error-text="${carlos:forHtmlAttribute(updateIssueErrorText)}"
                data-issue-save-error-text="${carlos:forHtmlAttribute(issueSaveErrorText)}"
                data-cpp-save-error-text="${carlos:forHtmlAttribute(cppSaveErrorText)}"
                data-chart-load-error-text="${carlos:forHtmlAttribute(chartLoadErrorText)}"
                data-issue-sidebar-refresh-error-text="${carlos:forHtmlAttribute(issueSidebarRefreshErrorText)}"
                data-enable="${carlos:forHtmlAttribute(cppPreferences.enable)}"
                data-social-hx-position="${carlos:forHtmlAttribute(cppPreferences.socialHxPosition)}"
                data-medical-hx-position="${carlos:forHtmlAttribute(cppPreferences.medicalHxPosition)}"
                data-ongoing-concerns-position="${carlos:forHtmlAttribute(cppPreferences.ongoingConcernsPosition)}"
                data-reminders-position="${carlos:forHtmlAttribute(cppPreferences.remindersPosition)}"
                data-preventions-display="${carlos:forHtmlAttribute(cppPreferences.preventionsDisplay)}"
                data-dx-registry-display="${carlos:forHtmlAttribute(cppPreferences.dxRegistryDisplay)}"
                data-forms-display="${carlos:forHtmlAttribute(cppPreferences.formsDisplay)}"
                data-eforms-display="${carlos:forHtmlAttribute(cppPreferences.eformsDisplay)}"
                data-documents-display="${carlos:forHtmlAttribute(cppPreferences.documentsDisplay)}"
                data-labs-display="${carlos:forHtmlAttribute(cppPreferences.labsDisplay)}"
                data-measurements-display="${carlos:forHtmlAttribute(cppPreferences.measurementsDisplay)}"
                data-consultations-display="${carlos:forHtmlAttribute(cppPreferences.consultationsDisplay)}"
                data-hrm-display="${carlos:forHtmlAttribute(cppPreferences.hrmDisplay)}"
                data-allergies-display="${carlos:forHtmlAttribute(cppPreferences.allergiesDisplay)}"
                data-medications-display="${carlos:forHtmlAttribute(cppPreferences.medicationsDisplay)}"
                data-other-meds-display="${carlos:forHtmlAttribute(cppPreferences.otherMedsDisplay)}"
                data-risk-factors-display="${carlos:forHtmlAttribute(cppPreferences.riskFactorsDisplay)}"
                data-family-hx-display="${carlos:forHtmlAttribute(cppPreferences.familyHxDisplay)}"
                data-unresolved-issues-display="${carlos:forHtmlAttribute(cppPreferences.unresolvedIssuesDisplay)}"
                data-resolved-issues-display="${carlos:forHtmlAttribute(cppPreferences.resolvedIssuesDisplay)}"
                data-episodes-display="${carlos:forHtmlAttribute(cppPreferences.episodesDisplay)}"></script>
        <script src="${carlos:forHtmlAttribute(ctx)}/js/encounterControls.js" integrity="sha384-qjfBFWyf73cFlWDIiRjySvjNjLXROzEkpbwFO+criFteyo5k4UC0Q1lrzsiHNvQe"></script>
        <script src="${carlos:forHtmlAttribute(ctx)}/js/chartNotes.js" integrity="sha384-gg/BALMOz+6V3OGLDtYz1WptLdnyY70mzhNqRmPWVW8piEkn9rUMXtfPueRrtXnH"></script>
        <% if (chartSpaceNotesOnly) { %>
        <style>
            .chartspace-notes #header, .chartspace-notes #leftNavBar, .chartspace-notes #rightNavBar,
            .chartspace-notes #cppBoxes { display: none !important; }
            .chartspace-notes #navigation-layout { display: block !important; }
            .chartspace-notes #content { margin: 0 !important; width: auto !important; left: 0 !important; right: 0 !important; }
        </style>
        <% } %>
    </head>
    <body id="body" class="encounter-layout<%= chartSpaceNotesOnly ? " chartspace-notes" : "" %>">
    <jsp:include page="/WEB-INF/jsp/includes/spinner.jspf" flush="true"/>
    <div id="header">
        <jsp:include page="/WEB-INF/jsp/casemgmt/newEncounterHeader.jsp"/>
    </div>

    <div id="navigation-layout">
        <div id="rightNavBar">
            <jsp:include page="/WEB-INF/jsp/casemgmt/rightColumn.jsp"/>
        </div>

        <div id="leftNavBar">
            <jsp:include page="/WEB-INF/jsp/casemgmt/newNavigation.jsp"/>
        </div>

        <div id="content">
            <%--
                newCaseManagementView.jsp supplies the CPP summary boxes and the empty #notCPP
                container. The clinical notes panel (ChartNotes.jsp) is deliberately NOT included
                here: the DOM-ready handler above calls viewFullChart(false), which POSTs to
                CaseManagementEntry (method=edit, chain=list) and renders ChartNotes.jsp into
                #notCPP with the state only that path prepares (entry form bean, restored draft,
                note lock, filter lists). Filter and save reloads replace #notCPP the same way.
                A second, server-side include of ChartNotes.jsp outside #notCPP once lived here;
                it rendered a duplicate Template Search / note editor panel on every chart open and
                a second "Loading Notes..." throbber that shared an id with the first, so only one
                of the two could ever be hidden.
            --%>
            <jsp:include page="/WEB-INF/jsp/casemgmt/newCaseManagementView.jsp"/>
        </div>
    </div>
    <!-- hovering divs -->
    <div id="showEditNote" class="showEdContent">
        <form id="frmIssueNotes" action="" method="post">
            <input type="hidden" id="reloadUrl" name="reloadUrl" value="">
            <input type="hidden" id="containerDiv" name="containerDiv" value="">
            <input type="hidden" id="issueChange" name="issueChange" value="">
            <input type="hidden" id="archived" name="archived" value="false">

            <h3 id="winTitle"></h3>

            <textarea cols="50" rows="15" id="noteEditTxt"
                      name="value" class="boxsizingBorder"></textarea>
            <br>

            <table>
                <tr id="Itemproblemdescription">
                    <td><fmt:message key="encounter.problemdescription.title"/>:
                    </td>
                    <td><input type="text" id="problemdescription"
                               name="problemdescription" value=""></td>
                </tr>
                <tr id="Itemstartdate">
                    <td><fmt:message key="encounter.startdate.title"/>:</td>
                    <td><input type="text" id="startdate" name="startdate"
                               value="" size="12"> (YYYY-MM-DD)
                    </td>
                </tr>
                <tr id="Itemresolutiondate">
                    <td><fmt:message key="encounter.resolutionDate.title"/>:
                    </td>
                    <td><input type="text" id="resolutiondate"
                               name="resolutiondate" value="" size="12"> (YYYY-MM-DD)
                    </td>
                </tr>
                <tr id="Itemprocedure">
                    <td><fmt:message key="encounter.procedure.title"/>:
                    </td>
                    <td><input type="text" id="procedure"
                               name="procedure" value=""></td>
                </tr>
                <tr id="Itemageatonset">
                    <td><fmt:message key="encounter.ageAtOnset.title"/>:</td>
                    <td><input type="text" id="ageatonset" name="ageatonset"
                               value="" size="2"></td>
                </tr>

                <tr id="Itemproceduredate">
                    <td><fmt:message key="encounter.procedureDate.title"/>:
                    </td>
                    <td><input type="text" id="proceduredate" name="proceduredate"
                               value="" size="12"> (YYYY-MM-DD)
                    </td>
                </tr>
                <tr id="Itemtreatment">
                    <td><fmt:message key="encounter.treatment.title"/>:</td>
                    <td><input type="text" id="treatment" name="treatment"
                               value=""></td>
                </tr>
                <tr id="Itemproblemstatus">
                    <td><fmt:message key="encounter.problemStatus.title"/>:
                    </td>
                    <td><input type="text" id="problemstatus" name="problemstatus"
                               value="" size="8"> <fmt:message key="encounter.problemStatusExample.msg"/></td>
                </tr>
                <tr id="Itemexposuredetail">
                    <td><fmt:message key="encounter.exposureDetail.title"/>:
                    </td>
                    <td><input type="text" id="exposuredetail"
                               name="exposuredetail" value=""></td>
                </tr>
                <tr id="Itemrelationship">
                    <td><fmt:message key="encounter.relationship.title"/>:
                    </td>
                    <td><input type="text" id="relationship" name="relationship"
                               value=""></td>
                </tr>
                <tr id="Itemlifestage">
                    <td><fmt:message key="encounter.lifestage.title"/>:</td>
                    <td><select name="lifestage" id="lifestage">
                        <option value="">
                            <fmt:message key="encounter.lifestage.opt.notset"/>
                        </option>
                        <option value="N">
                            <fmt:message key="encounter.lifestage.opt.newborn"/>
                        </option>
                        <option value="I">
                            <fmt:message key="encounter.lifestage.opt.infant"/>
                        </option>
                        <option value="C">
                            <fmt:message key="encounter.lifestage.opt.child"/>
                        </option>
                        <option value="T">
                            <fmt:message key="encounter.lifestage.opt.adolescent"/>
                        </option>
                        <option value="A">
                            <fmt:message key="encounter.lifestage.opt.adult"/>
                        </option>
                    </select></td>
                </tr>
                <tr id="Itemhidecpp">
                    <td><fmt:message key="encounter.hidecpp.title"/>:</td>
                    <td><select id="hidecpp" name="hidecpp">
                        <option value="0">No</option>
                        <option value="1">Yes</option>
                    </select></td>
                </tr>
            </table>
            <div class="control-panel">
                <input type="hidden" id="startTag" value='<fmt:message key="encounter.Index.startTime"/>'>
                <input type="hidden" id="endTag" value='<fmt:message key="encounter.Index.endTime"/>'>
                <br> <span style="float: right; margin-right: 10px;">
				<input
                        type="image"
                        src="${carlos:forHtmlAttribute(ctx)}/encounter/graphics/copy.png"
                        title='<fmt:message key="encounter.Index.btnCopy"/>' alt='<fmt:message key="encounter.Index.btnCopy"/>'
                        data-encounter-action="copy"> <input type="image"
                                                                   src="${carlos:forHtmlAttribute(ctx)}/encounter/graphics/edit-cut.png"
                                                                   title='<fmt:message key="encounter.Index.btnArchive"/>' alt='<fmt:message key="encounter.Index.btnArchive"/>'
                                                                   data-encounter-action="archive"
                                                                   style="padding-right: 10px;">
				<input type="image"
                       src="${carlos:forHtmlAttribute(ctx)}/encounter/graphics/note-save.png"
                       title='<fmt:message key="encounter.Index.btnSignSave"/>' alt='<fmt:message key="encounter.Index.btnSignSave"/>'
                       data-encounter-action="save" style="padding-right: 10px;">
				<input type="image"
                       src="${carlos:forHtmlAttribute(ctx)}/encounter/graphics/system-log-out.png"
                       title='<fmt:message key="global.btnExit"/>' alt='<fmt:message key="global.btnExit"/>'
                       data-encounter-action="cancel">
			</span>
                <label for="position">
                    <fmt:message key="encounter.Index.btnPosition"/>
                </label>
                <select id="position" name="position">
                    <option id="popt0" value="0">1</option>
                </select>
            </div>
            <div id="issueNoteInfo"></div>
            <div id="issueListCPP"
                 style="background-color: #FFFFFF; height: 200px; width: 350px; position: absolute; z-index: 1; display: none; overflow: auto;">
                <div class="enTemplate_name_auto_complete issueAutocompleteList"
                     id="issueAutocompleteListCPP"
                     style="position: relative; left: 0; display: none;"></div>
            </div>
            <div class="add-issues">
                <label for="issueAutocompleteCPP">
                    <fmt:message key="encounter.Index.assnIssue"/>
                </label>
                &nbsp;<input tabindex="100" type="text" id="issueAutocompleteCPP" class="issueAutocomplete"
                             name="issueSearch" style="z-index: 2;" size="25">&nbsp; <span
                    id="busy2" style="display: none"><img
                    style="position: absolute;"
                    src="${carlos:forHtmlAttribute(ctx)}/encounter/graphics/busy.gif"
                    alt="<fmt:message key="encounter.Index.btnWorking"/>"></span>
            </div>
        </form>
    </div>
    <div id="printOps" class="printOps">
        <h3 style="margin-bottom: 5px; text-align: center;">
            <fmt:message key="encounter.Index.PrintDialog"/>
        </h3>
        <form id="frmPrintOps" action="">
            <table id="printElementsTable">
                <tr>
                    <td><input type="radio" id="printopSelected" name="printop"
                               value="selected">
                        <fmt:message key="encounter.Index.PrintSelect"/></td>
                    <td>
                        <security:oscarSec roleName="<%=roleName%>"
                                           objectName="_newCasemgmt.cpp" rights="r" reverse="false">
                            <button type="button" class="print-section-toggle" id="imgPrintCPP" aria-pressed="false"
                                    title="<fmt:message key="encounter.print.title"/>"
                                    data-print-info="printCPP">
                                <img alt="<fmt:message key="encounter.togglePrintCPP.title"/>"
                                     src="${carlos:forHtmlAttribute(ctx)}/encounter/graphics/printer.png">
                            </button>&nbsp;<fmt:message key="encounter.cpp.title"/>
                        </security:oscarSec>
                    </td>
                </tr>
                <tr>
                    <td><input type="radio" id="printopAll" name="printop"
                               value="all">
                        <fmt:message key="encounter.Index.PrintAll"/></td>
                    <td>
                        <%-- The print refuses prescriptions to a reader without _rx read (CaseManagementPrint.unreadablePrintedSection). --%>
                        <security:oscarSec roleName="${sessionScope.userrole},${sessionScope.user}"
                                           objectName="_rx" rights="r" reverse="false">
                            <button type="button" class="print-section-toggle" id="imgPrintRx" aria-pressed="false"
                                    title="<fmt:message key="encounter.print.title"/>"
                                    data-print-info="printRx">
                                <img alt="<fmt:message key="encounter.togglePrintRx.title"/>"
                                     src="${carlos:forHtmlAttribute(ctx)}/encounter/graphics/printer.png">
                            </button>&nbsp;<fmt:message key="encounter.Rx.title"/>
                        </security:oscarSec>
                    </td>
                </tr>
                <tr>
                    <td></td>
                    <td>
                        <%-- The print refuses labs to a reader without _lab read (CaseManagementPrint.unreadablePrintedSection). --%>
                        <security:oscarSec roleName="${sessionScope.userrole},${sessionScope.user}"
                                           objectName="_lab" rights="r" reverse="false">
                            <button type="button" class="print-section-toggle" id="imgPrintLabs" aria-pressed="false"
                                    title="<fmt:message key="encounter.print.title"/>"
                                    data-print-info="printLabs">
                                <img alt="<fmt:message key="encounter.togglePrintLabs.title"/>"
                                     src="${carlos:forHtmlAttribute(ctx)}/encounter/graphics/printer.png">
                            </button>&nbsp;<fmt:message key="encounter.Labs.title"/>
                        </security:oscarSec>
                    </td>
                </tr>
                <tr>
                    <td></td>
                    <td>
                        <%-- The print refuses preventions to a reader without _prevention read (CaseManagementPrint.unreadablePrintedSection). --%>
                        <security:oscarSec roleName="${sessionScope.userrole},${sessionScope.user}"
                                           objectName="_prevention" rights="r" reverse="false">
                            <button type="button" class="print-section-toggle" id="imgPrintPreventions" aria-pressed="false"
                                    title="<fmt:message key="encounter.print.title"/>"
                                    data-print-info="printPreventions">
                                <img alt="<fmt:message key="encounter.togglePrintPreventions.title"/>"
                                     src="${carlos:forHtmlAttribute(ctx)}/encounter/graphics/printer.png">
                            </button>&nbsp;<fmt:message key="encounter.Preventions.title"/>
                        </security:oscarSec>
                    </td>
                </tr>
                <tr>
                    <td></td>
                    <td>
                        <%-- The print refuses allergies to a reader without _allergy read (CaseManagementPrint.unreadablePrintedSection). --%>
                        <security:oscarSec roleName="${sessionScope.userrole},${sessionScope.user}"
                                           objectName="_allergy" rights="r" reverse="false">
                            <button type="button" class="print-section-toggle" id="imgPrintAllergies" aria-pressed="false"
                                    title="<fmt:message key="encounter.print.title"/>"
                                    data-print-info="printAllergies">
                                <img alt="<fmt:message key="encounter.togglePrintAllergies.title"/>"
                                     src="${carlos:forHtmlAttribute(ctx)}/encounter/graphics/printer.png">
                            </button>&nbsp;<fmt:message key="encounter.Allergies.title"/>
                        </security:oscarSec>
                    </td>
                </tr>
                <!--  extension point -->
                <tr id="printDateRow">
                    <td><input type="radio" id="printopDates" name="printop"
                               value="dates">
                        <fmt:message key="encounter.Index.PrintDates"/>&nbsp;<a
                                style="font-variant: small-caps;" href="#"
                                data-encounter-action="today"><fmt:message key="encounter.Index.PrintToday"/></a></td>
                    <td></td>
                </tr>
            </table>

            <div style="float: left; margin-left: 5px; width: 30px;">
                <fmt:message key="encounter.Index.PrintFrom"/>
                :
            </div>
            <img src="${carlos:forHtmlAttribute(ctx)}/images/cal.gif"
                 id="printStartDate_cal" alt="calendar">&nbsp;<input
                type="text" id="printStartDate" name="printStartDate"
                data-clear-date
                style="font-style: italic; border: 1px solid #7682b1; width: 125px; background-color: #FFFFFF;"
                readonly value=""><br>
            <div style="float: left; margin-left: 5px; width: 30px;">
                <fmt:message key="encounter.Index.PrintTo"/>
                :
            </div>
            <img src="${carlos:forHtmlAttribute(ctx)}/images/cal.gif"
                 id="printEndDate_cal" alt="calendar">&nbsp;<input type="text"
                                                                   id="printEndDate" name="printEndDate"
                                                                   data-clear-date
                                                                   style="font-style: italic; border: 1px solid #7682b1; width: 125px; background-color: #FFFFFF;"
                                                                   readonly value=""><br>
            <div style="margin-top: 5px; text-align: center">
                <input type="submit" id="printOp" style="border: 1px solid #7682b1;"
                       value="Print" data-encounter-action="print">

                <input type="submit" id="cancelprintOp"
                       style="border: 1px solid #7682b1;" value="Cancel"
                       data-encounter-action="hide"> <input
                    type="submit" id="clearprintOp" style="border: 1px solid #7682b1;"
                    value="Clear"
                    data-encounter-action="clear">
            </div>

        </form>
    </div>
    <div id="encounterModal"></div>

    <c:if test="${chartUpdatesEnabled}">
    <%@ include file="/WEB-INF/jspf/chart-update-workflow-dialog.jspf" %>
    <script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/ai-chart-updates-modal.js?v=${aiAssetClock.time}" integrity="sha384-elAtA+nrQGyadCSM4V3dCfe7tjB5/vxjHnHVNpspmN6bqBSyiPsVzpfwq8jLkS/O"></script>
    </c:if>
    </body>
</html>
