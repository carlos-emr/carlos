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
    Modifications by CARLOS Contributors, 2026.

--%>
<%--
    ticklerEdit.jsp - Edit an existing tickler reminder

    Purpose:
    Renders ${page} (TicklerEditViewModel) prepared by TicklerWindowController and
    TicklerEditViewModelAssembler, delegating all client behaviour to
    js/tickler/ticklerEdit.js and js/tickler/ticklerAttachmentsDialog.js.

    @since CARLOS EMR 2026
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="tickler.ticklerEdit.pasteMessage" var="pasteMessageLabel"/>
<fmt:message key="tickler.ticklerEdit.newMessage" var="newMessageLabel"/>
<fmt:message key="tickler.ticklerEdit.update" var="updateLabel"/>
<fmt:message key="global.btnBack" var="backLabel"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="tickler.ticklerEdit.title"/></title>
    <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
    <carlos:stylesheet href="/css/carlosPage.css"/>
    <carlos:stylesheet href="/css/tickler/ticklerEdit.css"/>
    <carlos:script src="/library/jquery/jquery-ui-1.14.2.min.js" defer="defer"/>
    <carlos:script src="/share/javascript/tickler-validation.js" defer="defer"/>
    <carlos:script src="/share/javascript/tickler-calendar.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/tickler/ticklerEdit.js" defer="defer"/>
