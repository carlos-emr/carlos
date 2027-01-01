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
    ================================================================================
    setLabMacroPrefs.jsp
    ================================================================================
    Purpose:
        Provides a user-friendly Bootstrap 5 interface for managing lab macro
        preferences in CARLOS EMR. Lab macros are quick-action templates that
        providers can configure to auto-populate lab result acknowledgments
        with comments and assigned ticklers for follow-up reminders.

    Key Features:
        - Form-based UI for creating, editing, and deleting lab macros
        - JSON storage backend for macro definitions and settings
        - Optional tickler (follow-up reminder) assignment with configurable delay
        - Support for time-based follow-up intervals (days, weeks, months, years)
        - Raw JSON editor toggle for advanced users who need direct data access
        - Full internationalization support (English, Portuguese Brazilian)
        - CSRF protection provided by OWASP CSRFGuard (automatic token injection)
        - OWASP XSS encoding for all user-controlled data
        - Server-side JSON validation to prevent malformed data persistence

    Architecture:
        - Page loads existing macros from UserProperty.LAB_MACRO_JSON via SpringUtils
        - User fills form fields or edits raw JSON directly
        - JavaScript assembleJSON() function builds JSON from form or passes through raw JSON
        - The form is sent to /saveLabMacroPreferences
        - Action validates JSON and persists to UserProperty table
        - JSP displays success or error status on form return

    Security:
        - Requires authenticated provider session (checks session.user)
        - LabPreferencesController asks for the right to lab results (_lab write)
        - All outputs escaped with OWASP Encoder (Encode.forHtmlAttribute, Encode.forHtml)
        - JSON parsing errors logged server-side and displayed to user with corrective instructions
        - Tickler assignments limited to active providers in system

    JSON Schema Example:
        timeUnits values: 1=days, 7=weeks, 30=months, 365=years

        [
            {
                "name": "Abnormal",
                "acknowledge": {
                    "comment": "Reviewed with patient"
                },
                "tickler": {
                    "taskAssignedTo": "P001",
                    "message": "Follow up on abnormal result",
                    "quantity": 7,
                    "timeUnits": 1
                },
                "closeOnSuccess": true
            }
        ]

    Status Handling:
        - "success": Displayed when macros successfully saved
        - "error": Displayed when submitted JSON fails validation; it is offered again in the raw editor
        - "tooLong": Displayed when the submitted macros do not fit the database column; nothing was saved
          and the submitted macros are offered again, in the form or, if they are no list, in the raw editor
        - Parse errors during page load show alert-danger and open the raw JSON editor, because saving the
          form would replace the unreadable text with an empty list

    Issue History:
        - 2019-07-06: Original feature implementation
        - 2026-02-13: Bootstrap 5 UI rewrite with improved UX
        - 2026-02-17: Server-side JSON validation, improved error handling

    @since 2019-07-06 (Bootstrap UI rewrite 2026-02-13)
--%>

<%@page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@taglib uri="jakarta.tags.core" prefix="c" %>
<%@taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="provider.labMacroPrefs.confirmDeleteAll" var="confirmDeleteAllMsg"/>
<fmt:message key="provider.labMacroPrefs.msgLoadError" var="missingJsonFieldMsg"/>
<carlos:scriptPolicy/>
<!DOCTYPE HTML>
<html>
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>

<%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
<title><fmt:message key="provider.labMacroPrefs.msgPrefs"/></title>
<carlos:script src="/js/carlosPage.js" defer="defer"/>
<carlos:script src="/js/provider/setLabMacroPrefs.js" defer="defer"/>
</head>
<body>

<div class="card mb-3">
    <div class="card-header bg-light">
        <div class="row">
            <div class="col-sm-6">
                <h4 class="mb-0"><fmt:message key="provider.labMacroPrefs.msgPrefs" /></h4>
            </div>
            <div class="col-sm-6 text-center">
                <fmt:message key="provider.labMacroPrefs.title" />
            </div>
        </div>
    </div>
