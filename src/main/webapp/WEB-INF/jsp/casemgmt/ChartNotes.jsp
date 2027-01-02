<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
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
<%--
    ChartNotes.jsp — Renders the clinical notes panel inside the encounter page.

    Rendered as the CaseManagementView "ajaxView" result into the encounter
    layout's #notCPP container: on chart open through viewFullChart(false), and
    again on every filter or save reload. newEncounterLayout.jsp must never also
    include it server-side; that produced two note panels per chart. Displays
    filtered and sorted clinical notes for a patient, with inline editing, issue
    assignment, and template insertion. Patient-specific links (Browse Notes) use
    the patient this request carries; the login-wide EctSessionBean supplies entry
    metadata only when it belongs to this chart's patient (issue #4556).

    @since 2006-01-01
--%>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="jakarta.tags.functions" prefix="fn" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib prefix="source" tagdir="/WEB-INF/tags" %>
<fmt:setLocale value="${page.bundleLocale}"/>
<fmt:setBundle basename="oscarResources"/>
<c:set var="ctx" value="${pageContext.request.contextPath}" scope="request"/>

<%-- The standalone route loads its own libraries. In #notCPP the layout already
     provides these scripts and explicitly initializes the new panel after insertion. --%>
<script type="text/javascript" src="${pageContext.request.contextPath}/library/jquery/jquery-3.7.1.min.js" integrity="sha384-rrYZg18h8Kng0xHt9B6RkvjX4SYWmG8jlKHtH2q2PvoEk9S6Y4afq1Y5t9ouXU6b"></script>
<script type="text/javascript" src="${pageContext.request.contextPath}/library/jquery/jquery-ui-1.14.2.min.js" integrity="sha384-tBcEcHGtNy7/Mx08+YxuvQ6v6s0N2jgehtFiT+bLtGwTj/txXtB/L5GqXfggm5sS"></script>
<script src="${pageContext.request.contextPath}/js/jqueryNoConflict.js" integrity="sha384-sgEhFZui4zkmOUamM9GCqyDXYbLuf3mQAMKl+kiCKRWagWPCQShN2n/Ibx4Eh6Z7"></script>
<carlos:stylesheet href="/library/jquery/jquery-ui-1.14.2.min.css"/>
<!-- Prototype.js/Scriptaculous removed — using prototype-compat.js shim + carlos-ajax.js (Phase 4d migration) -->
<!-- jQuery.noConflict() frees $ for the Prototype shim; use jQuery() or jQuery.ajax() for jQuery calls -->
<script src="${pageContext.request.contextPath}/share/javascript/prototype-compat.js" integrity="sha384-wspK2g6Nn7yBPzMrSqBV4wVf6G2lOKO6Zmh+fOPKyxDk6Svy69y8+yEdemGU+BTx" type="text/javascript"></script>
<script src="${pageContext.request.contextPath}/share/javascript/carlos-ajax.js" integrity="sha384-twtzqDsB5oe4pAW2xWZ6sZtAIHVfV7WaC2EFDwDQkLc/IGtEWZ72y2K0+oZyeIjA" type="text/javascript"></script>
<!-- vanilla JS autocomplete select box (replaces Scriptaculous Autocompleter.SelectBox) -->
<script src="${pageContext.request.contextPath}/share/javascript/select.js" integrity="sha384-QU9y4/sOQbK5/UuabRg2OUHakE6PPMngz4w9Ah/TGIAlHOMmiG259vL6stigFm1H" type="text/javascript"></script>
<script src="${pageContext.request.contextPath}/js/encounterContext.js" integrity="sha384-g96aquCVY5S9reVcaDMtfmTvz/90ovH1RL0nOYHnaNnOoKMCUXseyRNOW5hDcSRw"
        data-chart-context="${carlos:forHtmlAttribute(page.chartContext)}"></script>
