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
    AJAX issue-list fragment for the active note, including encounter type and clinical flags.
    Uses demographicNo and newNoteIdx request parameters and caseManagementEntryForm
    (request model or patient-specific session fallback). Refresh must finish before saving.
    The encounter date (observation_date) is rendered by NoteObservationDate in its fixed English
    form, never by fmt:formatDate: that formats in the browser's language and, for a language with
    no date format, prints the raw java.sql.Timestamp, which the save could not read (issue #4711).
    @since 2026-09-27 (soft-wrap and save-order documentation)
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="jakarta.tags.functions" prefix="fn" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<c:choose>
    <c:when test="${empty issueList.noteId}">
        <div id="summary${carlos:forHtmlAttribute(issueList.noteIndex)}">
            <div id="observation${carlos:forHtmlAttribute(issueList.noteIndex)}" style="float: right; margin-right: 3px;">
    </c:when>
    <c:otherwise>
        <div style="background-color: #CCCCFF;" id="summary${carlos:forHtmlAttribute(issueList.noteId)}">
            <div id="observation${carlos:forHtmlAttribute(issueList.noteId)}" style="float: right; margin-right: 3px;">
    </c:otherwise>
</c:choose>
</div>

<div style="margin: 0 3px 0 0;"><span style="float: right;">
    <c:choose>
        <c:when test="${issueList.readOnlySaved}">
            <fmt:message key="encounter.encounterDate.title"/>&nbsp;
            <span id="obs${carlos:forHtmlAttribute(issueList.noteId)}">
                <carlos:encode value="${issueList.observationDateText}"/>
            </span>&nbsp;
            <fmt:message key="encounter.noteRev.title"/>
            <a href="#" data-note-action="history" data-note-id="${carlos:forHtmlAttribute(issueList.noteId)}">
                <carlos:encode value="${issueList.revision}"/>
            </a>
        </c:when>
        <c:otherwise>
            <label for="observationDate"><fmt:message key="encounter.encounterDate.title"/></label>&nbsp;
            <img src="${pageContext.request.contextPath}/images/cal.gif" id="observationDate_cal" alt="calendar">&nbsp;
            <input type="text" id="observationDate" name="observation_date" data-observation-date
                   style="border: none; width: 140px;" readonly
                   value="${carlos:forHtmlAttribute(issueList.observationDateText)}">
            rev
            <a href="#" data-note-action="history" data-note-id="${carlos:forHtmlAttribute(issueList.noteId)}">
                <carlos:encode value="${issueList.revision}"/>
            </a>
        </c:otherwise>
    </c:choose>
</span></div>

<div style="margin-left: 3px;"><span style="float: left;">
<fmt:message key="encounter.editors.title"/>:</span>
<c:choose>
    <c:when test="${not issueList.newNote}">
        <ul style="list-style: none inside none; margin: 0;">
            <c:forEach var="editorName" items="${issueList.editorNames}" varStatus="status">
                <c:if test="${status.index % 2 == 0}">
                    <li><carlos:encode value="${editorName}"/>;
                </c:if>
                <c:if test="${status.index % 2 != 0}">
                    <carlos:encode value="${editorName}"/></li>
                </c:if>
            </c:forEach>
            <c:if test="${not empty issueList.editorNames and fn:length(issueList.editorNames) % 2 == 1}">
                </li>
            </c:if>
        </ul>
    </c:when>
    <c:otherwise>
        <div style="margin: 0;">&nbsp;</div>
    </c:otherwise>
</c:choose>
</div>

<c:if test="${issueList.showEncounterTime}">
<div style="clear: right; margin: 0 30px 0 0; float: right;"><span>
    <c:choose>
        <c:when test="${issueList.readOnlySaved}">
            <fmt:message key="encounter.encounterTime.title"/>:&nbsp;
            <span id="encTimeHr${carlos:forHtmlAttribute(issueList.noteId)}">
                <carlos:encode value="${issueList.hourOfEncounterTime}"/>
            </span>:
            <span id="encTimeMin${carlos:forHtmlAttribute(issueList.noteId)}">
                <carlos:encode value="${issueList.minuteOfEncounterTime}"/>
            </span>
        </c:when>
        <c:otherwise>
            <fmt:message key="encounter.encounterTime.title"/>:&nbsp;
            <input type="text" tabindex="11" id="hourOfEncounterTime" name="hourOfEncounterTime" maxlength="2"
                   data-track-issue-input
                   style="border: 1px; width: 20px; height: 12px;"
                   value="${carlos:forHtmlAttribute(issueList.hourOfEncounterTime)}">&nbsp;<b>:</b>&nbsp;
            <input type="text" tabindex="12" id="minuteOfEncounterTime" name="minuteOfEncounterTime" maxlength="2"
                   data-track-issue-input
                   style="border: 1px; width: 20px; height: 12px;"
                   value="${carlos:forHtmlAttribute(issueList.minuteOfEncounterTime)}">
        </c:otherwise>
    </c:choose>
</span></div>
</c:if>

<div id="current_note_addon"></div>

<div style="clear: right; margin: 0 3px 0 0; float: right;">
    <fmt:message key="encounter.encType.title"/>:&nbsp;
    <span id="encType${carlos:forHtmlAttribute(issueList.noteIndex)}">
        <c:choose>
            <c:when test="${not issueList.readOnlySaved}">
                <select id="${carlos:forHtmlAttribute(issueList.encSelectId)}" class="encTypeCombo" name="caseNote.encounter_type" data-track-issue-change>
                    <option value="" ${empty issueList.encounterType ? 'selected' : ''}></option>
                    <option value="face to face encounter with client" ${issueList.encounterType == 'face to face encounter with client' ? 'selected' : ''}><fmt:message key="encounter.faceToFaceEnc.title"/></option>
                    <option value="telephone encounter with client" ${issueList.encounterType == 'telephone encounter with client' ? 'selected' : ''}><fmt:message key="encounter.telephoneEnc.title"/></option>
                    <option value="email encounter with client" ${issueList.encounterType == 'email encounter with client' ? 'selected' : ''}><fmt:message key="encounter.emailEnc.title"/></option>
                    <option value="encounter without client" ${issueList.encounterType == 'encounter without client' ? 'selected' : ''}><fmt:message key="encounter.noClientEnc.title"/></option>

                    <c:if test="${issueList.groupNotesEnabled}">
                        <option value="group face to face encounter" ${issueList.encounterType == 'group face to face encounter' ? 'selected' : ''}><fmt:message key="encounter.groupFaceEnc.title"/></option>
                        <option value="group telephone encounter" ${issueList.encounterType == 'group telephone encounter' ? 'selected' : ''}><fmt:message key="encounter.groupTelephoneEnc.title"/></option>
                        <option value="group encounter with client" ${issueList.encounterType == 'group encounter with client' ? 'selected' : ''}><fmt:message key="encounter.groupClientEnc.title"/></option>
                        <option value="group encounter without group" ${issueList.encounterType == 'group encounter without group' ? 'selected' : ''}><fmt:message key="encounter.groupNoClientEnc.title"/></option>
                    </c:if>
                </select>
            </c:when>
            <c:otherwise>
                "&quot;<carlos:encode value="${issueList.encounterType}"/>&quot;"
            </c:otherwise>
        </c:choose>
    </span>
</div>

<c:choose>
    <c:when test="${not empty issueList.assignedIssueDescriptions}">
        <div style="margin: 0px 0px 0px 3px;">
            <span style="float: left;">
                <fmt:message key="encounter.assignedIssues.title"/>
            </span>
            <ul style="float: left; list-style: circle inside; margin: 0px;">
                <c:forEach var="desc" items="${issueList.assignedIssueDescriptions}">
                    <li><carlos:encode value="${desc}"/></li>
                </c:forEach>
            </ul>
            <br style="clear: both;">
        </div>
    </c:when>
    <c:otherwise>
        <div style="margin: 0px;">
            <br style="clear: both;">
        </div>
    </c:otherwise>
</c:choose>

<div id="noteIssues" data-saved-note-id="${carlos:forHtmlAttribute(issueList.savedNoteId)}" data-group-note-charts="${carlos:forHtmlAttribute(issueList.groupNoteCharts)}">
    <input type="hidden" name="renderedIssueIdentity" value=""/>
    <c:forEach var="identity" items="${issueList.renderedIdentities}">
        <input type="hidden" name="renderedIssueIdentity" value="${carlos:forHtmlAttribute(identity)}"/>
    </c:forEach>
    <c:if test="${not issueList.readOnlySaved}">
        <div class="add-issues">
            <label for="issueAutocomplete"><fmt:message key="encounter.Index.assnIssue"/></label>
            <input type="text" id="issueAutocomplete" class="issueAutocomplete" name="issueSearch"
                   size="25" autocomplete="off" data-issue-key>
            <fmt:message key="encounter.assign.title" var="assignIssueLabel"/>
            <input type="button" id="asgnIssues" value="${carlos:forHtmlAttribute(assignIssueLabel)}"
                   data-note-action="assignNoteIssue">
        </div>
    </c:if>
    <button type="button" id="toggleIssue" aria-expanded="false"
            aria-controls="noteIssues-resolved noteIssues-unresolved"
            data-note-action="toggleIssueChecklist"><fmt:message key="encounter.referenceIssues.title"/></button>
    <div id="noteIssues-resolved" style="margin: 0; background-color: #CCCCFF; display: none;">
        <b><fmt:message key="encounter.referenceResolvedIssues.title"/></b>
        <table id="setIssueList">
            <c:forEach var="row" items="${issueList.resolvedIssues}">
                <c:set var="winame" value="${carlos:forHtmlAttribute(row.winame)}"/>
                <c:set var="disabled" value="${!row.writeAccess}"/>
                <tr>
                    <td style="width: 50%; background-color: #CCCCFF;">
                        <input type="checkbox" id="noteIssue${carlos:forHtmlAttribute(row.index)}"
                               data-issue-id="${carlos:forHtmlAttribute(row.issueId)}"
                               data-catalog-issue-id="${carlos:forHtmlAttribute(row.catalogIssueId)}"
                               name="issueCheckList[${carlos:forHtmlAttribute(row.index)}].checked"
                               value="on" data-track-issue-change
                               ${row.checked ? 'checked="checked"' : ''}
                               ${disabled ? 'disabled="disabled"' : ''}/>

                        <a href="#" data-note-action="displayIssue" data-issue-window="${winame}">
                            <carlos:encode value="${row.description}"/>
                        </a>

                        <c:if test="${not row.used and row.writeAccess}">
                            &nbsp;
                            <button type="button" data-note-action="issueDelete">Delete</button>&nbsp;
                        </c:if>

                        <c:if test="${row.writeAccess}">
                            &nbsp;
                            <button type="button" data-issue-id="${carlos:forHtmlAttribute(row.issueId)}"
                                    data-catalog-issue-id="${carlos:forHtmlAttribute(row.catalogIssueId)}"
                                    data-note-action="changeDiagnosisResolved">Change</button>
                        </c:if>

                        <div id="${winame}" style="margin-left: 20px; display: none;">
                            <div>
                                <div style="width: 50%; float: left; display: inline;">
                                    <input type="radio" id="${winame}-acute-true" name="issueCheckList[${carlos:forHtmlAttribute(row.index)}].issue.acute" value="true" ${disabled ? 'disabled="disabled"' : ''} data-issue-mutation> <label for="${winame}-acute-true">acute</label>
                                </div>
                                <div style="width: 50%; float: left; display: inline; clear: right;">
                                    <input type="radio" id="${winame}-acute-false" name="issueCheckList[${carlos:forHtmlAttribute(row.index)}].issue.acute" value="false" ${disabled ? 'disabled="disabled"' : ''} data-issue-mutation> <label for="${winame}-acute-false">chronic</label>
                                </div>
                                <div style="width: 50%; float: left; display: inline;">
                                    <input type="radio" id="${winame}-certain-true" name="issueCheckList[${carlos:forHtmlAttribute(row.index)}].issue.certain" value="true" ${disabled ? 'disabled="disabled"' : ''} data-issue-mutation> <label for="${winame}-certain-true">certain</label>
                                </div>
                                <div style="width: 50%; float: left; display: inline; clear: right;">
                                    <input type="radio" id="${winame}-certain-false" name="issueCheckList[${carlos:forHtmlAttribute(row.index)}].issue.certain" value="false" ${disabled ? 'disabled="disabled"' : ''} data-issue-mutation> <label for="${winame}-certain-false">uncertain</label>
                                </div>
                                <div style="width: 50%; float: left; display: inline;">
                                    <input type="radio" id="${winame}-major-true" name="issueCheckList[${carlos:forHtmlAttribute(row.index)}].issue.major" value="true" ${disabled ? 'disabled="disabled"' : ''} data-issue-mutation> <label for="${winame}-major-true">major</label>
                                </div>
                                <div style="width: 50%; float: left; display: inline; clear: right;">
                                    <input type="radio" id="${winame}-major-false" name="issueCheckList[${carlos:forHtmlAttribute(row.index)}].issue.major" value="false" ${disabled ? 'disabled="disabled"' : ''} data-issue-mutation> <label for="${winame}-major-false">not major</label>
                                </div>
                                <div style="width: 50%; float: left; display: inline;">
                                    <input type="radio" id="${winame}-resolved-true" name="issueCheckList[${carlos:forHtmlAttribute(row.index)}].issue.resolved" value="true" ${disabled ? 'disabled="disabled"' : ''} data-issue-mutation> <label for="${winame}-resolved-true">resolved</label>
                                </div>
                                <div style="width: 50%; float: left; display: inline; clear: right;">
                                    <input type="radio" id="${winame}-resolved-false" name="issueCheckList[${carlos:forHtmlAttribute(row.index)}].issue.resolved" value="false" ${disabled ? 'disabled="disabled"' : ''} data-issue-mutation> <label for="${winame}-resolved-false">unresolved</label>
                                </div>
                                <div style="text-align: center;">
                                    <fmt:message key="role"/>: <carlos:encode value="${row.role}"/>
                                </div>
                            </div>
                        </div>
                    </td>
                </tr>
            </c:forEach>
        </table>
    </div>

    <!-- end of div noteIssues-resolved -->

    <div id="noteIssues-unresolved" style="margin: 0px; background-color: #CCCCFF; display: none;">
        <b><fmt:message key="encounter.referenceUnresolvedIssues.title"/></b>

        <table id="setIssueList">
            <c:forEach var="row" items="${issueList.unresolvedIssues}">
                <c:set var="winame" value="${carlos:forHtmlAttribute(row.winame)}"/>
                <c:set var="disabled" value="${!row.writeAccess}"/>
                <c:set var="countUnresolvedIssue" value="${row.index + 1}"/>
                <c:if test="${countUnresolvedIssue % 2 == 0}">
                    <tr>
                </c:if>

                <td style="width: 50%; background-color: #CCCCFF;">
                    <input type="checkbox" id="noteIssue${carlos:forHtmlAttribute(row.index)}"
                           data-issue-id="${carlos:forHtmlAttribute(row.issueId)}"
                           data-catalog-issue-id="${carlos:forHtmlAttribute(row.catalogIssueId)}"
                           name="issueCheckList[${carlos:forHtmlAttribute(row.index)}].checked"
                           value="on" data-track-issue-change
                           ${row.checked ? 'checked="checked"' : ''}
                           ${disabled ? 'disabled="disabled"' : ''}/>

                    <a href="#" data-note-action="displayIssue" data-issue-window="${winame}">
                        <carlos:encode value="${row.description}"/>
                    </a>

                    <c:if test="${not row.used and row.writeAccess}">
                        &nbsp;
                        <button type="button" data-note-action="issueDelete">Delete</button>
                        &nbsp;
                    </c:if>

                    &nbsp;
                    <c:if test="${row.writeAccess}">
                        <button type="button" data-issue-id="${carlos:forHtmlAttribute(row.issueId)}"
                                data-catalog-issue-id="${carlos:forHtmlAttribute(row.catalogIssueId)}"
                                data-note-action="changeDiagnosisUnresolved">Change</button>
                    </c:if>

                    <div id="${winame}" style="margin-left: 20px; display: none;">
                        <div>
                            <div style="width: 50%; float: left; display: inline;">
                                <input type="radio" id="${winame}-acute-true" name="issueCheckList[${carlos:forHtmlAttribute(row.index)}].issue.acute" value="true" ${disabled ? 'disabled="disabled"' : ''} data-issue-mutation> <label for="${winame}-acute-true">Acute</label>
                            </div>
                            <div style="width: 50%; float: left; display: inline; clear: right;">
                                <input type="radio" id="${winame}-acute-false" name="issueCheckList[${carlos:forHtmlAttribute(row.index)}].issue.acute" value="false" ${disabled ? 'disabled="disabled"' : ''} data-issue-mutation> <label for="${winame}-acute-false">Chronic</label>
                            </div>
                            <div style="width: 50%; float: left; display: inline;">
                                <input type="radio" id="${winame}-certain-true" name="issueCheckList[${carlos:forHtmlAttribute(row.index)}].issue.certain" value="true" ${disabled ? 'disabled="disabled"' : ''} data-issue-mutation> <label for="${winame}-certain-true">Certain</label>
                            </div>
                            <div style="width: 50%; float: left; display: inline; clear: right;">
                                <input type="radio" id="${winame}-certain-false" name="issueCheckList[${carlos:forHtmlAttribute(row.index)}].issue.certain" value="false" ${disabled ? 'disabled="disabled"' : ''} data-issue-mutation> <label for="${winame}-certain-false">Uncertain</label>
                            </div>
                            <div style="width: 50%; float: left; display: inline;">
                                <input type="radio" id="${winame}-major-true" name="issueCheckList[${carlos:forHtmlAttribute(row.index)}].issue.major" value="true" ${disabled ? 'disabled="disabled"' : ''} data-issue-mutation> <label for="${winame}-major-true">Major</label>
                            </div>
                            <div style="width: 50%; float: left; display: inline; clear: right;">
                                <input type="radio" id="${winame}-major-false" name="issueCheckList[${carlos:forHtmlAttribute(row.index)}].issue.major" value="false" ${disabled ? 'disabled="disabled"' : ''} data-issue-mutation> <label for="${winame}-major-false">Not Major</label>
                            </div>
                            <div style="width: 50%; float: left; display: inline;">
                                <input type="radio" id="${winame}-resolved-true" name="issueCheckList[${carlos:forHtmlAttribute(row.index)}].issue.resolved" value="true" ${disabled ? 'disabled="disabled"' : ''} data-issue-mutation> <label for="${winame}-resolved-true">Resolved</label>
                            </div>
                            <div style="width: 50%; float: left; display: inline; clear: right;">
                                <input type="radio" id="${winame}-resolved-false" name="issueCheckList[${carlos:forHtmlAttribute(row.index)}].issue.resolved" value="false" ${disabled ? 'disabled="disabled"' : ''} data-issue-mutation> <label for="${winame}-resolved-false">Unresolved</label>
                            </div>
                            <div style="text-align: center;">
                                <fmt:message key="role"/>: <carlos:encode value="${row.role}"/>
                            </div>
                        </div>
                    </div>
                </td>

                <c:if test="${countUnresolvedIssue % 2 != 0}">
                    </tr>
                </c:if>
            </c:forEach>
        </table>
    </div> <!-- end of div noteIssues-unresolved -->
</div>
<!-- end of div noteIssues -->

<div id="autosaveTime" class="sig" style="text-align:center; margin:0px;"
     role="status" aria-live="polite" aria-atomic="true"></div>
<span hidden data-issue-fields
      data-original-id="${carlos:forHtmlAttribute(issueList.origNoteId)}"
      data-saved-id="${carlos:forHtmlAttribute(issueList.savedNoteId)}"
      data-preserve="${issueList.preserveEditor ? 'true' : 'false'}"
      data-note-text="${carlos:forHtmlAttribute(issueList.noteText)}"
      data-date-error="${carlos:forHtmlAttribute(issueList.dateError)}"
      data-index="${carlos:forHtmlAttribute(issueList.noteIndex)}"
      data-encounter-type="${carlos:forHtmlAttribute(issueList.encounterType)}"
      data-select="${carlos:forHtmlAttribute(issueList.encSelectId)}"></span>
</div>