</div>

<form name="labMacroPrefsForm" method="post" action="${pageContext.request.contextPath}/saveLabMacroPreferences"
      data-on-submit="provider.assembleLabMacros"
      data-confirm-delete-all="${carlos:forHtmlAttribute(confirmDeleteAllMsg)}"
      data-missing-json-field="${carlos:forHtmlAttribute(missingJsonFieldMsg)}">
<div class="container mt-3">

<c:choose>
    <c:when test="${page.status eq 'success'}">
        <div class="alert alert-success"><fmt:message key="provider.labMacroPrefs.msgSuccess" /></div>
    </c:when>
    <c:when test="${page.status eq 'error'}">
        <div class="alert alert-danger"><fmt:message key="provider.labMacroPrefs.msgSaveError" /></div>
    </c:when>
    <c:when test="${page.status eq 'tooLong'}">
        <fmt:message key="provider.labMacroPrefs.msgTooLong" var="tooLongMsg">
            <fmt:param value="${page.labMacroLength}"/>
            <fmt:param value="${page.labMacroMaxLength}"/>
        </fmt:message>
        <div class="alert alert-danger"><carlos:encode value="${tooLongMsg}"/></div>
    </c:when>
</c:choose>

<c:if test="${page.parseError}">
    <div class="alert alert-danger"><fmt:message key="provider.labMacroPrefs.msgParseError" /></div>
</c:if>

<c:forEach var="macro" items="${page.macros}" varStatus="loop">
 <div class="mb-3 row" id="macro_${loop.index}">
    <div class="col-sm-2">
        <label for="name_${loop.index}"><fmt:message key="global.macro" /></label><br><input type="text" id="name_${loop.index}" class="form-control form-control-sm" placeholder="<fmt:message key="name" />" value="${carlos:forHtmlAttribute(macro.name)}">
    </div>
    <div class="col-sm-3">
        <label for="comment_${loop.index}"><fmt:message key="provider.appointmentprovideradminmonth.btnLab" />&nbsp;<fmt:message key="oscarMDS.segmentDisplay.btnComment" /></label><br><input type="text" id="comment_${loop.index}" class="form-control form-control-sm" value="${carlos:forHtmlAttribute(macro.comment)}" placeholder="<fmt:message key="oscarMDS.segmentDisplay.btnComment" />">
    </div>
    <div class="col-sm-2">
        <label for="message_${loop.index}"><fmt:message key="global.tickler" /></label><br><input type="text" id="message_${loop.index}" class="form-control form-control-sm w-100" placeholder="<fmt:message key="tickler.ticklerMain.msgMessage" />" value="${carlos:forHtmlAttribute(macro.message)}">
    </div>
    <div class="col-sm-2">
        <label for="ticklerTo_${loop.index}"><fmt:message key="tickler.ticklerMain.msgAssignedTo" /></label><br><select id="ticklerTo_${loop.index}" name="ticklerTo_${loop.index}" class="form-select form-select-sm w-100">
            <option value=""<c:if test="${empty macro.ticklerTo}"> selected="selected"</c:if>>-</option>
            <c:forEach var="p" items="${page.providers}">
            <option value="${carlos:forHtmlAttribute(p.providerNo)}"<c:if test="${macro.ticklerTo eq p.providerNo}"> selected="selected"</c:if>><carlos:encode value="${p.fullName}" context="html"/></option>
            </c:forEach>
        </select>
    </div>
    <div class="col-sm-3">
        <label for="quantity_${loop.index}"><fmt:message key="tickler.ticklerMain.msgDate" /></label><div style="display: flex;"><input type="number" id="quantity_${loop.index}" class="form-control form-control-sm" style="width:50px;" value="${carlos:forHtmlAttribute(macro.quantity)}"><select id="timeUnits_${loop.index}" class="form-select form-select-sm" style="width:80px;">
            <option value="1"<c:if test="${macro.timeUnits eq '1'}"> selected="selected"</c:if>><fmt:message key="global.days" /></option>
            <option value="7"<c:if test="${macro.timeUnits eq '7'}"> selected="selected"</c:if>><fmt:message key="global.weeks" /></option>
            <option value="30"<c:if test="${macro.timeUnits eq '30'}"> selected="selected"</c:if>><fmt:message key="global.months" /></option>
            <option value="365"<c:if test="${macro.timeUnits eq '365'}"> selected="selected"</c:if>><fmt:message key="global.years" /></option>
        </select>
