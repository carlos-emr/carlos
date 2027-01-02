
<%--


    Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
    Classic case-management note entry page with issue selection and soft-wrapped clinical text.
    Uses the caseManagementEntryForm model and showResolved request parameter; preserves
    patient/provider scope and typed line breaks when editing and saving.
    @since 2026-09-27 (soft-wrap and save-order documentation)
--%>



<%-- Updated by Eugene Petruhin on 24 dec 2008 while fixing #2459538 --%>
<%-- Updated by Eugene Petruhin on 09 jan 2009 while fixing #2482832 & #2494061 --%>

<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.response.locale.language)}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title>Case Management</title>
    <carlos:stylesheet href="/css/carlosPage.css"/>
    <carlos:stylesheet href="/css/casemgmt.css"/>
    <carlos:script src="/js/global.js" defer="defer"/>
    <carlos:script src="/share/javascript/carlosCsrfForm.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/casemgmt/caseManagementEntry.js" defer="defer"/>
</head>
<body>
<c:choose>
<c:when test="${page.canEditNotes}">
    <fmt:message var="groupNoteReplaceText" key="encounter.groupNote.replaceCopies.msg"/>
    <%@ include file="/WEB-INF/jsp/casemgmt/outdatedDraft.jspf" %>
    <form name="caseManagementEntryForm" id="caseManagementEntryForm"
          data-start="casemgmt.entry"
          data-settings="${carlos:forJsonAttribute(page.settings)}"
          data-lock-pending="${page.lockPending ? 'true' : 'false'}"
          data-text-stored="${page.textStored ? 'true' : 'false'}"
          action="${pageContext.request.contextPath}/CaseManagementEntrySave" method="post">
        <c:if test="${not empty page.chartContext}">
            <input type="hidden" name="chartContext" value="${carlos:forHtmlAttribute(page.chartContext)}"/>
        </c:if>
        <input type="hidden" name="chain" id="chain"/>
        <input type="hidden" name="demographicNo" id="demographicNo" value="${carlos:forHtmlAttribute(page.demographicNo)}"/>
        <input type="hidden" name="providerNo" id="providerNo" value="${carlos:forHtmlAttribute(page.providerNo)}"/>
        <input type="hidden" name="caseNote.program_no" value="${carlos:forHtmlAttribute(page.programId)}"/>
        <input type="hidden" name="replaceGroupNote" value="false" data-group-note-charts="${carlos:forHtmlAttribute(page.groupNoteCharts)}"
               data-question="${carlos:forHtmlAttribute(groupNoteReplaceText)}"/>
        <input type="hidden" name="noteId" value="${carlos:forHtmlAttribute(page.noteId)}"/>
        <input type="hidden" name="encounterDraftId" value="${carlos:forHtmlAttribute(page.encounterDraftId)}">
        <input type="hidden" name="encounterDraftEditor" value="${carlos:forHtmlAttribute(page.encounterDraftEditor)}">
        <%-- A second click on Save and Exit is answered like the first one, which has stored the note. --%>
        <input type="hidden" name="carlosFormSubmission" value="${carlos:forHtmlAttribute(page.submissionToken)}">
        <c:if test="${page.fromCasemgmt}">
            <input type="hidden" name="from" value="casemgmt"/>
        </c:if>
        <input type="hidden" name="addIssue" value="null"/>
        <input type="hidden" name="deleteId" value="0"/>
        <input type="hidden" name="renderedIssueIdentity" value=""/>
        <c:forEach var="identity" items="${page.renderedIdentities}">
            <input type="hidden" name="renderedIssueIdentity" value="${carlos:forHtmlAttribute(identity)}"/>
        </c:forEach>

        <b><fmt:message key="casemanagementEntry.clientname"/>
            <i><carlos:encode value="${page.demoName}"/></i>
            <br>
            &nbsp; &nbsp; &nbsp; &nbsp; &nbsp; &nbsp; Age:
            <i><carlos:encode value="${page.demoAge}"/></i>
            <br>
            &nbsp; &nbsp; &nbsp; &nbsp; &nbsp; &nbsp; DOB:
            <i><carlos:encode value="${page.demoDOB}"/></i></b>
        <br><br>

        <b><fmt:message key="casemanagementEntry.issueassociationview"/></b>

        <table class="cell-spacing-1 cell-padding-0" style="width: 90%; border: 0; background-color: #C0C0C0;">
            <tr class="title">
                <th scope="col"></th>
                <th scope="col"><fmt:message key="casemanagementEntry.Issue"/></th>
                <th scope="col"><fmt:message key="casemanagementEntry.Acute"/></th>
                <th scope="col"><fmt:message key="casemanagementEntry.Certain"/></th>
                <th scope="col"><fmt:message key="casemanagementEntry.Major"/></th>
                <th scope="col"><fmt:message key="casemanagementEntry.Resolved"/></th>
                <th scope="col"><fmt:message key="casemanagementEntry.Type"/></th>
                <th scope="col"></th>
            </tr>

            <c:forEach var="row" items="${page.issues}">
                <c:if test="${row.visible}">
                    <tr class="align-center" style="background-color: ${row.evenRow ? '#EEEEFF' : 'white'};">
                        <td>
                            <input type="checkbox" id="issue-check-${carlos:forHtmlAttribute(row.index)}"
                                   name="issueCheckList[${carlos:forHtmlAttribute(row.index)}].checked"
                                   data-on-change="casemgmt.entry.markChanged"
                                   ${row.checkboxDisabled ? 'disabled' : ''}/>
                        </td>
                        <td style="${row.allergy ? 'background-color: yellow;' : ''}">
                            <label for="issue-check-${carlos:forHtmlAttribute(row.index)}"><carlos:encode value="${row.description}"/></label>
                        </td>
                        <td>
                            <label for="issue-acute-${carlos:forHtmlAttribute(row.index)}" class="carlos-visually-hidden"><fmt:message key="casemanagementEntry.Acute"/></label>
                            <select id="issue-acute-${carlos:forHtmlAttribute(row.index)}" name="issueCheckList[${carlos:forHtmlAttribute(row.index)}].issueDisplay.acute" ${row.fieldDisabled ? 'disabled' : ''}>
                                <option value="acute" ${row.acute == 'acute' ? 'selected' : ''}>acute</option>
                                <option value="chronic" ${row.acute == 'chronic' ? 'selected' : ''}>chronic</option>
                            </select>
                        </td>
                        <td>
                            <label for="issue-certain-${carlos:forHtmlAttribute(row.index)}" class="carlos-visually-hidden"><fmt:message key="casemanagementEntry.Certain"/></label>
                            <select id="issue-certain-${carlos:forHtmlAttribute(row.index)}" name="issueCheckList[${carlos:forHtmlAttribute(row.index)}].issueDisplay.certain" ${row.fieldDisabled ? 'disabled' : ''}>
                                <option value="certain" ${row.certain == 'certain' ? 'selected' : ''}>certain</option>
                                <option value="uncertain" ${row.certain == 'uncertain' ? 'selected' : ''}>uncertain</option>
                            </select>
                        </td>
                        <td>
                            <label for="issue-major-${carlos:forHtmlAttribute(row.index)}" class="carlos-visually-hidden"><fmt:message key="casemanagementEntry.Major"/></label>
                            <select id="issue-major-${carlos:forHtmlAttribute(row.index)}" name="issueCheckList[${carlos:forHtmlAttribute(row.index)}].issueDisplay.major" ${row.fieldDisabled ? 'disabled' : ''}>
                                <option value="major" ${row.major == 'major' ? 'selected' : ''}>major</option>
                                <option value="not major" ${row.major == 'not major' ? 'selected' : ''}>not major</option>
                            </select>
                        </td>
                        <td>
                            <label for="issue-resolved-${carlos:forHtmlAttribute(row.index)}" class="carlos-visually-hidden"><fmt:message key="casemanagementEntry.Resolved"/></label>
                            <select id="issue-resolved-${carlos:forHtmlAttribute(row.index)}" name="issueCheckList[${carlos:forHtmlAttribute(row.index)}].issueDisplay.resolved" ${row.fieldDisabled ? 'disabled' : ''}>
                                <option value="resolved" ${row.resolved == 'resolved' ? 'selected' : ''}>resolved</option>
                                <option value="unresolved" ${row.resolved == 'unresolved' ? 'selected' : ''}>unresolved</option>
                            </select>
                        </td>
                        <td><carlos:encode value="${row.role}"/></td>
                        <td>
                            <c:choose>
                                <c:when test="${row.local}">
                                    <c:if test="${not row.used}">
                                        <button type="submit" name="caseIssueId" value="${carlos:forHtmlAttribute(row.issueIdentity)}"
                                                formaction="${pageContext.request.contextPath}/CaseManagementEntryIssueDelete">
                                            Delete
                                        </button>
                                    </c:if>
                                    <button type="submit" name="changeDiagnosisIssueId" value="${carlos:forHtmlAttribute(row.issueIdentity)}"
                                            formaction="${pageContext.request.contextPath}/CaseManagementEntryChangeDiagnosis">
                                        Change Issue
                                    </button>
                                </c:when>
                                <c:otherwise>
                                    <fmt:message key="casemanagementEntry.activecommunityissue"/>
                                </c:otherwise>
                            </c:choose>
                        </td>
                    </tr>
                </c:if>
            </c:forEach>
        </table>
        <br>
        <br>
        <c:choose>
            <c:when test="${page.showResolved}">
                <input id="hideResolved" type="button" value="Hide Resolved Issues"
                       data-show-resolved="false" data-on-click="casemgmt.entry.showResolved"/>
            </c:when>
            <c:otherwise>
                <input id="showResolved" type="button" value="Show Resolved Issues"
                       data-show-resolved="true" data-on-click="casemgmt.entry.showResolved"/>
            </c:otherwise>
        </c:choose>
        <br>
        <c:if test="${page.canWriteIssues}">
            <input type="submit" value="add new issue" formaction="${pageContext.request.contextPath}/CaseManagementEntryAddNewIssue"/>
        </c:if>

        <p><b><fmt:message key="casemanagementEntry.progressnoteentryview"/> </b></p>
        <c:choose>
            <c:when test="${page.changeFlag}">
                <span id="spanMsg" style="color:red"><fmt:message key="casemanagementEntry.notenotsavedyet"/></span>
            </c:when>
            <c:otherwise>
                <span id="spanMsg" style="color:blue">
                    <c:forEach var="message" items="${page.messages}">
                        <i><carlos:encode value="${message}"/></i>
                    </c:forEach>
                </span>
            </c:otherwise>
        </c:choose>
        <div id="legacyAutosaveStatus" role="status" aria-live="polite" aria-atomic="true"></div>

        <table role="presentation">
            <tr>
                <td class="fieldValue" colspan="1">
                    <%-- wrap="soft": a hard-wrapped textarea submits a CRLF at every visual wrap
                         point, which the server stores as part of the note (#3955). The closing
                         tag follows the value directly: any whitespace between them is textarea
                         content and would be appended to the note on every save. --%>
                    <fmt:message key="encounter.noteBrowser.encounterNote" var="noteAriaLabel"/>
                    <textarea name="caseNote_note" id="caseNote_note" cols="60" rows="20" wrap="soft" aria-label="${carlos:forHtmlAttribute(noteAriaLabel)}"
                              data-on-change="casemgmt.entry.markChanged">${carlos:forHtmlContent(page.noteText)}</textarea>
                </td>
                <td class="fieldTitle"></td>
            </tr>

            <tr>
                <td class="fieldTitle"><fmt:message key="casemanagementEntry.encountertype"/></td>
                <td class="fieldValue"><select name="caseNote.encounter_type" data-on-change="casemgmt.entry.markChanged">
                    <option value="">&nbsp;</option>
                    <option value="face to face encounter with client"><fmt:message key="casemanagementEntry.facetofaceencounterwithclient"/></option>
                    <option value="telephone encounter with client"><fmt:message key="casemanagementEntry.telephoneencounterwithclient"/></option>
                    <option value="encounter without client"><fmt:message key="casemanagementEntry.encounterwithoutclient"/></option>
                </select></td>
            </tr>

            <tr>
                <td class="fieldTitle"><label for="caseNote-sign"><fmt:message key="casemanagementEntry.Sign"/></label></td>
                <td class="fieldValue"><input type="checkbox" id="caseNote-sign" name="sign" data-on-change="casemgmt.entry.markChanged"/></td>
            </tr>

            <tr>
                <td class="fieldTitle"><label for="caseNote-includeIssue"><fmt:message key="casemanagementEntry.includecheckedissuesinnote"/></label></td>
                <td class="fieldValue"><input type="checkbox" id="caseNote-includeIssue" name="includeIssue" data-on-change="casemgmt.entry.markChanged"/></td>
            </tr>

            <c:if test="${page.fromCasemgmt and page.canReadBilling}">
                <tr>
                    <td class="fieldTitle"><fmt:message key="casemanagementEntry.billing"/></td>
                    <td class="fieldValue">
                        <carlos:encode value="${page.billingCode}"/>
                        <input type="button" value="add billing"
                               data-url="${carlos:forHtmlAttribute(page.billingUrl)}"
                               data-on-click="casemgmt.entry.openBilling">
                    </td>
                </tr>
            </c:if>

            <tr>
                <td class="fieldValue" colspan="2">
                    <input type="submit" value="Save" data-on-click="casemgmt.entry.validateSave">
                    <input type="submit" value="Save and Exit"
                           formaction="${pageContext.request.contextPath}/CaseManagementEntrySaveAndExit"
                           data-on-click="casemgmt.entry.validateSave">
                    <input type="submit" value="cancel"
                           formaction="${pageContext.request.contextPath}/CaseManagementEntryDiscardDraft">
                </td>
            </tr>
        </table>
    </form>
</c:when>
<c:otherwise>
    <b><fmt:message key="casemanagementEntry.encounterwithoutclient"/>You do not have permission to edit this note.</b>
</c:otherwise>
</c:choose>
</body>
</html>