</head>
<body>
<div class="container tickler-edit-container" data-start="tickler.edit"
     data-settings="${carlos:forJsonAttribute(page.settings)}">
    <form name="serviceform" action="${pageContext.request.contextPath}/tickler/EditTickler" method="post">
        <input type="hidden" name="ticklerNo" value="${carlos:forHtmlAttribute(page.ticklerNo)}"/>
        <%-- Optimistic-concurrency token checked by TicklerEditService on save. --%>
        <input type="hidden" name="${carlos:forHtmlAttribute(page.versionParamName)}" value="${carlos:forHtmlAttribute(page.ticklerVersion)}"/>
        <input type="hidden" name="parentAjaxId" value="${carlos:forHtmlAttribute(page.parentAjaxId)}"/>
        <div class="page-header-bar">
            <h2 class="page-header-title"><fmt:message key="tickler.ticklerEdit.title"/></h2>
        </div>
        <div id="error" class="alert alert-danger tickler-hidden" role="alert"></div>

        <div class="demo-card">
            <div class="row">
                <div class="col-sm-4">
                    <div class="demo-label"><fmt:message key="tickler.ticklerEdit.demographicName"/></div>
                    <div class="demo-name"><a href="${carlos:forHtmlAttribute(page.demographicEditUrl)}"
                        data-on-click="open-window" data-window="attachment" data-window-size="800x600"><carlos:encode value="${page.demographicLastName}"/>, <carlos:encode value="${page.demographicFirstName}"/></a></div>
                    <div class="demo-value"><carlos:encode value="${page.age}"/> (<carlos:encode value="${page.formattedDob}"/>)</div>
                </div>
                <div class="col-sm-4">
                    <div class="demo-label"><fmt:message key="tickler.ticklerEdit.phoneNumbers"/></div>
                    <div class="demo-value">(H) <carlos:encode value="${page.phone}"/></div>
                    <div class="demo-value">(W) <carlos:encode value="${page.phone2}"/></div>
                    <div class="demo-value">(C) <carlos:encode value="${page.cell}"/></div>
                </div>
                <div class="col-sm-4">
                    <div class="demo-label"><fmt:message key="tickler.ticklerEdit.chartNo"/></div>
                    <div class="demo-value"><carlos:encode value="${page.chartNo}"/></div>
                    <div class="demo-label mt-1"><fmt:message key="tickler.ticklerEdit.email"/></div>
                    <div class="demo-value"><carlos:encode value="${page.email}"/></div>
                </div>
            </div>
        </div>

        <div class="section-header"><fmt:message key="tickler.ticklerEdit.messages"/></div>
        <table class="table table-sm msg-table mb-0 tickler-msg-table-border">
            <thead>
                <tr>
                    <th scope="col" class="tickler-msg-col-wide"><fmt:message key="tickler.ticklerEdit.messages"/></th>
                    <th scope="col"><fmt:message key="tickler.ticklerEdit.addedBy"/></th>
                    <th scope="col"><fmt:message key="tickler.ticklerEdit.dateAdded"/></th>
                </tr>
            </thead>
            <tbody>
                <tr class="msg-original">
                    <td class="tickler-pre-wrap"><carlos:encode value="${page.originalMessage}"/></td>
                    <td><carlos:encode value="${page.creatorName}"/></td>
                    <td><carlos:encode value="${page.createDateText}"/></td>
                </tr>
                <c:forEach items="${page.comments}" var="comment">
                    <tr class="tickler-comment-row">
                        <td class="tickler-pre-wrap"><carlos:encode value="${comment.message}"/></td>
                        <td><carlos:encode value="${comment.authorName}"/></td>
                        <td><carlos:encode value="${comment.updateDate}"/></td>
                    </tr>
                </c:forEach>
            </tbody>
        </table>

        <div class="row mt-3">
            <div class="col-md-7">
                <div class="section-header"><fmt:message key="tickler.ticklerEdit.newMessage"/></div>
                <div class="tickler-section-box">
                    <div class="d-flex align-items-center gap-2 mb-2">
                        <label for="suggestedText" class="mb-0 tickler-suggested-label">
                            <a href="${carlos:forHtmlAttribute(page.suggestedTextUrl)}"
                               data-on-click="open-window" data-window="tickler_suggested_text" data-window-size="680x400"
                               class="tickler-bold-link"><fmt:message key="tickler.ticklerEdit.suggestedText"/></a>:
                        </label>
                        <select class="form-select form-select-sm tickler-suggested-select" name="suggestedText" id="suggestedText">
                            <option value="">---</option>
                            <c:forEach items="${page.suggestedTexts}" var="text">
                                <option><carlos:encode value="${text}"/></option>
                            </c:forEach>
                        </select>
                        <input type="button" class="btn btn-outline-secondary btn-sm" name="pasteMessage"
                               data-on-click="tickler.pasteMessageText"
                               value="${carlos:forHtmlAttribute(pasteMessageLabel)}"/>
                    </div>
                    <textarea class="form-control" rows="10" id="newMessage" name="newMessage" aria-label="${carlos:forHtmlAttribute(newMessageLabel)}"></textarea>
                </div>
            </div>

            <div class="col-md-5 edit-controls">
                <div class="section-header"><fmt:message key="tickler.ticklerEdit.status"/> / <fmt:message key="tickler.ticklerEdit.priority"/></div>
                <div class="tickler-section-box">
                    <label for="status"><fmt:message key="tickler.ticklerEdit.status"/></label>
                    <select class="form-select" name="status" id="status">
                        <option value="A" ${page.statusCode eq 'A' ? 'selected' : ''}><fmt:message key="tickler.ticklerMain.stActive"/></option>
                        <option value="C" ${page.statusCode eq 'C' ? 'selected' : ''}><fmt:message key="tickler.ticklerMain.stComplete"/></option>
                        <option value="D" ${page.statusCode eq 'D' ? 'selected' : ''}><fmt:message key="tickler.ticklerMain.stDeleted"/></option>
                    </select>

                    <label for="priority"><fmt:message key="tickler.ticklerEdit.priority"/></label>
                    <select class="form-select" name="priority" id="priority">
                        <option value="High" ${page.priorityName eq 'High' ? 'selected' : ''}><fmt:message key="tickler.ticklerMain.priority.high"/></option>
                        <option value="Normal" ${page.priorityName eq 'Normal' ? 'selected' : ''}><fmt:message key="tickler.ticklerMain.priority.normal"/></option>
                        <option value="Low" ${page.priorityName eq 'Low' ? 'selected' : ''}><fmt:message key="tickler.ticklerMain.priority.low"/></option>
                    </select>

                    <label for="assignedToProviders"><fmt:message key="tickler.ticklerEdit.assignedTo"/></label>
                    <select class="form-select" name="assignedToProviders" id="assignedToProviders">
                        <c:forEach items="${page.assignees}" var="assignee">
                            <option value="${carlos:forHtmlAttribute(assignee.providerNo)}" ${assignee.selected ? 'selected' : ''}><carlos:encode value="${assignee.label}"/><c:if test="${assignee.inactive}"> (<fmt:message key="admin.provider.formStatusInactive"/>)</c:if></option>
                        </c:forEach>
                    </select>

                    <label for="xml_appointment_date"><fmt:message key="tickler.ticklerEdit.serviceDate"/></label>
                    <input name="xml_appointment_date" class="form-control" id="xml_appointment_date" type="date"
                           maxlength="10" value="${carlos:forHtmlAttribute(page.serviceDateText)}"/>

                    <button type="button" id="todayButton" class="today-button mt-2" data-on-click="tickler.today"><fmt:message key="tickler.ticklerEdit.btnToday"/></button>
                    <div id="quickPickDateOptions" class="grid"></div>
                </div>
            </div>
        </div>

        <div class="section-header mt-3"><fmt:message key="tickler.attachments.label"/></div>
        <div class="tickler-section-box">
            <%@ include file="/WEB-INF/jsp/tickler/ticklerAttachmentsPanel.jspf" %>
        </div>

        <div class="action-bar-bottom">
            <input type="button" class="btn btn-primary" name="updateTickler"
                   value="${carlos:forHtmlAttribute(updateLabel)}" data-on-click="tickler.update"/>
            <input type="button" class="btn btn-secondary" name="cancelChangeTickler"
                   value="${carlos:forHtmlAttribute(backLabel)}" data-on-click="close-window"/>
        </div>
    </form>
    <%@ include file="/WEB-INF/jsp/tickler/ticklerAttachmentsDialog.jspf" %>
</div>
</body>
</html>
