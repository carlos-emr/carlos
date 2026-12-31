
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

<%@ page import="io.github.carlos_emr.carlos.casemgmt.web.GroupNoteCopies"%>
<%@ page import="io.github.carlos_emr.carlos.casemgmt.web.formbeans.CaseManagementEntryFormBean"%>

<%@ page import="io.github.carlos_emr.carlos.util.StringUtils" %>
<%@ page import="io.github.carlos_emr.carlos.utility.FormSubmissionGuard" %>
<%@ page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>
<%@ include file="/WEB-INF/jsp/casemgmt/taglibs.jsp" %>
<fmt:setBundle basename="oscarResources"/>


<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:message var="draftSavingLabel" key="encounter.draftSaving.msg"/>
<fmt:message var="draftSaveFailedLabel" key="encounter.draftSaveFailed.msg"/>
<fmt:message var="draftSaveConflictLabel" key="encounter.draftSaveConflict.msg"/>
<fmt:message var="draftSavedLabel" key="encounter.draftSaved.msg"/>
<fmt:message var="groupNoteReplaceText" key="encounter.groupNote.replaceCopies.msg"/>
<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");

    boolean showResolved = false;
    try {
        showResolved = Boolean.parseBoolean(request.getParameter("showResolved"));
    } catch (NullPointerException e) {
        // do nothing it's okay to not have this parameter
    }
