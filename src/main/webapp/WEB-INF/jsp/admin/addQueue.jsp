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
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="admin.addQueue.documentTitle" var="addQueueDocumentTitle"/>
<fmt:message key="admin.addQueue.placeholder" var="queuePlaceholder"/>
<fmt:message key="admin.addQueue.btnAdd" var="addBtnLabel"/>
<fmt:message key="admin.addQueue.msgError" var="msgError"/>
<fmt:message key="admin.addQueue.msgSuccess" var="msgSuccess"/>
<fmt:message key="admin.addQueue.msgDefaultQueueError" var="msgDefaultQueueError"/>
<fmt:message key="admin.addQueue.msgEmptyQueue" var="msgEmptyQueue"/>
<fmt:message key="admin.addQueue.msgQueueAddedPrefix" var="msgQueueAddedPrefix"/>
<fmt:message key="admin.addQueue.msgQueueAddedSuffix" var="msgQueueAddedSuffix"/>
<fmt:message key="admin.addQueue.msgQueueNotAddedPrefix" var="msgQueueNotAddedPrefix"/>
<fmt:message key="admin.addQueue.msgQueueNotAddedSuffix" var="msgQueueNotAddedSuffix"/>
<fmt:message key="admin.addQueue.msgQueueContactPrefix" var="msgQueueContactPrefix"/>
<fmt:message key="admin.addQueue.msgQueueContactSuffix" var="msgQueueContactSuffix"/>
<carlos:scriptPolicy/>
<!DOCTYPE HTML>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="admin.addQueue.title"/></title>
    <carlos:stylesheet href="/css/fontawesome-all.min.css"/>
    <carlos:stylesheet href="/css/admin/addQueue.css"/>
    <carlos:script src="/share/javascript/carlosCsrfForm.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/admin/addQueue.js" defer="defer"/>
</head>

<body>
<div id="addQueuePage"
     data-start="admin.addQueue"
     data-document-title="${carlos:forHtmlAttribute(addQueueDocumentTitle)}"
     data-add-queue-url="${pageContext.request.contextPath}/documentManager/InboxManageAddQueue"
     data-msg-error="${carlos:forHtmlAttribute(msgError)}"
     data-msg-success="${carlos:forHtmlAttribute(msgSuccess)}"
     data-msg-default-queue-error="${carlos:forHtmlAttribute(msgDefaultQueueError)}"
     data-msg-empty-queue="${carlos:forHtmlAttribute(msgEmptyQueue)}"
     data-msg-queue-added-prefix="${carlos:forHtmlAttribute(msgQueueAddedPrefix)}"
     data-msg-queue-added-suffix="${carlos:forHtmlAttribute(msgQueueAddedSuffix)}"
     data-msg-queue-not-added-prefix="${carlos:forHtmlAttribute(msgQueueNotAddedPrefix)}"
     data-msg-queue-not-added-suffix="${carlos:forHtmlAttribute(msgQueueNotAddedSuffix)}"
     data-msg-queue-contact-prefix="${carlos:forHtmlAttribute(msgQueueContactPrefix)}"
     data-msg-queue-contact-suffix="${carlos:forHtmlAttribute(msgQueueContactSuffix)}">

    <h3><fmt:message key="admin.addQueue.heading"/></h3>

    <div class="card card-body bg-body-tertiary">
        <form class="d-flex flex-wrap align-items-center gap-2" id="addQueueForm" data-on-submit="admin.addQueue.submit">
            <input type="text" id="newQueueName" class="form-control input-queue"
                   placeholder="${carlos:forHtmlAttribute(queuePlaceholder)}" value=""/>
            <input type="button" class="btn btn-primary"
                   value="${carlos:forHtmlAttribute(addBtnLabel)}" id="add-btn"
                   data-on-click="admin.addQueue.add"/>
            <i class="fa-solid fa-circle-question add-queue-help-icon"></i>
        </form>
    </div>

    <div id="addQueueAlert" class="alert add-queue-alert">
        <button type="button" class="btn-close" data-bs-dismiss="alert" aria-label="Close"></button>
        <div id="addQueueSuccessMsg">
            <strong><fmt:message key="admin.addQueue.msgWarning"/></strong> <fmt:message key="admin.addQueue.msgWarningBox"/>
        </div>
    </div>

    <h4><fmt:message key="admin.addQueue.existingQueues"/></h4>

    <ol>
        <c:forEach var="name" items="${page.names}">
            <li><carlos:encode value="${name}"/></li>
        </c:forEach>
    </ol>
</div>
</body>
</html>