<input type="button" id="delete_${loop.index}" class="btn btn-link btn-sm" value="<fmt:message key="global.btnDelete" />" data-on-click="provider.deleteLabMacro" data-row-id="macro_${loop.index}"></div>
    </div>

 </div>
</c:forEach>

 <div class="mb-3 row" id="macro_new">
    <div class="col-sm-2">
        <label for="name_new"><fmt:message key="global.macro" /></label><br><input type="text" id="name_new" class="form-control form-control-sm" placeholder="<fmt:message key="name" />" value="">
    </div>
    <div class="col-sm-3">
        <label for="comment_new"><fmt:message key="provider.appointmentprovideradminmonth.btnLab" />&nbsp;<fmt:message key="oscarMDS.segmentDisplay.btnComment" /></label><br><input type="text" id="comment_new" class="form-control form-control-sm" value="" placeholder="<fmt:message key="oscarMDS.segmentDisplay.btnComment" />">
    </div>
    <div class="col-sm-2">
        <label for="message_new"><fmt:message key="global.tickler" /></label><br><input type="text" id="message_new" class="form-control form-control-sm w-100" placeholder="<fmt:message key="tickler.ticklerMain.msgMessage" />" value="">
    </div>
    <div class="col-sm-2">
        <label for="ticklerTo_new"><fmt:message key="tickler.ticklerMain.msgAssignedTo" /></label><br><select id="ticklerTo_new" name="ticklerTo_new" class="form-select form-select-sm w-100">
            <option value="" selected="selected">-</option>
            <c:forEach var="p" items="${page.providers}">
            <option value="${carlos:forHtmlAttribute(p.providerNo)}"><carlos:encode value="${p.fullName}" context="html"/></option>
            </c:forEach>
        </select>
    </div>
    <div class="col-sm-3">
        <label for="quantity_new"><fmt:message key="tickler.ticklerMain.msgDate" /></label><div style="display: flex;"><input type="number" id="quantity_new" class="form-control form-control-sm" style="width:50px;" value="0"><select id="timeUnits_new" class="form-select form-select-sm" style="width:80px;">
            <option value="1"><fmt:message key="global.days" /></option>
            <option value="7"><fmt:message key="global.weeks" /></option>
            <option value="30"><fmt:message key="global.months" /></option>
            <option value="365"><fmt:message key="global.years" /></option>
        </select></div>
    </div>
</div>

<div class="mb-3 row mt-3">
    <div class="col-sm-5 offset-sm-1">
        <input type="submit" class="btn btn-primary" value="<fmt:message key="global.btnSave" />"/>
        <input type="button" class="btn btn-secondary" value="<fmt:message key="global.btnClose" />" data-on-click="close-window"/>
        <button type="button" class="btn btn-link btn-sm" data-on-click="provider.toggleLabMacroRaw"><fmt:message key="provider.labMacroPrefs.showJSON" /></button>
    </div>
</div>

<div class="mb-3 row" style="${page.rawEditorOpen ? 'display:block;' : 'display:none;'}" id="raw">
    <textarea name="labMacroJSON.value" id="macroJSON" style="width:80%;height:80%" rows="25"><carlos:encode value="${page.rawJsonValue}" context="html"/></textarea>
    <input type="submit" class="btn btn-secondary" value="<fmt:message key="global.btnSave" />" />
</div>
</div>
</form>
</body>
</html>