%>
<html>
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
    <script type="text/javascript" src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/share/javascript/carlosCsrfForm.js" integrity="sha384-vN9dM5J4ospaq8CZuqeh1D+AeQ02LkUodsWOLny6SYTZ6YRNIPkxArDWRU+T/d6B"></script>
    <title>Case Management</title>
    <c:set var="ctx" value="${pageContext.request.contextPath}" scope="request"/>
    <link rel="stylesheet" href="${carlos:forHtmlAttribute(ctx)}/css/casemgmt.css" type="text/css">
    <script type="text/javascript">
        var flag =<%= request.getAttribute("change_flag") == null ? "null" : SafeEncode.forJavaScript((String)request.getAttribute("change_flag")) %>;

        <%

            String demographicNo = request.getParameter("demographicNo");
            String sessionFrmName = io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext.formKey(request, demographicNo);
            CaseManagementEntryFormBean form=(CaseManagementEntryFormBean) session.getAttribute(sessionFrmName);
            request.setAttribute("caseManagementEntryForm", form);

        int size = (form.getIssueCheckList() != null) ? form.getIssueCheckList().size() : 0;

        if (request.getAttribute("newNote")!=null && "true".equalsIgnoreCase((String)request.getAttribute("newNote")))
        {%>
        var newNote = true;
        <%}else{%>
        var newNote = false;
        <%}

        if (request.getAttribute("issueStatusChanged")!=null && "true".equalsIgnoreCase((String)request.getAttribute("issueStatusChanged")))
        {%>
        var issueChanged = true;
        <%}else{%>
        var issueChanged = false;
        <%}%>

        var issueSize =<%=size%>;

        function setChangeFlag(change) {
            flag = change;
            document.getElementById("spanMsg").innerHTML = "This note has not been saved yet!";
            document.getElementById("spanMsg").style.color = "red";
        }

        function validateChange() {
            var str = "You haven't saved the change yet. Please save first.";
            if (flag == true) {
                alert(str);
                return false;
            }
            return true;
        }

        function validateBack() {
            var str = "You haven't saved the change yet. Please save first.";
            if (flag == true) {
                alert(str);
                return false;
            } else {
                return true;
            }
        }

        function validateIssuecheck() {
            // Resolved issues can leave gaps in rendered indexes. Inspect the actual
            // controls rather than a separate server-side display counter.
            return Array.prototype.some.call(document.caseManagementEntryForm.elements, function (field) {
                return field.type === 'checkbox' && /^issueCheckList\[\d+\]\.checked$/.test(field.name)
                    && field.checked;
            });
        }

        function validateEnounter() {
            if (document.caseManagementEntryForm.elements["caseNote.encounter_type"].value == "" || document.caseManagementEntryForm.elements["caseNote.encounter_type"].value == " ") {
                return false;
            } else {
                return true;
            }
        }

        function validateIssueStatus() {
            var signed = false;

            if (document.caseManagementEntryForm.sign.checked) signed = true;

            if (newNote == true && signed == true) {

                if (issueChanged == true) return true;
                else return false;
            }
            return true;
        }

        function validateSignStatus() {
            if (document.caseManagementEntryForm.sign.checked)
                return true;
            else
                return false;
        }

        function validateSave() {

            var str1 = "You cannot save a note when there is no issue checked, please add an issue or check a currently available issue before save.";
            var str2 = "Are you sure that you want to sign and save without changing the status of any of the issues?";
            var str3 = "Please choose encounter type before saving the note."
            var str4 = "Are you sure that you want to save without signing?";
            if (!validateEnounter()) {
                alert(str3);
                return false;
            }
            if (!validateIssuecheck()) {
                alert(str1);
                return false;
            }
            if (!validateSignStatus()) {
                if (!confirm(str4)) return false;
            }
            askToReplaceGroupNoteCopies(document.caseManagementEntryForm.replaceGroupNote);

            return true;
        }

        // The other charts a group note was entered in keep their version unless the user chooses otherwise at this save.
        function askToReplaceGroupNoteCopies(answer) {
            if (!answer) return;
            var charts = Number(answer.dataset.groupNoteCharts);
            answer.value = String(charts > 0 && confirm(answer.dataset.question.replace('{0}', charts)));
        }

        function toggleGroupNote(el) {
            var checked = el.checked;
            if (checked == true) {
                alert('show group dialog');
            }
        }

        var XMLHttpRequestObject = false;
        var legacyAutosaveTimer = null;
        var legacyAutosavePending = false;
        var legacyAutosaveStopped = false;
        var legacyAutosaveSuspended = false;
        // Opened by a plain link, the note is not locked yet and no draft of it is kept. The first
        // change sends a draft at once, which takes the lock.
        var legacyEditing = true;

        function startLegacyEditing() {
            if (legacyEditing) return;
            legacyEditing = true;
            autoSave();
        }

        function showLegacyAutosaveStatus(state, text) {
            var status = document.getElementById('legacyAutosaveStatus');
            if (!status) return;
            status.setAttribute('data-autosave-state', state);
            status.textContent = text;
        }

        function legacyAutosaveAcknowledged(response, requestUrl) {
            if (!(response.status >= 200 && response.status < 300)
                    || typeof response.responseText !== 'string' || response.responseText.trim() !== '') return false;
            if (!response.responseURL) return true;
            try {
                var expected = new URL(requestUrl, window.location.href);
                var actual = new URL(response.responseURL, window.location.href);
                return actual.origin === expected.origin && actual.pathname === expected.pathname && actual.search === expected.search;
            } catch (invalidUrl) {
                return false;
            }
        }

        function autoSave() {
            clearTimeout(legacyAutosaveTimer);
            if (!legacyEditing || legacyAutosavePending || legacyAutosaveStopped) return;
            XMLHttpRequestObject = window.XMLHttpRequest ? new XMLHttpRequest()
                : window.ActiveXObject ? new ActiveXObject("Microsoft.XMLHTTP") : false;
            if (XMLHttpRequestObject) {
                var obj = document.getElementById('caseNote_note');
                var xhr = XMLHttpRequestObject;
                var autosaveUrl = '<%=request.getContextPath() %>/CaseManagementEntrySaveDraft';
                var sentText = obj.value;
                var completed = false;
                legacyAutosavePending = true;
                showLegacyAutosaveStatus('pending', '${carlos:forJavaScriptBlock(draftSavingLabel)}');
                function finish() {
                    if (completed) return;
                    completed = true;
                    legacyAutosavePending = false;
                    if (legacyAutosaveStopped) return;
                    if (legacyAutosaveAcknowledged(xhr, autosaveUrl)) {
                        legacyKeptText = sentText;
                        var draftId = xhr.getResponseHeader('X-Carlos-Encounter-Draft-Id');
                        if (/^[1-9]\d*$/.test(draftId || '')) {
                            document.forms.caseManagementEntryForm.elements.encounterDraftId.value = draftId;
                        }
                        showLegacyAutosaveStatus('saved', '${carlos:forJavaScriptBlock(draftSavedLabel)}');
                    } else if (xhr.status === 409 && xhr.getResponseHeader('X-Carlos-Note-Lock-Lost') === 'true') {
                        // Only a confirmed loss stops autosave. An unmarked 409 (a session handoff
                        // still pending, a lock read that failed) leaves the lock with this editor,
                        // and these autosaves are the only thing that renews its lease: stopping
                        // them would let the note go idle and be handed to someone else.
                        legacyAutosaveStopped = true;
                        showLegacyAutosaveStatus('conflict', '${carlos:forJavaScriptBlock(draftSaveConflictLabel)}');
                    } else {
                        showLegacyAutosaveStatus('failed', '${carlos:forJavaScriptBlock(draftSaveFailedLabel)}');
                    }
                    setTimer();
                    // A draft that was not kept leaves the note open; the line above says so.
                    var next = legacyShowAgain;
                    legacyShowAgain = null;
                    if (next && legacyKeptText === sentText) showNoteAgain(next.resolvedIssues);
                }
                xhr.onreadystatechange = function () { if (xhr.readyState === 4) finish(); };
                xhr.onerror = finish;
                xhr.ontimeout = finish;
                xhr.onabort = finish;
                XMLHttpRequestObject.open("POST", autosaveUrl, true);
                XMLHttpRequestObject.timeout = 45000;
                XMLHttpRequestObject.setRequestHeader('Content-Type', 'application/x-www-form-urlencoded');

                var demographicNo = '${carlos:forJavaScript(param.demographicNo)}';
                var noteId = '<carlos:encode value='<%= String.valueOf(form.getCaseNote().getId() == null || form.getCaseNote().getId() <= 0 ? 0 : form.getCaseNote().getId()) %>' context="javaScriptBlock"/>';<%-- nosemgrep: java.jsp.jsp-scriptlet-xss.jsp-scriptlet-xss --%>
                var programId = '<%= SafeEncode.forJavaScript(io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext.resolve(request)) %>';
                var chartContext = '<%= SafeEncode.forJavaScript(io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext.token(request)) %>';
                XMLHttpRequestObject.send((chartContext ? "chartContext=" + encodeURIComponent(chartContext) + "&" : "") + "demographicNo=" + demographicNo + "&programId=" + programId + "&note_id=" + noteId + "&note=" + encodeURIComponent(sentText)
                        + "&encounterDraftId=" + encodeURIComponent(document.forms.caseManagementEntryForm.elements.encounterDraftId.value)
                        + "&encounterDraftEditor=" + encodeURIComponent(document.forms.caseManagementEntryForm.elements.encounterDraftEditor.value));
            } else {
                showLegacyAutosaveStatus('failed', '${carlos:forJavaScriptBlock(draftSaveFailedLabel)}');
                setTimer();
            }
        }

        // The text that is stored: as the note, or as its draft. null when the page opened on text that is neither.
        var legacyKeptText = null;
        var legacyShowAgain = null;

        /**
         * Shows the open note again, with or without the resolved issues of the patient. Text that is only on
         * this page is kept as a draft first, because the note is read from the server.
         */
        function showNoteAgain(resolvedIssues) {
            if (document.getElementById('caseNote_note').value !== legacyKeptText) {
                legacyShowAgain = {resolvedIssues: resolvedIssues};
                legacyEditing = true;
                autoSave();
                return;
            }
            var elements = document.forms.caseManagementEntryForm.elements;
            var fields = {
                from: 'casemgmt',
                demographicNo: elements.demographicNo.value,
                providerNo: elements.providerNo.value
            };
            if (elements.chartContext) fields.chartContext = elements.chartContext.value;
            if (resolvedIssues) fields.showResolved = 'true';
            var address = '<%=request.getContextPath() %>/CaseManagementEntry';
            legacyEditing = false;
            if (elements.noteId.value === '0') {
                // A new note is opened by POST only; it opens on its draft.
                fields.note_edit = 'new';
                fields.resumeDraft = 'true';
                carlosPostForm(address, fields);
            } else {
                fields.noteId = elements.noteId.value;
                window.location.href = address + '?' + new URLSearchParams(fields);
            }
        }

        function setTimer() {
            clearTimeout(legacyAutosaveTimer);
            if (!legacyAutosaveStopped) legacyAutosaveTimer = setTimeout(autoSave, 60000);
        }

        window.addEventListener('pagehide', function () {
            if (!legacyAutosaveStopped) legacyAutosaveSuspended = true;
            legacyAutosaveStopped = true;
            clearTimeout(legacyAutosaveTimer);
            if (legacyAutosavePending && XMLHttpRequestObject) XMLHttpRequestObject.abort();
        });
        window.addEventListener('pageshow', function (event) {
            if (!event.persisted || !legacyAutosaveSuspended) return;
            legacyAutosaveSuspended = false;
            legacyAutosaveStopped = false;
            setTimer();
        });

        function init() {
            var form = document.caseManagementEntryForm;
            legacyEditing = form.dataset.lockPending !== 'true';
            var text = document.getElementById('caseNote_note').value;
            // A new note can open on text of its own, the reason of the appointment for example.
            var stored = form.dataset.textStored === 'true'
                && (form.elements.noteId.value !== '0' || form.elements.encounterDraftId.value !== '' || text.trim() === '');
            legacyKeptText = stored ? text : null;
            form.addEventListener('input', startLegacyEditing);
            form.addEventListener('change', startLegacyEditing);
            setTimer();
            window.opener.location.reload(true);
        }

    </script>

