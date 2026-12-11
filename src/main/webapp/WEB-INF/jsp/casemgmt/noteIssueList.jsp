<%--

    Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
    AJAX issue-list fragment for the active note, including encounter type and clinical flags.
    Uses demographicNo and newNoteIdx request parameters and caseManagementEntryForm
    (request model or patient-specific session fallback). Refresh must finish before saving.
    The encounter date (observation_date) is rendered by NoteObservationDate in its fixed English
    form, never by fmt:formatDate: that formats in the browser's language and, for a language with
    no date format, prints the raw java.sql.Timestamp, which the save could not read (issue #4711).
    Each issue row's Change, Delete and status radios carry the patient issue's casemgmt_issue id
    (data-case-issue-id) and, for a radio, the one attribute it sets (data-issue-field). The page
    sends that id and value captured at the click, and the server resolves the id in the editor's
    list; the list position is never sent, because an editor refresh can rebuild and reorder the
    list while a click is pending (issue #6090). Radios render the issue's stored state.
    @since 2026-09-27 (soft-wrap and save-order documentation)
--%>
<%@page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@page import="io.github.carlos_emr.carlos.casemgmt.web.formbeans.CaseManagementEntryFormBean, io.github.carlos_emr.carlos.commn.model.Facility" %>

<%@page import="io.github.carlos_emr.carlos.PMmodule.model.Program" %>
<%@page import="io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao" %>
<%@page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@page import="io.github.carlos_emr.carlos.casemgmt.web.NoteObservationDate" %>
<%@ include file="/WEB-INF/jsp/casemgmt/taglibs.jsp" %>
<fmt:setBundle basename="oscarResources"/>
<%@ taglib prefix="fn" uri="jakarta.tags.functions" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_casemgmt.notes" rights="r" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_casemgmt.notes");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>
<c:set var="preserveEditor" value="${param.preserveEditor eq 'true'}"/>
<c:set var="ctx" value="${pageContext.request.contextPath}" scope="request"/>
<%
    LoggedInInfo loggedInInfo73557 = LoggedInInfo.getLoggedInInfoFromSession(request);
    String noteIndex = "";
    String encSelect = "encTypeSelect";
    String demoNo = request.getParameter("demographicNo");
    String caseMgmtEntryFrm = io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext.formKey(request, demoNo);
    CaseManagementEntryFormBean frm = (CaseManagementEntryFormBean) request.getAttribute("caseManagementEntryForm");
    if (frm == null) {
        frm = (CaseManagementEntryFormBean) session.getAttribute(caseMgmtEntryFrm);
        request.setAttribute("caseManagementEntryForm", frm);
    }
    request.setAttribute("encSelect", encSelect);
    String observationDateText = NoteObservationDate.format(
            frm == null || frm.getCaseNote() == null ? null : frm.getCaseNote().getObservation_date());
%>
<c:choose>
    <c:when test="${empty caseManagementEntryForm.caseNote.id}">
        <c:choose>
            <c:when test="${not empty param.newNoteIdx}">
                <c:set var="noteIndex" value="${param.newNoteIdx}" />
                <div id="summary${carlos:forHtmlAttribute(param.newNoteIdx)}">
                    <div id="observation${carlos:forHtmlAttribute(param.newNoteIdx)}" style="float: right; margin-right: 3px;">
            </c:when>
            <c:otherwise>
                <c:set var="noteIndex" value="0" />
                <div id="summary0">
                    <div id="observation0" style="float: right; margin-right: 3px;">
            </c:otherwise>
        </c:choose>
    </c:when>
    <c:otherwise>
        <c:set var="noteIndex" value="${caseManagementEntryForm.caseNote.id}" />
        <div style="background-color: #CCCCFF;"
             id="summary${caseManagementEntryForm.caseNote.id}">
            <div id="observation${caseManagementEntryForm.caseNote.id}" style="float: right; margin-right: 3px;">
    </c:otherwise>
</c:choose>
</div>

<div style="margin: 0 3px 0 0;"><span style="float: right;">
    <c:choose>
        <c:when test="${not empty ajaxsave and not preserveEditor}">
            <fmt:message key="encounter.encounterDate.title"/>&nbsp;
            <span id="obs${caseManagementEntryForm.caseNote.id}">
                <carlos:encode value="<%= observationDateText %>"/>
            </span>&nbsp;
            <fmt:message key="encounter.noteRev.title"/>
            <a href="#" onclick="return showHistory('${caseManagementEntryForm.caseNote.id}', event);">
                ${caseManagementEntryForm.caseNote.revision}
            </a>
        </c:when>
        <c:otherwise>
            <fmt:message key="encounter.encounterDate.title"/>&nbsp;
            <img src="${ctx}/images/cal.gif" id="observationDate_cal" alt="calendar">&nbsp;
            <input type="text" id="observationDate" name="observation_date" ondblclick="this.value='';"
                   style="border: none; width: 140px;" readonly
                   value="<carlos:encode value="<%= observationDateText %>" context="htmlAttribute"/>">
            rev
            <a href="#" onclick="return showHistory('${caseManagementEntryForm.caseNote.id}', event);">
                ${caseManagementEntryForm.caseNote.revision}
            </a>
        </c:otherwise>
    </c:choose>
</div>

<div style="margin-left: 3px;"><span style="float: left;">
<fmt:message key="encounter.editors.title"/>:</span>
<c:choose>
    <c:when test="${newNote == 'false'}">
        <ul style="list-style: none inside none; margin: 0;">
            <c:forEach var="editor" items="${caseManagementEntryForm.caseNote.editors}" varStatus="status">
                <c:if test="${status.index % 2 == 0}">
                    <li>${editor.formattedName};
                </c:if>
                <c:if test="${status.index % 2 != 0}">
                    ${editor.formattedName}</li>
                </c:if>
            </c:forEach>
            <c:if test="${not empty caseManagementEntryForm.caseNote.editors and caseManagementEntryForm.caseNote.editors.size() % 2 == 1}">
                </li>
            </c:if>
        </ul>
    </c:when>
    <c:otherwise>
        <div style="margin: 0;">&nbsp;</div>
    </c:otherwise>
</c:choose>
</div>

<%
    Facility currentFacility = loggedInInfo73557.getCurrentFacility();
    String programId = io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext.resolve(request);
    Program currentProgram = null;
    if (programId != null) {
        ProgramDao programDao = (ProgramDao) SpringUtils.getBean(ProgramDao.class);
        currentProgram = programDao.getProgram(Integer.valueOf(programId));
    }
    if (currentFacility.isEnableEncounterTime() || (currentProgram != null && currentProgram.getEnableEncounterTime())) {
%>
<div style="clear: right; margin: 0 30px 0 0; float: right;"><span>
    <c:choose>
        <c:when test="${not empty ajaxsave and not preserveEditor}">
            <fmt:message key="encounter.encounterTime.title"/>:&nbsp;
            <span id="encTimeHr${caseManagementEntryForm.caseNote.id}">
                ${caseManagementEntryForm.caseNote.hourOfEncounterTime}
            </span>:
            <span id="encTimeMin${caseManagementEntryForm.caseNote.id}">
                ${caseManagementEntryForm.caseNote.minuteOfEncounterTime}
            </span>
        </c:when>
        <c:otherwise>
            <fmt:message key="encounter.encounterTime.title"/>:&nbsp;
            <input type="text" tabindex="11" id="hourOfEncounterTime" name="hourOfEncounterTime" maxlength="2"
                   oninput="if (typeof noteIssuesChanged !== 'undefined') noteIssuesChanged = true;"
                   onchange="if (typeof noteIssuesChanged !== 'undefined') noteIssuesChanged = true;"
                   style="border: 1px; width: 20px; height: 12px;"
                   value="${caseManagementEntryForm.caseNote.hourOfEncounterTime}">&nbsp;<b>:</b>&nbsp;
            <input type="text" tabindex="12" id="minuteOfEncounterTime" name="minuteOfEncounterTime" maxlength="2"
                   oninput="if (typeof noteIssuesChanged !== 'undefined') noteIssuesChanged = true;"
                   onchange="if (typeof noteIssuesChanged !== 'undefined') noteIssuesChanged = true;"
                   style="border: 1px; width: 20px; height: 12px;"
                   value="${caseManagementEntryForm.caseNote.minuteOfEncounterTime}">
        </c:otherwise>
    </c:choose>
</span></div>
<%}%>

<%
    if (currentFacility.isEnableEncounterTransportationTime() || (currentProgram != null && currentProgram.getEnableEncounterTransportationTime())) {
%>
<div style="clear: right; margin: 0 30px 0 0; float: right;"><span>
    <c:choose>
        <c:when test="${not empty ajaxsave and not preserveEditor}">
            <fmt:message key="encounter.encounterTransportation.title"/>:&nbsp;
            <span id="encTransTimeHr${caseManagementEntryForm.caseNote.id}">
                ${caseManagementEntryForm.caseNote.hourOfEncTransportationTime}
            </span>:
            <span id="encTransTimeMin${caseManagementEntryForm.caseNote.id}">
                ${caseManagementEntryForm.caseNote.minuteOfEncTransportationTime}
            </span>
        </c:when>
        <c:otherwise>
            <fmt:message key="encounter.encounterTransportation.title"/>:&nbsp;
            <input type="text" tabindex="13" id="hourOfEncTransportationTime" name="hourOfEncTransportationTime" maxlength="2"
                   oninput="if (typeof noteIssuesChanged !== 'undefined') noteIssuesChanged = true;"
                   onchange="if (typeof noteIssuesChanged !== 'undefined') noteIssuesChanged = true;"
                   style="border: 1px; width: 20px; height:12px;"
                   value="${caseManagementEntryForm.caseNote.hourOfEncTransportationTime}">&nbsp;<b>:</b>&nbsp;
            <input type="text" tabindex="14" id="minuteOfEncTransportationTime" name="minuteOfEncTransportationTime" maxlength="2"
                   oninput="if (typeof noteIssuesChanged !== 'undefined') noteIssuesChanged = true;"
                   onchange="if (typeof noteIssuesChanged !== 'undefined') noteIssuesChanged = true;"
                   style="border: 1px; width: 20px; height:12px;"
                   value="${caseManagementEntryForm.caseNote.minuteOfEncTransportationTime}">
        </c:otherwise>
    </c:choose>

</span></div>
<%}%>

<div id="current_note_addon"></div>

<c:set var="encSelect" value="${encSelect}${noteIndex}" />
<div style="clear: right; margin: 0 3px 0 0; float: right;">
    <fmt:message key="encounter.encType.title"/>:&nbsp;
    <span id="encType${carlos:forHtmlAttribute(noteIndex)}">
        <c:choose>
            <c:when test="${empty ajaxsave or preserveEditor}">
                <select id="${carlos:forHtmlAttribute(encSelect)}" class="encTypeCombo" name="caseNote.encounter_type" onchange="noteIssuesChanged = true;">
                    <option value="" ${empty caseManagementEntryForm.caseNote.encounter_type ? 'selected' : ''}></option>
                    <option value="face to face encounter with client" ${caseManagementEntryForm.caseNote.encounter_type == 'face to face encounter with client' ? 'selected' : ''}><fmt:message key="encounter.faceToFaceEnc.title"/></option>
                    <option value="telephone encounter with client" ${caseManagementEntryForm.caseNote.encounter_type == 'telephone encounter with client' ? 'selected' : ''}><fmt:message key="encounter.telephoneEnc.title"/></option>
                    <option value="email encounter with client" ${caseManagementEntryForm.caseNote.encounter_type == 'email encounter with client' ? 'selected' : ''}><fmt:message key="encounter.emailEnc.title"/></option>
                    <option value="encounter without client" ${caseManagementEntryForm.caseNote.encounter_type == 'encounter without client' ? 'selected' : ''}><fmt:message key="encounter.noClientEnc.title"/></option>

                    <c:if test="${loggedInInfo73557.currentFacility.enableGroupNotes}">
                        <option value="group face to face encounter" ${caseManagementEntryForm.caseNote.encounter_type == 'group face to face encounter' ? 'selected' : ''}><fmt:message key="encounter.groupFaceEnc.title"/></option>
                        <option value="group telephone encounter" ${caseManagementEntryForm.caseNote.encounter_type == 'group telephone encounter' ? 'selected' : ''}><fmt:message key="encounter.groupTelephoneEnc.title"/></option>
                        <option value="group encounter with client" ${caseManagementEntryForm.caseNote.encounter_type == 'group encounter with client' ? 'selected' : ''}><fmt:message key="encounter.emailEnc.title"/></option>
                        <option value="group encounter without group" ${caseManagementEntryForm.caseNote.encounter_type == 'group encounter without group' ? 'selected' : ''}><fmt:message key="encounter.groupNoClientEnc.title"/></option>
                    </c:if>
                </select>
            </c:when>
            <c:otherwise>
                "&quot;${carlos:forHtml(caseManagementEntryForm.caseNote.encounter_type == null ? '' : caseManagementEntryForm.caseNote.encounter_type)}&quot;"
            </c:otherwise>
        </c:choose>
    </span>
</div>


<c:set var="numIssues" value="${fn:length(caseManagementEntryForm.caseNote.issues)}"/>

<c:if test="${numIssues > 0}">
    <div style="margin: 0px 0px 0px 3px;">
        <span style="float: left;">
            <fmt:message key="encounter.assignedIssues.title"/>
        </span>
        <ul style="float: left; list-style: circle inside; margin: 0px;">
            <c:forEach var="noteIssue" items="${caseManagementEntryForm.caseNote.issues}">
                <li>${carlos:forHtml(noteIssue.issue.description)}</li>
            </c:forEach>
        </ul>
        <br style="clear: both;">
    </div>
</c:if>

<c:if test="${numIssues == 0}">
    <div style="margin: 0px;">
        <br style="clear: both;">
    </div>
</c:if>



<div id="noteIssues" data-saved-note-id="${carlos:forHtmlAttribute(ajaxsave)}">
    <input type="hidden" name="issueSelectionById" value="true"/>
    <input type="hidden" name="renderedIssueIdentity" value=""/>
    <c:forEach var="renderedIssue" items="${caseManagementEntryForm.issueCheckList}">
        <input type="hidden" name="renderedIssueIdentity"
               value="${carlos:forHtmlAttribute(renderedIssue.issue.id)}:${carlos:forHtmlAttribute(renderedIssue.issue.issue_id)}"/>
    </c:forEach>
    <c:if test="${empty ajaxsave or preserveEditor}">
        <div class="add-issues">
            <label for="issueAutocomplete"><fmt:message key="encounter.Index.assnIssue"/></label>
            <input type="text" id="issueAutocomplete" class="issueAutocomplete" name="issueSearch"
                   size="25" autocomplete="off" onkeypress="return submitIssue(event);">
            <fmt:message key="encounter.assign.title" var="assignIssueLabel"/>
            <input type="button" id="asgnIssues" value="${carlos:forHtmlAttribute(assignIssueLabel)}"
                   onclick="return assignNoteIssue(event);">
        </div>
    </c:if>
    <button type="button" id="toggleIssue" aria-expanded="false"
            aria-controls="noteIssues-resolved noteIssues-unresolved"
            onclick="return toggleIssueChecklist(this);"><fmt:message key="encounter.referenceIssues.title"/></button>
    <div id="noteIssues-resolved" style="margin: 0; background-color: #CCCCFF; display: none;">
        <b><fmt:message key="encounter.referenceResolvedIssues.title"/></b>
        <% int countResolvedIssue = -1; %>
        <table id="setIssueList">
            <c:set var="countResolvedIssue" value="0"/>

<c:forEach var="issueCheckList" items="${caseManagementEntryForm.issueCheckList}" varStatus="status">
    <c:if test="${issueCheckList.issue.resolved == true}">
        <tr>
            <td style="width: 50%; background-color: #CCCCFF;">
                <c:set var="caseIssueId" value="${issueCheckList.issue.id}" />
                <%-- Row controls name the patient issue, not its list position: an editor refresh can
                     rebuild and reorder the list before a click is sent (#6090). --%>
                <c:set var="winame" value="noteIssueDetails${empty caseIssueId ? ('row' += status.index) : caseIssueId}" />

                <c:set var="id" value="noteIssue${status.index}" />

                <c:set var="writeAccess" value="${issueCheckList.issueDisplay.writeAccess}" />
                <c:set var="disabled" value="${!writeAccess}" />

                <input type="checkbox" id="${id}" data-issue-id="<carlos:encode value='${issueCheckList.issue.id}' context='htmlAttribute'/>" data-catalog-issue-id="<carlos:encode value='${issueCheckList.issue.issue_id}' context='htmlAttribute'/>" name="${caseIssueId > 0 ? 'selectedCaseIssueId' : 'selectedCatalogIssueId'}" value="<carlos:encode value='${caseIssueId > 0 ? caseIssueId : issueCheckList.issue.issue_id}' context='htmlAttribute'/>" onchange="noteIssuesChanged = true;" ${issueCheckList.checked == 'on' ? 'checked="checked"' : ''} ${disabled ? 'disabled="disabled"' : ''}/>

                <a href="#" onclick="return displayIssue('${winame}');">
                    ${carlos:forHtml(issueCheckList.issueDisplay.description)}
                </a>

                <c:if test="${issueCheckList.used == false && writeAccess}">
                    &nbsp;
                    <a href="#" data-issue-action="delete" data-case-issue-id="<carlos:encode value='${caseIssueId}' context='htmlAttribute'/>" onclick="return deleteNoteIssue(this, '${winame}');">Delete</a>&nbsp;
                </c:if>

                <c:if test="${writeAccess}">
                <!-- change diagnosis button -->
                &nbsp;
                <a href="#" data-issue-action="change" data-case-issue-id="<carlos:encode value='${caseIssueId}' context='htmlAttribute'/>" onclick="return changeDiagnosisResolved(this.getAttribute('data-case-issue-id'));">Change</a>

                </c:if>

                <div id="${winame}" style="margin-left: 20px; display: none;">
                    <div>
                        <div style="width: 50%; float: left; display: inline;">
                            <input type="radio" id="${winame}-acute-true" name="issueCheckList[${status.index}].issue.acute" value="true" ${disabled ? 'disabled="disabled"' : ''} data-case-issue-id="<carlos:encode value='${caseIssueId}' context='htmlAttribute'/>" data-issue-field="acute" ${issueCheckList.issue.acute == true ? 'checked="checked"' : ''} onchange="return changeNoteIssue(this);"> <label for="${winame}-acute-true">acute</label>
                        </div>
                        <div style="width: 50%; float: left; display: inline; clear: right;">
                            <input type="radio" id="${winame}-acute-false" name="issueCheckList[${status.index}].issue.acute" value="false" ${disabled ? 'disabled="disabled"' : ''} data-case-issue-id="<carlos:encode value='${caseIssueId}' context='htmlAttribute'/>" data-issue-field="acute" ${issueCheckList.issue.acute != true ? 'checked="checked"' : ''} onchange="return changeNoteIssue(this);"> <label for="${winame}-acute-false">chronic</label>
                        </div>
                        <div style="width: 50%; float: left; display: inline;">
                            <input type="radio" id="${winame}-certain-true" name="issueCheckList[${status.index}].issue.certain" value="true" ${disabled ? 'disabled="disabled"' : ''} data-case-issue-id="<carlos:encode value='${caseIssueId}' context='htmlAttribute'/>" data-issue-field="certain" ${issueCheckList.issue.certain == true ? 'checked="checked"' : ''} onchange="return changeNoteIssue(this);"> <label for="${winame}-certain-true">certain</label>
                        </div>
                        <div style="width: 50%; float: left; display: inline; clear: right;">
                            <input type="radio" id="${winame}-certain-false" name="issueCheckList[${status.index}].issue.certain" value="false" ${disabled ? 'disabled="disabled"' : ''} data-case-issue-id="<carlos:encode value='${caseIssueId}' context='htmlAttribute'/>" data-issue-field="certain" ${issueCheckList.issue.certain != true ? 'checked="checked"' : ''} onchange="return changeNoteIssue(this);"> <label for="${winame}-certain-false">uncertain</label>
                        </div>
                        <div style="width: 50%; float: left; display: inline;">
                            <input type="radio" id="${winame}-major-true" name="issueCheckList[${status.index}].issue.major" value="true" ${disabled ? 'disabled="disabled"' : ''} data-case-issue-id="<carlos:encode value='${caseIssueId}' context='htmlAttribute'/>" data-issue-field="major" ${issueCheckList.issue.major == true ? 'checked="checked"' : ''} onchange="return changeNoteIssue(this);"> <label for="${winame}-major-true">major</label>
                        </div>
                        <div style="width: 50%; float: left; display: inline; clear: right;">
                            <input type="radio" id="${winame}-major-false" name="issueCheckList[${status.index}].issue.major" value="false" ${disabled ? 'disabled="disabled"' : ''} data-case-issue-id="<carlos:encode value='${caseIssueId}' context='htmlAttribute'/>" data-issue-field="major" ${issueCheckList.issue.major != true ? 'checked="checked"' : ''} onchange="return changeNoteIssue(this);"> <label for="${winame}-major-false">not major</label>
                        </div>
                        <div style="width: 50%; float: left; display: inline;">
                            <input type="radio" id="${winame}-resolved-true" name="issueCheckList[${status.index}].issue.resolved" value="true" ${disabled ? 'disabled="disabled"' : ''} data-case-issue-id="<carlos:encode value='${caseIssueId}' context='htmlAttribute'/>" data-issue-field="resolved" ${issueCheckList.issue.resolved == true ? 'checked="checked"' : ''} onchange="return changeNoteIssue(this);"> <label for="${winame}-resolved-true">resolved</label>
                        </div>
                        <div style="width: 50%; float: left; display: inline; clear: right;">
                            <input type="radio" id="${winame}-resolved-false" name="issueCheckList[${status.index}].issue.resolved" value="false" ${disabled ? 'disabled="disabled"' : ''} data-case-issue-id="<carlos:encode value='${caseIssueId}' context='htmlAttribute'/>" data-issue-field="resolved" ${issueCheckList.issue.resolved != true ? 'checked="checked"' : ''} onchange="return changeNoteIssue(this);"> <label for="${winame}-resolved-false">unresolved</label>
                        </div>
                        <div style="text-align: center;">
                            <label for="${winame}-role"><fmt:message key="role"/></label>
                            <input type="text" id="${winame}-role" name="issueCheckList[${status.index}].issueDisplay.role" size="10" ${disabled ? 'disabled="disabled"' : ''} />
                        </div>
                    </div>
                </div>
            </td>
        </tr>

        <c:set var="countResolvedIssue" value="${countResolvedIssue + 1}" />
    </c:if>
</c:forEach>
        </table>
    </div>

    <!-- end of div noteIssues-resolved -->

    <% int countUnresolvedIssue = -1; %>
    <div id="noteIssues-unresolved" style="margin: 0px; background-color: #CCCCFF; display: none;">
        <b><fmt:message key="encounter.referenceUnresolvedIssues.title"/></b>

        <table id="setIssueList">
            <c:forEach var="issueCheckList" items="${caseManagementEntryForm.issueCheckList}" varStatus="status">
    <c:if test="${issueCheckList.issue.resolved == false}">

        <c:set var="caseIssueId" value="${issueCheckList.issue.id}" />
        <%-- Row controls name the patient issue, not its list position (#6090). --%>
        <c:set var="winame" value="noteIssueDetails${empty caseIssueId ? ('row' += status.index) : caseIssueId}" />

        <c:set var="countUnresolvedIssue" value="${status.index + 1}" />

        <c:if test="${countUnresolvedIssue % 2 == 0}">
            <tr>
        </c:if>

        <td style="width: 50%; background-color: #CCCCFF;">
            <c:set var="id" value="noteIssue${status.index}" />

            <c:set var="writeAccess" value="${issueCheckList.issueDisplay.writeAccess}" />
            <c:set var="disabled" value="${!writeAccess}" />

            <input type="checkbox" id="${id}" data-issue-id="<carlos:encode value='${issueCheckList.issue.id}' context='htmlAttribute'/>" data-catalog-issue-id="<carlos:encode value='${issueCheckList.issue.issue_id}' context='htmlAttribute'/>" name="${caseIssueId > 0 ? 'selectedCaseIssueId' : 'selectedCatalogIssueId'}" value="<carlos:encode value='${caseIssueId > 0 ? caseIssueId : issueCheckList.issue.issue_id}' context='htmlAttribute'/>" onchange="noteIssuesChanged = true;" ${issueCheckList.checked == 'on' ? 'checked="checked"' : ''} ${disabled ? 'disabled="disabled"' : ''} />

            <a href="#" onclick="return displayIssue('${winame}');">
                ${carlos:forHtml(issueCheckList.issueDisplay.description)}
            </a>

            <c:if test="${issueCheckList.used == false && writeAccess}">
                &nbsp;
                <a href="#" data-issue-action="delete" data-case-issue-id="<carlos:encode value='${caseIssueId}' context='htmlAttribute'/>" onclick="return deleteNoteIssue(this, '${winame}');">Delete</a>
                &nbsp;
            </c:if>

            &nbsp;
            <c:if test="${writeAccess}">
                <a href="#" data-issue-action="change" data-case-issue-id="<carlos:encode value='${caseIssueId}' context='htmlAttribute'/>" onclick="return changeDiagnosisUnresolved(this.getAttribute('data-case-issue-id'));">Change</a>
            </c:if>

            <div id="${winame}" style="margin-left: 20px; display: none;">
                <div>
                    <div style="width: 50%; float: left; display: inline;">
                        <input type="radio" id="${winame}-acute-true" name="issueCheckList[${status.index}].issue.acute" value="true" ${disabled ? 'disabled="disabled"' : ''} data-case-issue-id="<carlos:encode value='${caseIssueId}' context='htmlAttribute'/>" data-issue-field="acute" ${issueCheckList.issue.acute == true ? 'checked="checked"' : ''} onchange="return changeNoteIssue(this);"> <label for="${winame}-acute-true">Acute</label>
                    </div>
                    <div style="width: 50%; float: left; display: inline; clear: right;">
                        <input type="radio" id="${winame}-acute-false" name="issueCheckList[${status.index}].issue.acute" value="false" ${disabled ? 'disabled="disabled"' : ''} data-case-issue-id="<carlos:encode value='${caseIssueId}' context='htmlAttribute'/>" data-issue-field="acute" ${issueCheckList.issue.acute != true ? 'checked="checked"' : ''} onchange="return changeNoteIssue(this);"> <label for="${winame}-acute-false">Chronic</label>
                    </div>
                    <div style="width: 50%; float: left; display: inline;">
                        <input type="radio" id="${winame}-certain-true" name="issueCheckList[${status.index}].issue.certain" value="true" ${disabled ? 'disabled="disabled"' : ''} data-case-issue-id="<carlos:encode value='${caseIssueId}' context='htmlAttribute'/>" data-issue-field="certain" ${issueCheckList.issue.certain == true ? 'checked="checked"' : ''} onchange="return changeNoteIssue(this);"> <label for="${winame}-certain-true">Certain</label>
                    </div>
                    <div style="width: 50%; float: left; display: inline; clear: right;">
                        <input type="radio" id="${winame}-certain-false" name="issueCheckList[${status.index}].issue.certain" value="false" ${disabled ? 'disabled="disabled"' : ''} data-case-issue-id="<carlos:encode value='${caseIssueId}' context='htmlAttribute'/>" data-issue-field="certain" ${issueCheckList.issue.certain != true ? 'checked="checked"' : ''} onchange="return changeNoteIssue(this);"> <label for="${winame}-certain-false">Uncertain</label>
                    </div>
                    <div style="width: 50%; float: left; display: inline;">
                        <input type="radio" id="${winame}-major-true" name="issueCheckList[${status.index}].issue.major" value="true" ${disabled ? 'disabled="disabled"' : ''} data-case-issue-id="<carlos:encode value='${caseIssueId}' context='htmlAttribute'/>" data-issue-field="major" ${issueCheckList.issue.major == true ? 'checked="checked"' : ''} onchange="return changeNoteIssue(this);"> <label for="${winame}-major-true">Major</label>
                    </div>
                    <div style="width: 50%; float: left; display: inline; clear: right;">
                        <input type="radio" id="${winame}-major-false" name="issueCheckList[${status.index}].issue.major" value="false" ${disabled ? 'disabled="disabled"' : ''} data-case-issue-id="<carlos:encode value='${caseIssueId}' context='htmlAttribute'/>" data-issue-field="major" ${issueCheckList.issue.major != true ? 'checked="checked"' : ''} onchange="return changeNoteIssue(this);"> <label for="${winame}-major-false">Not Major</label>
                    </div>
                    <div style="width: 50%; float: left; display: inline;">
                        <input type="radio" id="${winame}-resolved-true" name="issueCheckList[${status.index}].issue.resolved" value="true" ${disabled ? 'disabled="disabled"' : ''} data-case-issue-id="<carlos:encode value='${caseIssueId}' context='htmlAttribute'/>" data-issue-field="resolved" ${issueCheckList.issue.resolved == true ? 'checked="checked"' : ''} onchange="return changeNoteIssue(this);"> <label for="${winame}-resolved-true">Resolved</label>
                    </div>
                    <div style="width: 50%; float: left; display: inline; clear: right;">
                        <input type="radio" id="${winame}-resolved-false" name="issueCheckList[${status.index}].issue.resolved" value="false" ${disabled ? 'disabled="disabled"' : ''} data-case-issue-id="<carlos:encode value='${caseIssueId}' context='htmlAttribute'/>" data-issue-field="resolved" ${issueCheckList.issue.resolved != true ? 'checked="checked"' : ''} onchange="return changeNoteIssue(this);"> <label for="${winame}-resolved-false">Unresolved</label>
                    </div>
                    <div style="text-align: center;">
                        <label for="${winame}-role"><fmt:message key="role"/></label>
                        <input type="text" id="${winame}-role" name="issueCheckList[${status.index}].issueDisplay.role" size="10" ${disabled ? 'disabled="disabled"' : ''} />
                    </div>
                </div>
            </div>
        </td>

        <c:if test="${countUnresolvedIssue % 2 != 0}">
            </tr>
        </c:if>

    </c:if>
</c:forEach>
        </table>
    </div> <!-- end of div noteIssues-unresolved -->
</div>
<!-- end of div noteIssues -->

<div id='autosaveTime' class='sig' style='text-align:center; margin:0px;'
     role='status' aria-live='polite' aria-atomic='true'></div>
<script type="text/javascript">
(function () {
    // AJAX responses re-evaluate this fragment, so keep its declarations isolated.
    <c:if test="${empty ajaxsave}">
        initializeIssueAutocomplete(document.getElementById('noteIssues'));
    </c:if>

    //check to see if we need to update div containers to most recent note id
    //this happens only when we're called thru ajaxsave
    <c:if test="${not empty ajaxsave}">
        destroyNoteIssueAutocomplete();
        var origId = "${carlos:forJavaScriptBlock(origNoteId)}";
        var newId = "${carlos:forJavaScriptBlock(ajaxsave)}";
        var oldDiv;
        var newDiv;
        var prequel = ["n", "sig", "signed", "full", "bgColour", "print", "editWarn"];

        for (var idx = 0; idx < prequel.length; ++idx) {
            oldDiv = prequel[idx] + origId;
            newDiv = prequel[idx] + newId;
            if ($(oldDiv) != null)
                $(oldDiv).id = newDiv;
        }
        updatedNoteId = newId;

        var noteTxt = "${carlos:forJavaScriptBlock(noteTxt)}";
        <c:choose>
            <c:when test="${preserveEditor}">
                // The following chart request can fail: retain the saved editor,
                // its controls and its new revision identity for a safe retry.
                var editor = $(caseNote);
                editor.id = "caseNote_note" + newId;
                caseNote = editor.id;
                document.forms["caseManagementEntryForm"].noteId.value = newId;
                document.forms["caseManagementEntryForm"].note_edit.value = "existing";
                origCaseNote = editor.value;
                origObservationDate = $("observationDate").value;
                noteIssuesChanged = false;
                var printControl = $("print" + newId);
                if (printControl) {
                    var printSelected = noteIsQeued(newId) >= 0;
                    setPrintControlSelected(printControl, printSelected,
                            ctx + "/encounter/graphics/" + (printSelected ? "printerGreen.png" : "printer.png"));
                }
                initializeIssueAutocomplete(document.getElementById('noteIssues'));
            </c:when>
            <c:otherwise>
                completeChangeToView(noteTxt, newId);
            </c:otherwise>
        </c:choose>

        if (origId.substr(0, 1) == "0") {
            // A first save turns a new-note container into a saved one so the print
            // loops (nc1..maxNcId) can find it. The container is not "nc" + origId: the
            // page renders the initial note as nc<offset><idx> ("nc00" for n0) and
            // newNote() as nc0N, so walk up from the note div renamed above instead.
            var savedNoteDiv = $("n" + newId);
            var noteContainer = savedNoteDiv != null ? savedNoteDiv.parentNode : null;
            if (noteContainer != null && noteContainer.id != null && noteContainer.id.indexOf("nc") == 0
                    && typeof maxNcId == "number" && !isNaN(maxNcId)) {
                maxNcId = maxNcId + 1;
                noteContainer.id = "nc" + maxNcId;
            }
        }

        <c:if test="${not empty DateError}">
            alert("${carlos:forJavaScriptBlock(DateError)}");
        </c:if>
    </c:if>
    const backgroundColorId = "bgColour" + "${carlos:forJavaScriptBlock(noteIndex)}";
    const backgroundColorInput = document.getElementById(backgroundColorId);
    let txtColour = "#000000";
    let background = "#CCCCFF";
    if (backgroundColorInput) {
        const txtStyles = backgroundColorInput.value.split(";");
        txtColour = txtStyles[0].substr(txtStyles[0].indexOf("#"));
        background = txtStyles[1].substr(txtStyles[1].indexOf("#"));
    }

    const observationDateInput = document.getElementById("observationDate");
    if (observationDateInput) {
        observationDateInput.style.color = txtColour;
        observationDateInput.style.backgroundColor = background;
    }


	const summaryId = "summary" + "${carlos:forJavaScriptBlock(noteIndex)}";
	const summaryDiv = document.getElementById(summaryId);
	if (summaryDiv) {
		summaryDiv.style.color = txtColour;
		summaryDiv.style.backgroundColor = background;
    }

	const toggleIssueElement = document.getElementById("toggleIssue");
	if (toggleIssueElement) {
		toggleIssueElement.disabled = false;
        toggleIssueElement.setAttribute("aria-expanded", String(showIssue));
	}

    if (showIssue) {
		const resolvedElement = document.getElementById("noteIssues-resolved");
		if (resolvedElement) {
			resolvedElement.style.display = "block"; // Make visible
		}

		const unresolvedElement = document.getElementById("noteIssues-unresolved");
		if (unresolvedElement) {
			unresolvedElement.style.display = "block"; // Make visible
		}
        for (var idx = 0; idx < expandedIssues.length; ++idx)
            displayIssue(expandedIssues[idx]);
    }

    //do we have a custom encounter type?  if so add an option to the encounter type select
    var encounterType = '${carlos:forJavaScriptBlock(caseManagementEntryForm.caseNote.encounter_type)}';
    var selectEnc = "${carlos:forJavaScriptBlock(encSelect)}";
    const selectElement = document.getElementById(selectEnc);
    if (selectElement) {
        if ( selectElement.value == "" && encounterType != "" ) {
            const newOption = document.createElement('option');
            newOption.text = encounterType;
            newOption.value = encounterType;

            try
            {
                selectElement.add(newOption,null); // standards compliant
            }
            catch(ex)
            {
                selectElement.add(newOption); // IE only
            }

			selectElement.selectedIndex = selectElement.options.length - 1;
        }

		try {
        new Autocompleter.SelectBox(selectEnc);
		} catch (error) {
			console.error("Failed to initialize Autocompleter.SelectBox:", error);
		}

    }


    //store observation date so we know if user changes it
    if (observationDateInput) {
        origObservationDate = observationDateInput.value;

        //create calendar
        Calendar.setup({
            inputField: "observationDate",
            ifFormat: "%d-%b-%Y %H:%M",
            showsTime: true,
            button: "observationDate_cal",
            singleClick: true,
            step: 1
        });
    }
}());
</script>
</div>
