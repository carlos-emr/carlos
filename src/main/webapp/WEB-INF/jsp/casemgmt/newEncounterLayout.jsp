<%--


    Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
    SPDX-License-Identifier: GPL-3.0-or-later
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
    Parameters: demographicNo, appointmentNo and encounter view preferences from the controller.
    @since 2026-07-07
--%>



<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setLocale value="${page.bundleLocale}"/>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<%-- lang is the negotiated chart language: assistive technology reads the page in the right
     language (WCAG 3.1.1), and a field report of a chart "in the wrong language" can name
     which language the server actually chose for that load (see newEncounterHeader.jsp). --%>
<html lang="${carlos:forHtmlAttribute(page.languageTag)}">
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <%-- OSCAR 19's eChart window title, "E - LAST, FIRST M 41 years": the patient's name, sex and
             age in the popup's title bar and taskbar entry, so a provider with several charts open
             can tell them apart. --%>
        <title><fmt:message key="encounter.Index.windowTitle"/> - <carlos:encode value="${page.windowPatientTitle}"/></title>
        <c:set var="ctx" value="${pageContext.request.contextPath}" scope="request"/>
        <carlos:stylesheet href="/css/encounterStyles.css"/>
        <%-- The note editor's formatting bar (#4349): Markdown marks in the note text, offered only
             when formatting is on for this provider. --%>
        <c:if test="${page.noteFormattingShown}">
        <fmt:message key="encounter.noteFormat.toolbar" var="noteFormat_toolbar"/>
        <fmt:message key="encounter.noteFormat.bold" var="noteFormat_bold"/>
        <fmt:message key="encounter.noteFormat.italic" var="noteFormat_italic"/>
        <fmt:message key="encounter.noteFormat.heading" var="noteFormat_heading"/>
        <fmt:message key="encounter.noteFormat.bullets" var="noteFormat_bullets"/>
        <fmt:message key="encounter.noteFormat.numbers" var="noteFormat_numbers"/>
        <fmt:message key="encounter.noteFormat.link" var="noteFormat_link"/>
        <fmt:message key="encounter.noteFormat.linkText" var="noteFormat_linkText"/>
        <script src="${pageContext.request.contextPath}/js/noteFormatToolbar.js?v=${carlos:forUriComponent(carlos:assetVersion())}" integrity="sha384-9A5Z/POiP0+HBhv6cBAPD7hSdqzMNRsfEVb2qgtgLO51t2rloMJPWJ8LzGRBNYIu"
                data-toolbar="${carlos:forHtmlAttribute(noteFormat_toolbar)}"
                data-bold="${carlos:forHtmlAttribute(noteFormat_bold)}"
                data-italic="${carlos:forHtmlAttribute(noteFormat_italic)}"
                data-heading="${carlos:forHtmlAttribute(noteFormat_heading)}"
                data-bullets="${carlos:forHtmlAttribute(noteFormat_bullets)}"
                data-numbers="${carlos:forHtmlAttribute(noteFormat_numbers)}"
                data-link="${carlos:forHtmlAttribute(noteFormat_link)}"
                data-link-text="${carlos:forHtmlAttribute(noteFormat_linkText)}"></script>
        </c:if>
        <%-- Font Awesome 6 (bundled locally): the header bar's phone, cell and work-phone glyphs. --%>
        <carlos:stylesheet href="/css/fontawesome-all.min.css"/>
        <carlos:stylesheet href="/library/jquery/jquery-ui-1.14.2.min.css"/>
        <carlos:stylesheet href="/css/oscarRx.css"/>
        <!-- calendar stylesheet -->
        <carlos:stylesheet href="/share/calendar/calendar.css" media="all" title="win2k-cold-1"/>
        <carlos:stylesheet href="/css/print.css" media="print"/>

        <script type="text/javascript" src="${pageContext.request.contextPath}/library/jquery/jquery-3.7.1.min.js" integrity="sha384-rrYZg18h8Kng0xHt9B6RkvjX4SYWmG8jlKHtH2q2PvoEk9S6Y4afq1Y5t9ouXU6b"></script>
        <script type="text/javascript" src="${pageContext.request.contextPath}/library/jquery/jquery-ui-1.14.2.min.js" integrity="sha384-tBcEcHGtNy7/Mx08+YxuvQ6v6s0N2jgehtFiT+bLtGwTj/txXtB/L5GqXfggm5sS"></script>
        <script src="${pageContext.request.contextPath}/js/formOpenGuard.js" integrity="sha384-75snJkV+v0bdpOsOItIXzWDvc4PCz8yMb9KfpNGk3O8Jni7xLDuGjgBK65cxmbNN"></script>
        <script src="${carlos:forHtmlAttribute(ctx)}/js/jqueryNoConflict.js" integrity="sha384-sgEhFZui4zkmOUamM9GCqyDXYbLuf3mQAMKl+kiCKRWagWPCQShN2n/Ibx4Eh6Z7"></script>
        <!-- Prototype.js/Scriptaculous removed — using prototype-compat.js shim + carlos-ajax.js (Phase 4d migration) -->
        <!-- jQuery.noConflict() frees $ for the Prototype shim; use jQuery() or jQuery.ajax() for jQuery calls -->
        <script src="${carlos:forHtmlAttribute(ctx)}/share/javascript/prototype-compat.js" integrity="sha384-wspK2g6Nn7yBPzMrSqBV4wVf6G2lOKO6Zmh+fOPKyxDk6Svy69y8+yEdemGU+BTx" type="text/javascript"></script>
        <script src="${carlos:forHtmlAttribute(ctx)}/share/javascript/carlos-ajax.js" integrity="sha384-twtzqDsB5oe4pAW2xWZ6sZtAIHVfV7WaC2EFDwDQkLc/IGtEWZ72y2K0+oZyeIjA" type="text/javascript"></script>
        <!-- CSRFGuard must load AFTER prototype-compat.js so its XHR.send() interception
             takes final precedence for automatic CSRF token injection -->
        <script src="${carlos:forHtmlAttribute(ctx)}/csrfguard"></script>

        <fmt:message key="encounter.templateSearch.overlayPlaceholder" var="templateSearchPlaceholder"/>
        <fmt:message key="encounter.templateSearch.noMatches" var="templateSearchNoMatches"/>
        <script type="text/javascript" src="${carlos:forHtmlAttribute(ctx)}/js/newEncounterLayout.js?v=${carlos:forUriComponent(carlos:assetVersion())}" integrity="sha384-YmEewfOwWgI5BGHz7GcXtK+ERaEySrd91DXKrvgPQXvNxbTmofH0yHcyUq743xVe"
                data-template-search-placeholder="${carlos:forHtmlAttribute(templateSearchPlaceholder)}"
                data-template-search-no-matches="${carlos:forHtmlAttribute(templateSearchNoMatches)}"></script>

            <%-- for popup menu of forms --%>
        <script src="${carlos:forHtmlAttribute(ctx)}/share/javascript/popupmenu.js" integrity="sha384-4SP+6LqgYmgMih3k/ZwK/8VP8isiL7tK6njEUxw842g2AitBeTJNxMJ1ezDy8FVy" type="text/javascript"></script>
        <script src="${carlos:forHtmlAttribute(ctx)}/share/javascript/menutility.js" integrity="sha384-jZ4kOU0+Bw6RLGU0DJQ9HpoI3t8ZzXpfPQVJ6zMMTA9J6hiY43V8zwrS41xC1QVi" type="text/javascript"></script>

        <!-- main calendar program -->
        <script type="text/javascript" src="${carlos:forHtmlAttribute(ctx)}/share/calendar/calendar.js" integrity="sha384-60uRzsSJmOa61IeRhpvfrK4aurAGKFw9gbvkgzOdWr1BhqmRYkELNs0khcLeq+UR"></script>

        <!-- language for the calendar -->
        <fmt:message key="global.javascript.calendar" var="calendarFile"/>
        <c:choose>
            <c:when test="${calendarFile == 'calendar-fr.js'}"><script src="${carlos:forHtmlAttribute(ctx)}/share/calendar/lang/calendar-fr.js" integrity="sha384-w8yxb5jKiW5cpB5PKhC+pNjfemTa/iLv6ZXp1DqlGDF8usbHjjUQxDSyzN2DyZFF"></script></c:when>
            <c:when test="${calendarFile == 'calendar-es.js'}"><script src="${carlos:forHtmlAttribute(ctx)}/share/calendar/lang/calendar-es.js" integrity="sha384-Q5yhphU5jQ2k6/O/qvRbv0GXOFhPQhp3yzgevUe6BLrpxYli8cGumF/5k5uJziKp"></script></c:when>
            <c:when test="${calendarFile == 'calendar-pl.js'}"><script src="${carlos:forHtmlAttribute(ctx)}/share/calendar/lang/calendar-pl.js" integrity="sha384-tgzXAlL96Wy5GO6j33cq7gQAV6ksflUK0N/5x0IVZMx+/OK8x5QG7CsF0G4cJSiQ"></script></c:when>
            <c:when test="${calendarFile == 'calendar-pt.js'}"><script src="${carlos:forHtmlAttribute(ctx)}/share/calendar/lang/calendar-pt.js" integrity="sha384-IhWr1yWG/V+IuSmS6h4ePwN0kXrRq7PS5udg3nRHF32v0DtK+8s47NKqzEG8UcQC"></script></c:when>
            <c:otherwise><script src="${carlos:forHtmlAttribute(ctx)}/share/calendar/lang/calendar-en.js" integrity="sha384-etVtB4GL8CxWuVQoK4MbGN9dcqBnOZMVgyEMuCNbOd9hoQXQmxKBpFuq15+sasyh"></script></c:otherwise>
        </c:choose>

        <!-- the following script defines the Calendar.setup helper function, which makes adding a calendar a matter of 1 or 2 lines of code. -->
        <script type="text/javascript" src="${carlos:forHtmlAttribute(ctx)}/share/calendar/calendar-setup.js" integrity="sha384-v81FyBA/7l9xgcWA7+1iGuDXPvNlSd9J9JwMsKwXZCw7L5bP2YVB4qfSKJkCAEb0"></script>

        <!-- vanilla JS autocomplete select box (replaces Scriptaculous Autocompleter.SelectBox) -->
        <script type="text/javascript" src="${carlos:forHtmlAttribute(ctx)}/share/javascript/select.js?v=${carlos:forUriComponent(carlos:assetVersion())}" integrity="sha384-QU9y4/sOQbK5/UuabRg2OUHakE6PPMngz4w9Ah/TGIAlHOMmiG259vL6stigFm1H"></script>

        <script src="${carlos:forHtmlAttribute(ctx)}/js/validateTextInputs.js" integrity="sha384-W/2ENEm5lBO+jpGgbH3tcFXyEK+zMDA3q91Z+GcQMU6njUtklP6CPBUnNgBmC6rj"></script>
        <script src="${pageContext.request.contextPath}/js/encounterContext.js" integrity="sha384-g96aquCVY5S9reVcaDMtfmTvz/90ovH1RL0nOYHnaNnOoKMCUXseyRNOW5hDcSRw"
                data-chart-context="${carlos:forHtmlAttribute(page.chartContext)}"
                data-prevention="${carlos:forHtmlAttribute(page.colours.prevention)}"
                data-tickler="${carlos:forHtmlAttribute(page.colours.tickler)}"
                data-disease="${carlos:forHtmlAttribute(page.colours.disease)}"
                data-forms="${carlos:forHtmlAttribute(page.colours.forms)}"
                data-e-forms="${carlos:forHtmlAttribute(page.colours.eForms)}"
                data-documents="${carlos:forHtmlAttribute(page.colours.documents)}"
                data-labs="${carlos:forHtmlAttribute(page.colours.labs)}"
                data-messages="${carlos:forHtmlAttribute(page.colours.messages)}"
                data-measurements="${carlos:forHtmlAttribute(page.colours.measurements)}"
                data-consultation="${carlos:forHtmlAttribute(page.colours.consultation)}"
                data-hrm-documents="${carlos:forHtmlAttribute(page.colours.hrmDocuments)}"
                data-allergy="${carlos:forHtmlAttribute(page.colours.allergy)}"
                data-rx="${carlos:forHtmlAttribute(page.colours.rx)}"
                data-omed="${carlos:forHtmlAttribute(page.colours.omed)}"
                data-risk-factors="${carlos:forHtmlAttribute(page.colours.riskFactors)}"
                data-family-history="${carlos:forHtmlAttribute(page.colours.familyHistory)}"
                data-unresolved-issues="${carlos:forHtmlAttribute(page.colours.unresolvedIssues)}"
                data-resolved-issues="${carlos:forHtmlAttribute(page.colours.resolvedIssues)}"
                data-episode="${carlos:forHtmlAttribute(page.colours.episode)}"
                data-pregancies="${carlos:forHtmlAttribute(page.colours.episode)}"
                data-contacts="${carlos:forHtmlAttribute(page.colours.contacts)}"></script>