</head>
<body onload="init()">
<security:oscarSec roleName="<%=roleName$%>" objectName="_casemgmt.notes" rights="u">
    <%
        //get programId
        String pId = io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext.resolve(request);
        if (pId == null) pId = "";
        pageContext.setAttribute("groupNoteCharts", GroupNoteCopies.chartsToAskAbout(
                LoggedInInfo.getLoggedInInfoFromSession(request), form.getCaseNote(), pId));
    %>
    <%@ include file="/WEB-INF/jsp/casemgmt/outdatedDraft.jspf" %>
    <form name="caseManagementEntryForm" id="caseManagementEntryForm" data-lock-pending="${carlos:forHtmlAttribute(caseManagementEntryForm.lockPending)}" data-text-stored="${change_flag == 'false'}" action="<%=request.getContextPath() %>/CaseManagementEntrySave" method="post">
        <% if (io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext.token(request) != null) { %>
        <input type="hidden" name="chartContext" value="<%= io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlAttribute(io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext.token(request)) %>"/>
        <% } %>
        <input type="hidden" name="chain" id="chain"/>
        <input type="hidden" name="demographicNo" id="demographicNo" value="${carlos:forHtmlAttribute(param.demographicNo)}"/>
        <c:if test="${param.providerNo==null}">
            <input type="hidden" name="providerNo" value="<carlos:encode value='<%= StringUtils.noNull((String)session.getAttribute("user")) %>' context="htmlAttribute"/>">
        </c:if>
        <c:if test="${param.providerNo!=null}">
            <input type="hidden" name="providerNo" id="providerNo" value="${carlos:forHtmlAttribute(param.providerNo)}"/>
        </c:if>
        <input type="hidden" name="caseNote.program_no" value="<carlos:encode value='<%= pId %>' context="htmlAttribute"/>"/>
        <input type="hidden" name="replaceGroupNote" value="false" data-group-note-charts="${groupNoteCharts}"
               data-question="${carlos:forHtmlAttribute(groupNoteReplaceText)}"/>
        <input type="hidden" name="noteId" value="<carlos:encode value='<%= String.valueOf(form.getCaseNote().getId() == null || form.getCaseNote().getId() <= 0 ? 0 : form.getCaseNote().getId()) %>' context="htmlAttribute"/>"/>
        <input type="hidden" name="encounterDraftId" value="${carlos:forHtmlAttribute(encounterDraftId)}">
    <input type="hidden" name="encounterDraftEditor"
           value="<carlos:encode value='<%= java.util.UUID.randomUUID().toString() %>' context="htmlAttribute"/>">
        <%-- A second click on Save and Exit is answered like the first one, which has stored the note. --%>
        <input type="hidden" name="carlosFormSubmission"
               value="<carlos:encode value='<%= FormSubmissionGuard.issue(session, FormSubmissionGuard.Scope.CHART_NOTE_EXIT, request.getParameter("demographicNo")) %>' context="htmlAttribute"/>">
        <c:if test="${param.from=='casemgmt'||requestScope.from=='casemgmt'}">
            <input type="hidden" name="from" value="casemgmt"/>
        </c:if>
        <input type="hidden" name="addIssue" value="null"/>
        <input type="hidden" name="deleteId" value="0"/>
        <input type="hidden" name="renderedIssueIdentity" value=""/>
        <c:forEach var="renderedIssue" items="${caseManagementEntryForm.issueCheckList}">
            <input type="hidden" name="renderedIssueIdentity"
                   value="${carlos:forHtmlAttribute(renderedIssue.issue.id)}:${carlos:forHtmlAttribute(renderedIssue.issue.issue_id)}"/>
        </c:forEach>

        <b><fmt:message key="casemanagementEntry.clientname"/>
            <I>
                <c:if test="${not empty requestScope.demoName}">
                    ${carlos:forHtml(requestScope.demoName)}
                </c:if>
                <c:if test="${empty requestScope.demoName}">
                    ${carlos:forHtml(param.demoName)}
                </c:if>
            </I>
            <br>
            &nbsp; &nbsp; &nbsp; &nbsp; &nbsp; &nbsp; Age:
            <I>
                <c:if test="${not empty requestScope.demoName}">
                    ${carlos:forHtml(requestScope.demoAge)}
                </c:if>
                <c:if test="${empty requestScope.demoName}">
                    ${carlos:forHtml(param.demoAge)}
                </c:if>
            </I>
            <br>
            &nbsp; &nbsp; &nbsp; &nbsp; &nbsp; &nbsp; DOB:
            <I>
                <c:if test="${not empty requestScope.demoName}">
                    ${carlos:forHtml(requestScope.demoDOB)}
                </c:if>
                <c:if test="${empty requestScope.demoName}">
                    ${carlos:forHtml(param.demoDOB)}
                </c:if>
            </I></b>
        <br><br>

        <b><fmt:message key="casemanagementEntry.issueassociationview"/></b>

        <table width="90%" border="0" cellpadding="0" cellspacing="1"
               bgcolor="#C0C0C0">
            <tr class="title">
                <td></td>
                <td><fmt:message key="casemanagementEntry.Issue"/></td>
                <td><fmt:message key="casemanagementEntry.Acute"/></td>
                <td><fmt:message key="casemanagementEntry.Certain"/></td>
                <td><fmt:message key="casemanagementEntry.Major"/></td>
                <td><fmt:message key="casemanagementEntry.Resolved"/></td>
                <td><fmt:message key="casemanagementEntry.Type"/></td>
                <td></td>
            </tr>

            <c:forEach var="issueCheckList" items="${caseManagementEntryForm.issueCheckList}" varStatus="status">
    <c:set var="cbb" value="${issueCheckList}" />
    <c:set var="writeAccess" value="${cbb.issueDisplay.writeAccess}" />
    <c:set var="disabled" value="${cbb.issueDisplay.location ne 'local' ? true : !writeAccess}" />
    <c:set var="checkBoxDisabled" value="${cbb.issueDisplay.location ne 'local' ? false : disabled}" />
    <c:set var="resolved" value="${cbb.issueDisplay.resolved eq 'resolved'}" />

    <c:if test="${!resolved or showResolved}">
        <c:set var="counter" value="${status.count}" />

        <tr style="background-color: ${counter % 2 == 0 ? '#EEEEFF' : 'white'}; text-align: center;">
            <td>
                <input type="checkbox" id="issue-check-${status.index}" name="issueCheckList[${status.index}].checked"
                       onchange="setChangeFlag(true);"
                       ${checkBoxDisabled ? 'disabled' : ''} />
            </td>
            <td style="${cbb.issueDisplay.priority eq 'allergy' ? 'background-color: yellow;' : ''}">
                <label for="issue-check-${status.index}"><c:out value="${cbb.issueDisplay.description}"/></label>
            </td>
            <td>
                <label for="issue-acute-${status.index}" class="carlos-visually-hidden"><fmt:message key="casemanagementEntry.Acute"/></label>
                <select id="issue-acute-${status.index}" name="issueCheckList[${status.index}].issueDisplay.acute" ${disabled ? 'disabled' : ''}>
                    <option value="acute" ${cbb.issueDisplay.acute eq 'acute' ? 'selected' : ''}>acute</option>
                    <option value="chronic" ${cbb.issueDisplay.acute eq 'chronic' ? 'selected' : ''}>chronic</option>
                </select>
            </td>
            <td>
                <label for="issue-certain-${status.index}" class="carlos-visually-hidden"><fmt:message key="casemanagementEntry.Certain"/></label>
                <select id="issue-certain-${status.index}" name="issueCheckList[${status.index}].issueDisplay.certain" ${disabled ? 'disabled' : ''}>
                    <option value="certain" ${cbb.issueDisplay.certain eq 'certain' ? 'selected' : ''}>certain</option>
                    <option value="uncertain" ${cbb.issueDisplay.certain eq 'uncertain' ? 'selected' : ''}>uncertain</option>
                </select>
            </td>
            <td>
                <label for="issue-major-${status.index}" class="carlos-visually-hidden"><fmt:message key="casemanagementEntry.Major"/></label>
                <select id="issue-major-${status.index}" name="issueCheckList[${status.index}].issueDisplay.major" ${disabled ? 'disabled' : ''}>
                    <option value="major" ${cbb.issueDisplay.major eq 'major' ? 'selected' : ''}>major</option>
                    <option value="not major" ${cbb.issueDisplay.major eq 'not major' ? 'selected' : ''}>not major</option>
                </select>
            </td>
            <td>
                <label for="issue-resolved-${status.index}" class="carlos-visually-hidden"><fmt:message key="casemanagementEntry.Resolved"/></label>
                <select id="issue-resolved-${status.index}" name="issueCheckList[${status.index}].issueDisplay.resolved" ${disabled ? 'disabled' : ''}>
                    <option value="resolved" ${cbb.issueDisplay.resolved eq 'resolved' ? 'selected' : ''}>resolved</option>
                    <option value="unresolved" ${cbb.issueDisplay.resolved eq 'unresolved' ? 'selected' : ''}>unresolved</option>
                </select>
            </td>
            <td>${carlos:forHtml(cbb.issueDisplay.role)}</td>
            <td>
                <c:if test="${cbb.issueDisplay.location eq 'local'}">
                    <c:if test="${!cbb.used}">
                        <button type="submit" name="caseIssueId" value="${carlos:forHtmlAttribute(cbb.issue.id)}:${carlos:forHtmlAttribute(cbb.issue.issue_id)}"
                                formaction="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/CaseManagementEntryIssueDelete">
                            Delete
                        </button>
                    </c:if>
                    <button type="submit" name="changeDiagnosisIssueId" value="${carlos:forHtmlAttribute(cbb.issue.id)}:${carlos:forHtmlAttribute(cbb.issue.issue_id)}"
                            formaction="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/CaseManagementEntryChangeDiagnosis">
                        Change Issue
                    </button>
                </c:if>
                <c:if test="${cbb.issueDisplay.location ne 'local'}">
                    <fmt:message key="casemanagementEntry.activecommunityissue" />
                </c:if>
            </td>
        </tr>
    </c:if>