<%@ include file="/WEB-INF/jsp/casemgmt/caseManagementScript.jspf" %>
<div id="topContent" data-chart-notes
     data-context="${pageContext.request.contextPath}"
     data-provider="${carlos:forHtmlAttribute(page.providerNo)}"
     data-patient="${carlos:forHtmlAttribute(page.demographicNo)}"
     data-program="${carlos:forHtmlAttribute(page.programId)}"
     data-today="${carlos:forHtmlAttribute(page.strToday)}"
     data-increment="${carlos:forHtmlAttribute(page.noteIncrement)}"
     data-require-issue="${page.requireIssue ? 'true' : 'false'}"
     data-require-date="${page.requireDate ? 'true' : 'false'}"
     data-lock-error="${carlos:forHtmlAttribute(page.lockError)}">
    <form name="caseManagementViewForm" action="${pageContext.request.contextPath}/CaseManagementView" method="post">
        <c:if test="${not empty page.chartContext}">
            <input type="hidden" name="chartContext" value="${carlos:forHtmlAttribute(page.chartContext)}"/>
        </c:if>
        <input type="hidden" name="demographicNo" value="${carlos:forHtmlAttribute(page.demographicNo)}"/>
        <input type="hidden" name="providerNo" value="${carlos:forHtmlAttribute(page.providerNo)}"/>
        <input type="hidden" name="tab" value="Current Issues"/>
        <input type="hidden" name="hideActiveIssue" id="hideActiveIssue"/>
        <input type="hidden" name="chain" value="list">
        <input type="hidden" id="check_issue" name="check_issue">
        <%-- Today uses an ISO server day so the print calendars can format it in the chart locale. --%>
        <input type="hidden" id="serverDate" value="${carlos:forHtmlAttribute(page.strToday)}"
               data-print-date="${carlos:forHtmlAttribute(page.printDateIso)}">
        <input type="hidden" id="resetFilter" name="resetFilter" value="false">

        <%-- Names the filter in use, so that a shortened list of notes is not read as the whole record.
             notesTakeAppliedFilter() in newCaseManagementView.js fills it from the panel below. --%>
        <div id="filteredresults" role="status" hidden
             style="margin:0 0 5px;padding:4px 8px;border:1px solid #b8860b;background:#fff8dc;color:#000;">
            <strong data-filter-notice hidden><fmt:message key="encounter.filterInUse.msg"/></strong>
            <span data-filter="filter_providers" hidden><strong><fmt:message key="encounter.providers.title"/>:</strong> <span data-filter-values></span></span>
            <c:if test="${not empty page.roles}">
                <span data-filter="filter_roles" hidden><strong><fmt:message key="encounter.roles.title"/>:</strong> <span data-filter-values></span></span>
            </c:if>
            <span data-filter="issues" hidden><strong><fmt:message key="encounter.issues.title"/>:</strong> <span data-filter-values></span></span>
            <span data-filter="note_sort" hidden><strong><fmt:message key="encounter.sort.title"/>:</strong> <span data-filter-values></span></span>
        </div>
        <button type="button" id="quickChart" data-note-action="quick"><fmt:message key="encounter.fullChart.msg"/></button>
        <button type="button" id="notesFilterToggle" aria-controls="filter" aria-expanded="false"
                data-note-action="showFilter"><fmt:message key="encounter.Filter.title"/></button>
        <%-- Calculators drop-down (moved here from the chart header). Each entry opens its calculator
             in a popup from THIS window, so a CARLOS calculator's "paste to note" reaches the open
             note through window.opener. The last argument marks an outside site, which is opened
             without an opener. Buttons, not links: the addresses can carry the patient's sex
             and age, and are never exposed as a followable URL. Behaviour (open/close, Escape,
             click-away) lives in newCaseManagementView.js, because this panel is inserted by
             script and its own inline scripts would not run. Hidden entirely when the clinic has
             switched every calculator off. --%>
        <c:if test="${not empty page.calculators}">
            <style>
                .chart-calculator-item:hover, .chart-calculator-item:focus { background: #e9ecef !important; outline: none; }
            </style>
            <span class="chart-calculators" style="position:relative;display:inline-block;">
                <button type="button" id="chartCalculatorsToggle" aria-haspopup="true" aria-expanded="false"
                        aria-controls="chartCalculatorsMenu"
                        data-note-action="calculators"><fmt:message key="encounter.calculators.button"/> &#9662;</button>
                <span id="chartCalculatorsMenu" role="menu" hidden
                      style="position:absolute;left:0;top:100%;z-index:1000;min-width:240px;background:#fff;border:1px solid #adb5bd;border-radius:4px;box-shadow:0 2px 8px rgba(0,0,0,0.15);padding:4px 0;">
                    <c:forEach var="calculator" items="${page.calculators}">
                        <button type="button" role="menuitem" class="chart-calculator-item"
                                style="display:block;width:100%;text-align:left;border:0;background:none;padding:4px 12px;white-space:nowrap;"
                                data-note-action="calculator" data-height="${carlos:forHtmlAttribute(calculator.popupHeight)}" data-width="${carlos:forHtmlAttribute(calculator.popupWidth)}"
                                data-url="${carlos:forHtmlAttribute(calculator.url)}"
                                data-window="${carlos:forHtmlAttribute(calculator.windowName)}" data-external="${carlos:forHtmlAttribute(calculator.external)}"><fmt:message key="${calculator.labelKey}"/></button>
                    </c:forEach>
                </span>
            </span>
        </c:if>
        <%-- CDS source links, for a patient with imported CDS clinical notes or additional categories
             only; the tag emits no markup for anyone else. They share this row's free space, so the
             notes below start at the same place for every patient. --%>
        <source:cdsChartSourceLinks demographicNo="${page.demographicNo}"/>
        <div id="filter" style="display:none;margin-top: 5px; margin-left: 5px;margin-right: 5px;">
            <fmt:message key="encounter.applyFilter.title" var="applyFilterLabel"/>
            <fmt:message key="encounter.resetFilter.title" var="resetFilterLabel"/>
            <input type="button" value="${carlos:forHtmlAttribute(applyFilterLabel)}" data-note-action="hideFilter"/>
            <input type="button" value="${carlos:forHtmlAttribute(resetFilterLabel)}" data-note-action="filter"/>

            <table style="border-collapse:collapse;width:100%;">
                <tr>
                    <th><fmt:message key="encounter.providers.title"/></th>
                    <%-- No roles are published while programs are off: notes then carry no role to filter by. --%>
                    <c:if test="${not empty page.roles}">
                        <th>Role</th>
                    </c:if>
                    <th><fmt:message key="encounter.sort.title"/></th>
                    <th><fmt:message key="encounter.issues.title"/></th>
                </tr>
                <tr>
                    <td style="border-left:solid #ddddff 3px">
                        <div style="height:150px;overflow:auto">
                            <ul style="padding:0;margin:0;list-style:none inside none">
                                <li>
                                    <label><input type="checkbox" name="filter_providers" value="a" data-note-action="check"/>
                                    <fmt:message key="encounter.sortAll.title"/></label>
                                </li>
                                <c:forEach var="prov" items="${page.providers}">
                                    <li>
                                        <label><input type="checkbox" name="filter_providers" value="${carlos:forHtmlAttribute(prov.providerNo)}" data-note-action="check"/><carlos:encode value="${prov.formattedName}"/></label>
                                    </li>
                                </c:forEach>
                            </ul>
                        </div>
                    </td>
                    <c:if test="${not empty page.roles}">
                        <td style="border-left:solid #ddddff 3px">
                            <div style="height:150px;overflow:auto">
                                <ul style="padding:0;margin:0;list-style:none inside none">
                                    <li>
                                        <label><input type="checkbox" name="filter_roles" value="a" data-note-action="check"/>
                                        <fmt:message key="encounter.sortAll.title"/></label>
                                    </li>
                                    <c:forEach var="role" items="${page.roles}">
                                        <li>
                                            <label><input type="checkbox" name="filter_roles" value="${carlos:forHtmlAttribute(role.id)}" data-note-action="check"/>
                                            <carlos:encode value="${role.name}"/></label>
                                        </li>
                                    </c:forEach>
                                </ul>
                            </div>
                        </td>
                    </c:if>
                    <td style="border-left:solid #ddddff 3px">
                        <div style="height:150px;overflow:auto">
                            <ul style="padding:0;margin:0;list-style:none inside none">
                                <li><label><input type="radio" name="note_sort" value="observation_date_asc"/><fmt:message key="encounter.sortDateAsc.title"/></label></li>
                                <li><label><input type="radio" name="note_sort" value="observation_date_desc"/><fmt:message key="encounter.sortDateDesc.title"/></label></li>
                                <li><label><input type="radio" name="note_sort" value="providerName"/><fmt:message key="encounter.provider.title"/></label></li>
                                <li><label><input type="radio" name="note_sort" value="programName"/><fmt:message key="encounter.program.title"/></label></li>
                                <li><label><input type="radio" name="note_sort" value="roleName"/><fmt:message key="encounter.role.title"/></label></li>
                            </ul>
                        </div>
                    </td>
                    <td style="border-left:solid #ddddff 3px;">
                        <div style="height:150px;overflow:auto">
                            <ul style="padding:0;margin:0;list-style:none inside none">
                                <li>
                                    <label><input type="checkbox" name="issues" value="a" data-note-action="check"/>
                                    <fmt:message key="encounter.sortAll.title"/></label>
                                </li>
                                <li>
                                    <label><input type="checkbox" name="issues" value="n" data-note-action="check"/>None</label>
                                </li>
                                <c:forEach var="issueItem" items="${page.issues}">
                                    <li>
                                        <label><input type="checkbox" name="issues" value="${carlos:forHtmlAttribute(issueItem.id)}" data-note-action="check"/>
                                        ${issueItem.resolved ? '* ' : ''}<carlos:encode value="${issueItem.description}"/></label>
                                    </li>
                                </c:forEach>
                            </ul>
                        </div>
                    </td>
                </tr>
            </table>
        </div>

        <div id="encounterTools">
            <c:if test="${page.showConsentBanner}">
                <div id="informedConsentDiv" style="background-color: orange; padding: 5px; font-weight: bold;">
                    <c:if test="${page.showStudentConsentCheck}">
                        <input type="checkbox" value="" name="studentParticipationConsentCheck"
                               id="studentParticipationConsentCheck" data-note-action="student"/>
                        <label for="studentParticipationConsentCheck"><fmt:message key="casemgmt.chartnotes.studentParticipationConsent"/></label>
                    </c:if>
                    <c:if test="${page.showInformedConsentCheck}">
                        <input type="checkbox" value="" name="informedConsentCheck"
                               id="informedConsentCheck" data-note-action="consent"/>
                        <label for="informedConsentCheck"><fmt:message key="casemgmt.chartnotes.informedConsent"/></label>
                    </c:if>
                </div>
            </c:if>
            <fieldset>
                <legend><fmt:message key="encounter.templateSearch.legend"/></legend>
                <fmt:message key="encounter.templateSearch.legend" var="templateSearchLegend"/>
                <fmt:message key="encounter.templateSearch.namePlaceholder" var="templateNamePlaceholder"/>
                <label for="enTemplate"><img alt="${carlos:forHtmlAttribute(templateSearchLegend)}"
                     src="${pageContext.request.contextPath}/encounter/graphics/edit-find.png"></label>
                <input id="enTemplate" placeholder="${carlos:forHtmlAttribute(templateNamePlaceholder)}"
                       size="${carlos:forHtmlAttribute(fn:length(templateNamePlaceholder) gt 14 ? fn:length(templateNamePlaceholder) + 2 : 16)}"
                       type="text" value="" data-template-key>
                <div class="enTemplate_name_auto_complete" id="enTemplate_list" style="z-index: 1; display: none">&nbsp;</div>
            </fieldset>
        </div>
    </form>
</div>

<dialog id="templatePlacement" aria-labelledby="templatePlacementTitle">
    <form method="dialog">
        <p id="templatePlacementTitle"><fmt:message key="encounter.templatePlacement.title"/> <strong></strong></p>
        <button value="append" autofocus><fmt:message key="encounter.templatePlacement.append"/></button>
        <button value="insert"><fmt:message key="encounter.templatePlacement.insert"/></button>
        <button value="replace"><fmt:message key="encounter.templatePlacement.replace"/></button>
        <button value="cancel"><fmt:message key="global.btnCancel"/></button>
    </form>
</dialog>

<c:set var="outdatedDraftDiscard" value="true"/>
<%@ include file="/WEB-INF/jsp/casemgmt/outdatedDraft.jspf" %>

<%-- Insert smart note templates here --%>
<div style="display:none;" id="templateContainer">
    <div id="templatePlaceholder"></div>
</div>
<%-- Insert smart note templates here --%>
<form name="caseManagementEntryForm" id="caseManagementEntryForm" action="${pageContext.request.contextPath}/CaseManagementEntrySave" method="post">
    <c:if test="${not empty page.chartContext}">
        <input type="hidden" name="chartContext" value="${carlos:forHtmlAttribute(page.chartContext)}"/>
    </c:if>
    <input type="hidden" name="demographicNo" value="${carlos:forHtmlAttribute(page.demographicNo)}"/>
    <input type="hidden" name="includeIssue" value="off"/>
    <input type="hidden" name="appointmentNo" value="${carlos:forHtmlAttribute(page.appointmentNo)}"/>
    <input type="hidden" name="appointmentDate" value="${carlos:forHtmlAttribute(page.appointmentDate)}"/>
    <input type="hidden" name="start_time" value="${carlos:forHtmlAttribute(page.startTime)}"/>
    <input type="hidden" name="billRegion" value="${carlos:forHtmlAttribute(page.billRegion)}"/>
    <input type="hidden" name="apptProvider" value="${carlos:forHtmlAttribute(page.apptProvider)}"/>
    <input type="hidden" name="providerview" value="${carlos:forHtmlAttribute(page.providerView)}"/>
    <input type="hidden" name="toBill" id="toBill" value="false">
    <input type="hidden" name="from" value="casemgmt">
    <input type="hidden" name="change_diagnosis" value="${carlos:forHtmlAttribute(page.changeDiagnosis)}">
    <input type="hidden" name="changeDiagnosisIssueId" value="${carlos:forHtmlAttribute(page.changeDiagnosisIssueId)}">
    <input type="hidden" name="newIssueId" id="newIssueId">
    <input type="hidden" name="newIssueName" id="newIssueName">
    <input type="hidden" name="ajax" value="false">
    <input type="hidden" name="chain" value="">
    <input type="hidden" name="caseNote.program_no" value="${carlos:forHtmlAttribute(page.programId)}">
    <input type="hidden" name="noteId" value="0">
    <input type="hidden" name="encounterDraftId" value="${carlos:forHtmlAttribute(page.encounterDraftId)}">
    <%-- The server knows this page's editor by this name: which draft it stored last, and which form
         to release when the window closes. --%>
    <input type="hidden" name="encounterDraftEditor" value="${carlos:forHtmlAttribute(page.encounterDraftEditor)}">
    <input type="hidden" name="releaseEditor" value="false">
    <%-- A second click on Sign & Save is answered like the first one, which has stored the note. --%>
    <input type="hidden" name="carlosFormSubmission" value="${carlos:forHtmlAttribute(page.submissionToken)}">
    <input type="hidden" name="note_edit" value="">
    <input type="hidden" name="sign" value="off">
    <input type="hidden" name="verify" value="off">
    <input type="hidden" name="forceNote" value="false">
    <input type="hidden" name="newNoteIdx" value="">
    <input type="hidden" name="notes2print" id="notes2print" value="">
    <input type="hidden" name="printCPP" id="printCPP" value="false">
    <input type="hidden" name="printRx" id="printRx" value="false">
    <input type="hidden" name="printLabs" id="printLabs" value="false">
    <input type="hidden" name="printPreventions" id="printPreventions" value="false">
    <input type="hidden" name="printAllergies" id="printAllergies" value="false">
    <input type="hidden" name="encType" id="encType" value="">
    <input type="hidden" name="pType" id="pType" value="">
    <input type="hidden" name="pStartDate" id="pStartDate" value="">
    <input type="hidden" name="pEndDate" id="pEndDate" value="">

    <span id="notesLoading">
        <span class="spinner-border spinner-border-sm me-1" role="status" aria-hidden="true"></span>Loading Notes...
    </span>
    <%-- Shown by notesLoader() when a notes fetch rendered nothing (issue #3609); the link
         asks for the batch again and re-arms the scroll poll. Hidden until then. --%>
    <span id="notesLoadFailed" role="alert" style="display: none;">
        <fmt:message key="encounter.Index.msgNotesLoadFailed"/>
        <button type="button" data-note-action="retry"><fmt:message key="encounter.Index.btnRetryLoadNotes"/></button>
    </span>

    <div id="issueList"
         style="background-color: #FFFFFF; height: 440px; width: 350px; position: absolute; z-index: 1; display: none; overflow: auto;">
        <table id="issueTable" class="enTemplate_name_auto_complete" style="position: relative; left: 0; display: none;">
            <tr>
                <td style="height: 430px; vertical-align: bottom;">
                    <div class="enTemplate_name_auto_complete" id="issueAutocompleteList" style="position: relative; left: 0; display: none;"></div>
                </td>
            </tr>
        </table>
    </div>
    <div id="encMainDivWrapper">
        <div id="encMainDiv" data-chart-patient="${carlos:forHtmlAttribute(page.demographicNo)}"></div>
    </div>
    <div id="control-panel">
        <div class="row">
            <div id="form-control-panel">
                <div id="save-sign-bill-buttons">
                    <%-- "Display eChart Timer" in the provider's eChart preferences (on by default).
                         setTime() in newEncounterLayout.js tolerates the button's absence. --%>
                    <c:if test="${page.showTimer}">
                        <fmt:message key="encounter.Index.pasteTimer" var="pasteTimerTitle"/>
                        <fmt:message key="encounter.Index.toggleTimer" var="toggleTimerTitle"/>
                        <button type="button" data-note-action="pasteTimer" id="aTimer"
                                title="${carlos:forHtmlAttribute(pasteTimerTitle)}">00:00</button>
                        <button type="button" id="toggleTimer" data-note-action="timer"
                                title="${carlos:forHtmlAttribute(toggleTimerTitle)}">
                            <svg xmlns="http://www.w3.org/2000/svg" width="16" height="16" fill="currentColor"
                                 class="bi bi-pause-fill" viewBox="0 0 16 16">
                                <path d="M5.5 3.5A1.5 1.5 0 0 1 7 5v6a1.5 1.5 0 0 1-3 0V5a1.5 1.5 0 0 1 1.5-1.5m5 0A1.5 1.5 0 0 1 12 5v6a1.5 1.5 0 0 1-3 0V5a1.5 1.5 0 0 1 1.5-1.5"></path>
                            </svg>
                        </button>
                    </c:if>
                    <c:if test="${page.clinicGroupNotesEnabled}">
                        <fmt:message key="encounter.Index.btnGroupNote" var="groupNoteTitle"/>
                        <input type="image" src="${pageContext.request.contextPath}/encounter/graphics/group-gnote.png"
                               id="groupNoteImg" data-note-action="group" title="${carlos:forHtmlAttribute(groupNoteTitle)}">
                    </c:if>
                    <fmt:message key="encounter.Index.btnSave" var="saveNoteTitle"/>
                    <fmt:message key="encounter.Index.btnNew" var="newNoteTitle"/>
                    <fmt:message key="encounter.Index.btnSignSave" var="signSaveTitle"/>
                    <fmt:message key="encounter.Index.btnSign" var="signVerifyTitle"/>
                    <fmt:message key="encounter.Index.btnBill" var="billNoteTitle"/>
                    <fmt:message key="global.btnExit" var="exitNoteTitle"/>
                    <fmt:message key="encounter.Index.btnPrint" var="printNoteTitle"/>
                    <input type="image" src="${pageContext.request.contextPath}/encounter/graphics/media-floppy.png"
                           id="saveImg" data-note-action="save" title="${carlos:forHtmlAttribute(saveNoteTitle)}">
                    <input type="image" src="${pageContext.request.contextPath}/encounter/graphics/document-new.png"
                           id="newNoteImg" data-note-action="new" title="${carlos:forHtmlAttribute(newNoteTitle)}">
                    <input type="image" src="${pageContext.request.contextPath}/encounter/graphics/note-save.png"
                           id="signSaveImg" data-note-action="sign" title="${carlos:forHtmlAttribute(signSaveTitle)}">
                    <input type="image" src="${pageContext.request.contextPath}/encounter/graphics/verify-sign.png"
                           id="signVerifyImg" data-note-action="verify" title="${carlos:forHtmlAttribute(signVerifyTitle)}">
                    <c:if test="${page.showBillButton}">
                        <input type="image" src="${pageContext.request.contextPath}/encounter/graphics/dollar-sign-icon.png"
                               data-note-action="bill" title="${carlos:forHtmlAttribute(billNoteTitle)}">
                    </c:if>
                    <input type="image" src="${pageContext.request.contextPath}/encounter/graphics/system-log-out.png"
                           data-note-action="close" title="${carlos:forHtmlAttribute(exitNoteTitle)}">
                    <input type="image" src="${pageContext.request.contextPath}/encounter/graphics/document-print.png"
                           data-note-action="printSetup" title="${carlos:forHtmlAttribute(printNoteTitle)}" id="imgPrintEncounter">
                </div>
            </div>
        </div>
        <div class="row">
            <div id="note-control-panel">
                <c:if test="${not empty page.demographicNo}">
                    <button type="button" data-note-action="browser" data-patient="${carlos:forHtmlAttribute(page.demographicNo)}">
                        <fmt:message key="encounter.Index.BrowseNotes"/></button>
                </c:if>
                <button type="button" data-note-action="all"><fmt:message key="encounter.Index.btnLoadAllNotes"/></button>
                <button type="button" data-note-action="expand"><fmt:message key="encounter.Index.btneExpandLoadedNotes"/></button>
                <button type="button" data-note-action="collapse"><fmt:message key="encounter.Index.btnCollapseLoadedNotes"/></button>
            </div>
        </div>
    </div>
</form>

<script src="${pageContext.request.contextPath}/js/chartNotes.js" integrity="sha384-8zZgkO/s8KcrWJdrakMPdY9A/Z5anXt591k7vArAqwz/cd7wrF5bmU+rbbtDh2oY"></script>
<%-- Only a fully rendered panel may replace the live editor. --%>
<!--carlos-chart-panel-end-->