<%@ include file="/WEB-INF/jsp/casemgmt/caseManagementScript.jspf" %>

        <c:forEach var="entry" items="${page.chartParams}">
            <meta name="chart-param" data-key="${carlos:forHtmlAttribute(entry.key)}" content="${carlos:forHtmlAttribute(entry.value)}">
        </c:forEach>
        <%-- Matches OSCAR19's CustomInterfaceTag: cme_js alone gates the script tag. The
             echart_show_ocean admin toggle instead gates #ocean_placeholder (see newCaseManagementView.jsp). --%>
        <%-- ChartSpace hosts Ocean in its own widget, so its notes frame does not load it again. --%>
        <c:if test="${page.showOceanScript}">
            <script id="mainScript"
                    src="${pageContext.request.contextPath}/js/custom/ocean/cme.js?no-cache=${carlos:forUriComponent(page.oceanRandom)}&amp;autoRefresh=true" integrity="sha384-iSSpAOMlXt8kxfsOO4xNvgXg0oL+WVFYbLz5axm7zzVRDyBE29JShc/8C4DpyjOD"
                    ocean-host="${carlos:forUriComponent(page.oceanHost)}"></script>
        </c:if>

        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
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
        <script src="${pageContext.request.contextPath}/js/encounterLayout.js?v=${carlos:forUriComponent(carlos:assetVersion())}" integrity="sha384-rD8R9kAIom/Xlm/3QIYvnmkGvFzt+IaXOLA9vRacSkAOpdAW9pVdjcRW2txRaNKP"
                data-context-path="${pageContext.request.contextPath}"
                data-demographic="${carlos:forHtmlAttribute(page.demographicNo)}"
                data-provider="${carlos:forHtmlAttribute(page.providerNo)}"
                data-resident="${page.resident ? 'true' : 'false'}"
                data-notes-only="${page.notesOnly ? 'true' : 'false'}"
                data-message="${carlos:forHtmlAttribute(page.encounterMessage)}"
                data-date-error="${carlos:forHtmlAttribute(page.dateError)}"
                data-appointment="${carlos:forHtmlAttribute(page.appointmentNo)}"
                data-maximize="${carlos:forHtmlAttribute(page.maximize)}"
                data-width="${carlos:forHtmlAttribute(page.windowWidth)}"
                data-height="${carlos:forHtmlAttribute(page.windowHeight)}"
                data-time-mandatory="${page.timeMandatory ? 'true' : 'false'}"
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
                data-enable="${carlos:forHtmlAttribute(page.cppPreferences.enable)}"
                data-social-hx-position="${carlos:forHtmlAttribute(page.cppPreferences.socialHxPosition)}"
                data-medical-hx-position="${carlos:forHtmlAttribute(page.cppPreferences.medicalHxPosition)}"
                data-ongoing-concerns-position="${carlos:forHtmlAttribute(page.cppPreferences.ongoingConcernsPosition)}"
                data-reminders-position="${carlos:forHtmlAttribute(page.cppPreferences.remindersPosition)}"
                data-preventions-display="${carlos:forHtmlAttribute(page.cppPreferences.preventionsDisplay)}"
                data-dx-registry-display="${carlos:forHtmlAttribute(page.cppPreferences.dxRegistryDisplay)}"
                data-forms-display="${carlos:forHtmlAttribute(page.cppPreferences.formsDisplay)}"
                data-eforms-display="${carlos:forHtmlAttribute(page.cppPreferences.eformsDisplay)}"
                data-documents-display="${carlos:forHtmlAttribute(page.cppPreferences.documentsDisplay)}"
                data-labs-display="${carlos:forHtmlAttribute(page.cppPreferences.labsDisplay)}"
                data-measurements-display="${carlos:forHtmlAttribute(page.cppPreferences.measurementsDisplay)}"
                data-consultations-display="${carlos:forHtmlAttribute(page.cppPreferences.consultationsDisplay)}"
                data-hrm-display="${carlos:forHtmlAttribute(page.cppPreferences.hrmDisplay)}"
                data-allergies-display="${carlos:forHtmlAttribute(page.cppPreferences.allergiesDisplay)}"
                data-medications-display="${carlos:forHtmlAttribute(page.cppPreferences.medicationsDisplay)}"
                data-other-meds-display="${carlos:forHtmlAttribute(page.cppPreferences.otherMedsDisplay)}"
                data-risk-factors-display="${carlos:forHtmlAttribute(page.cppPreferences.riskFactorsDisplay)}"
                data-family-hx-display="${carlos:forHtmlAttribute(page.cppPreferences.familyHxDisplay)}"
                data-unresolved-issues-display="${carlos:forHtmlAttribute(page.cppPreferences.unresolvedIssuesDisplay)}"
                data-resolved-issues-display="${carlos:forHtmlAttribute(page.cppPreferences.resolvedIssuesDisplay)}"
                data-episodes-display="${carlos:forHtmlAttribute(page.cppPreferences.episodesDisplay)}"></script>
        <script src="${pageContext.request.contextPath}/js/encounterControls.js" integrity="sha384-L9CunA9CJuLKaXcYGpuV4TDeKqEaKalr6CIHt+e+Fi98P6RY3+m7ushZ23JdXFy8"></script>
        <script src="${pageContext.request.contextPath}/js/chartNotes.js" integrity="sha384-8zZgkO/s8KcrWJdrakMPdY9A/Z5anXt591k7vArAqwz/cd7wrF5bmU+rbbtDh2oY"></script>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/encounter/carlosLeftNavBarDisplay.js" defer="defer"/>
        <c:if test="${page.notesOnly}">
        <style>
            .chartspace-notes #header, .chartspace-notes #leftNavBar, .chartspace-notes #rightNavBar,
            .chartspace-notes #cppBoxes { display: none !important; }
            .chartspace-notes #navigation-layout { display: block !important; }
            .chartspace-notes #content { margin: 0 !important; width: auto !important; left: 0 !important; right: 0 !important; }
            .chartspace-notes #noteEditTxt { box-sizing: border-box; max-width: 100%; }
        </style>
        </c:if>
    </head>
    <%-- The two initial AJAX requests can arrive in either order. Each consumes its own copy once. --%>
    <body id="body" data-timeline-opening="${carlos:forHtmlAttribute(page.formOpening)}"
          data-sidebar-opening="${carlos:forHtmlAttribute(page.formOpening)}" class="encounter-layout${page.notesOnly ? ' chartspace-notes' : ''}">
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
                CaseManagementEntry (chain=list) and renders ChartNotes.jsp into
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
                <br>
                <%-- Enter in a one-line field of this form presses the form's first submit control, so Save is
                     first in the page. The order styles show the pictures as Copy, Archive, Save, Exit. --%>
                <span style="float: right; margin-right: 10px; display: flex; gap: 4px;">
                    <input type="image"
                           src="${carlos:forHtmlAttribute(ctx)}/encounter/graphics/note-save.png"
                           title='<fmt:message key="encounter.Index.btnSignSave"/>' alt='<fmt:message key="encounter.Index.btnSignSave"/>'
                           data-encounter-action="save" style="order: 3; padding-right: 10px;">
                    <input type="image"
                           src="${carlos:forHtmlAttribute(ctx)}/encounter/graphics/copy.png"
                           title='<fmt:message key="encounter.Index.btnCopy"/>' alt='<fmt:message key="encounter.Index.btnCopy"/>'
                           data-encounter-action="copy" style="order: 1;">
                    <input type="image"
                           src="${carlos:forHtmlAttribute(ctx)}/encounter/graphics/edit-cut.png"
                           title='<fmt:message key="encounter.Index.btnArchive"/>' alt='<fmt:message key="encounter.Index.btnArchive"/>'
                           data-encounter-action="archive" style="order: 2; padding-right: 10px;">
                    <input type="image"
                           src="${carlos:forHtmlAttribute(ctx)}/encounter/graphics/system-log-out.png"
                           title='<fmt:message key="global.btnExit"/>' alt='<fmt:message key="global.btnExit"/>'
                           data-encounter-action="cancel" style="order: 4;">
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
                        <c:if test="${page.canPrintCpp}">
                            <button type="button" class="print-section-toggle" id="imgPrintCPP" aria-pressed="false"
                                    title="<fmt:message key="encounter.print.title"/>"
                                    data-print-info="printCPP">
                                <img alt="<fmt:message key="encounter.togglePrintCPP.title"/>"
                                     src="${pageContext.request.contextPath}/encounter/graphics/printer.png">
                            </button>&nbsp;<fmt:message key="encounter.cpp.title"/>
                        </c:if>
                    </td>
                </tr>
                <tr>
                    <td><input type="radio" id="printopAll" name="printop"
                               value="all">
                        <fmt:message key="encounter.Index.PrintAll"/></td>
                    <td>
                        <c:if test="${page.canPrintRx}">
                            <button type="button" class="print-section-toggle" id="imgPrintRx" aria-pressed="false"
                                    title="<fmt:message key="encounter.print.title"/>"
                                    data-print-info="printRx">
                                <img alt="<fmt:message key="encounter.togglePrintRx.title"/>"
                                     src="${pageContext.request.contextPath}/encounter/graphics/printer.png">
                            </button>&nbsp;<fmt:message key="encounter.Rx.title"/>
                        </c:if>
                    </td>
                </tr>
                <tr>
                    <td></td>
                    <td>
                        <c:if test="${page.canPrintLabs}">
                            <button type="button" class="print-section-toggle" id="imgPrintLabs" aria-pressed="false"
                                    title="<fmt:message key="encounter.print.title"/>"
                                    data-print-info="printLabs">
                                <img alt="<fmt:message key="encounter.togglePrintLabs.title"/>"
                                     src="${pageContext.request.contextPath}/encounter/graphics/printer.png">
                            </button>&nbsp;<fmt:message key="encounter.Labs.title"/>
                        </c:if>
                    </td>
                </tr>
                <tr>
                    <td></td>
                    <td>
                        <c:if test="${page.canPrintPreventions}">
                            <button type="button" class="print-section-toggle" id="imgPrintPreventions" aria-pressed="false"
                                    title="<fmt:message key="encounter.print.title"/>"
                                    data-print-info="printPreventions">
                                <img alt="<fmt:message key="encounter.togglePrintPreventions.title"/>"
                                     src="${pageContext.request.contextPath}/encounter/graphics/printer.png">
                            </button>&nbsp;<fmt:message key="encounter.Preventions.title"/>
                        </c:if>
                    </td>
                </tr>
                <tr>
                    <td></td>
                    <td>
                        <c:if test="${page.canPrintAllergies}">
                            <button type="button" class="print-section-toggle" id="imgPrintAllergies" aria-pressed="false"
                                    title="<fmt:message key="encounter.print.title"/>"
                                    data-print-info="printAllergies">
                                <img alt="<fmt:message key="encounter.togglePrintAllergies.title"/>"
                                     src="${pageContext.request.contextPath}/encounter/graphics/printer.png">
                            </button>&nbsp;<fmt:message key="encounter.Allergies.title"/>
                        </c:if>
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

    </body>
</html>