</c:forEach>


        </table>
        <br>
        <br>
        <%
            if (showResolved) {
        %>
        <input id="hideResolved" type="button" value="Hide Resolved Issues"
               onclick="showNoteAgain(false)"/>
        <%
        } else {
        %>
        <input id="showResolved" type="button" value="Show Resolved Issues"
               onclick="showNoteAgain(true)"/>
        <%
            }
        %>
        <br>
        <security:oscarSec roleName="<%=roleName$%>" objectName="_casemgmt.issues" rights="w">
            <input type="submit" value="add new issue" formaction="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/CaseManagementEntryAddNewIssue" />
        </security:oscarSec>

        <p><b><fmt:message key="casemanagementEntry.progressnoteentryview"/> </b></p>
        <%if ("true".equalsIgnoreCase((String) request.getAttribute("change_flag"))) {%>
        <span id="spanMsg" style="color:red"><fmt:message key="casemanagementEntry.notenotsavedyet"/></span>
        <%} else {%>
        <span id="spanMsg" style="color:blue">
            <c:if test="${not empty casemgmt}">
                <c:forEach var="message" items="${casemgmt}">
                    <i>${carlos:forHtml(message)}</i>
                </c:forEach>
            </c:if>
	    </span>
        <%} %>
        <div id="legacyAutosaveStatus" role="status" aria-live="polite" aria-atomic="true"></div>

        <p>
        <table>
            <tr>
                <td class="fieldValue" colspan="1">
                    <%-- wrap="soft": a hard-wrapped textarea submits a CRLF at every visual wrap
                         point, which the server stores as part of the note (#3955). The closing
                         tag follows the value directly: any whitespace between them is textarea
                         content and would be appended to the note on every save. --%>
                    <textarea name="caseNote_note" id="caseNote_note" cols="60" rows="20" wrap="soft" aria-label="<fmt:message key='encounter.noteBrowser.encounterNote'/>"
                              onchange="setChangeFlag(true);">${carlos:forHtmlContent(caseManagementEntryForm.caseNote.note)}</textarea>
                </td>
                <td class="fieldTitle"></td>

            </tr>

            <tr>
                <td class="fieldTitle"><fmt:message key="casemanagementEntry.encountertype"/></td>
                <td class="fieldValue"><select
                        name="caseNote.encounter_type" onchange="setChangeFlag(true);">
                    <option value="">&nbsp;</option>
                    <option value="face to face encounter with client"><fmt:message key="casemanagementEntry.facetofaceencounterwithclient"/></option>
                    <option value="telephone encounter with client"><fmt:message key="casemanagementEntry.telephoneencounterwithclient"/></option>
                    <option value="encounter without client"><fmt:message key="casemanagementEntry.encounterwithoutclient"/></option>
                </select></td>
            </tr>

            <tr>
                <td class="fieldTitle"><label for="caseNote-sign"><fmt:message key="casemanagementEntry.Sign"/></label></td>
                <td class="fieldValue"><input type="checkbox" id="caseNote-sign" name="sign" onchange="setChangeFlag(true);"/></td>
            </tr>

            <tr>
                <td class="fieldTitle"><label for="caseNote-includeIssue"><fmt:message key="casemanagementEntry.includecheckedissuesinnote"/></label></td>
                <td class="fieldValue"><input type="checkbox" id="caseNote-includeIssue" name="includeIssue" onchange="setChangeFlag(true);"/></td>
            </tr>


                <c:if test="${param.from=='casemgmt' || requestScope.from=='casemgmt'}">
                    <c:url value="${requestScope.billing_url}" var="url"/>
                    <%-- Gated on _billing read, what the billing route itself requires. The CAISI
                         caisirole:SecurityAccess check used here before has rendered nothing since #7199. --%>
                    <security:oscarSec roleName="<%=roleName$%>" objectName="_billing" rights="r">
                        <tr>
                            <td class="fieldTitle"><fmt:message key="casemanagementEntry.billing"/></td>

                            <td class="fieldValue">
                                ${carlos:forHtml(caseManagementEntryForm.caseNote.billing_code)}
                                <input type="button" value="add billing"
                                       onclick="self.open('<carlos:encode value='<%= StringUtils.noNull((String)request.getAttribute("billing_url")) %>' context="javaScriptAttribute"/>','','scrollbars=yes,menubars=no,toolbars=no,resizable=yes');return false;">
                            </td>
                        </tr>
                    </security:oscarSec>
                </c:if>


            <tr>
                <td class="fieldValue" colspan="2">
                    <input type="submit" value="Save"
                           onclick="return validateSave();">
                    <input type="submit"
                           value="Save and Exit"
                           formaction="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/CaseManagementEntrySaveAndExit"
                           onclick="return validateSave();">
                    <input type="submit"
                           value="cancel" formaction="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/CaseManagementEntryDiscardDraft">
                </td>

            </tr>

        </table>
    </form>

</security:oscarSec>
<security:oscarSec roleName="<%=roleName$%>" objectName="_casemgmt.notes" rights="u" reverse="true">
    <b><fmt:message key="casemanagementEntry.encounterwithoutclient"/>You do not have permission to edit this note.</b>
</security:oscarSec>
</body>
</html>
