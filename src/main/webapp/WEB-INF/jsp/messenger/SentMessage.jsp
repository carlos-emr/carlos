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
  SentMessage.jsp - Message sent confirmation page.

  View model: SentMessageViewModel (request attribute "page") prepared by
  MessageComposeController#send.

  @since 2002-11-08
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="messenger.SentMessage.title"/></title>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:stylesheet href="/share/css/global.css"/>
    <carlos:stylesheet href="/css/fontawesome-all.min.css"/>
    <carlos:stylesheet href="/css/messenger/messengerCommon.css"/>
    <c:if test="${page.scheduleNav.showScheduleNav}">
        <carlos:stylesheet href="/css/topnav.css"/>
    </c:if>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/messenger/messengerCommon.js" defer="defer"/>
</head>
<body class="BodyStyle">
<%@ include file="messengerScheduleNav.jspf" %>
<table class="MainTable msg-full-table" id="scrollNumber1" role="presentation">
    <tr class="MainTableTopRow">
        <td class="MainTableTopRowLeftColumn">
            <h4>&nbsp;<i class="fa-solid fa-envelope" title="<fmt:message key="messenger.DisplayMessages.msgMessenger"/>"></i>&nbsp;<fmt:message key="messenger.SentMessage.msgMessenger"/>: <fmt:message key="messenger.SentMessage.msgMessageSent"/></h4>
        </td>
        <td class="MainTableTopRowRightColumn">
            <table class="TopStatusBar" role="presentation">
                <tr>
                    <td class="align-right">
                        <i class="fa-solid fa-circle-info msg-icon-gap"></i>
                        <a href="${pageContext.request.contextPath}/encounter/ViewAbout"
                           data-on-click="open-window"
                           data-window="About CARLOS"
                           data-window-size="800x600"><fmt:message key="global.about"/></a>
                    </td>
                </tr>
            </table>
        </td>
    </tr>
</table>
<div class="alert alert-success msg-sent-alert" role="alert">
    <fmt:message key="messenger.SentMessage.msgMessageSentTo"/> <carlos:encode value="${page.sentTo}" context="html"/>
</div>
<%-- A ticked recipient who is no longer an active provider was left out (#6934); the line above names who received it. --%>
<c:if test="${page.recipientsNotReached}">
    <div class="alert alert-warning msg-sent-warning" role="alert" data-carlos-recipients-not-reached="true">
        <fmt:message key="messenger.SentMessage.recipientsNotReached"/>
    </div>
</c:if>
<c:if test="${page.patientLinkAfterSendFailed}">
    <div class="alert alert-warning msg-sent-warning" role="alert" data-carlos-patient-link-after-send-failed="true">
        <fmt:message key="messenger.SentMessage.patientLinkFailed"/>
    </div>
</c:if>
<c:if test="${page.attachmentsAfterSendFailed}">
    <div class="alert alert-warning msg-sent-warning" role="alert" data-carlos-attachments-after-send-failed="true">
        <fmt:message key="messenger.SentMessage.attachmentCleanupFailed"/>
    </div>
</c:if>
<%-- Send and Archive (#6042): the reply went out, but the message replied to is still in the inbox. --%>
<c:if test="${page.archiveAfterSendFailed}">
    <div class="alert alert-warning msg-sent-warning" role="alert" data-carlos-archive-after-send-failed="true">
        <fmt:message key="messenger.SentMessage.archiveFailed"/>
    </div>
</c:if>
<div class="msg-sent-actions">
    <a class="btn btn-outline-secondary" href="${carlos:forHtmlAttribute(page.composeUrl)}">
        <i class="fa-solid fa-pencil"></i>&nbsp;<fmt:message key="messenger.DisplayMessages.btnCompose"/></a>
    <a class="btn btn-primary" href="${carlos:forHtmlAttribute(page.inboxUrl)}">
        <i class="fa-solid fa-inbox"></i>&nbsp;<fmt:message key="messenger.SentMessagebtnBack"/></a>
    <c:if test="${page.scheduleNav.showExitButton}">
        <button type="button" class="btn btn-outline-secondary" data-on-click="messenger.exit">
            <i class="fa-solid fa-right-from-bracket"></i>&nbsp;<fmt:message key="messenger.SentMessage.btnExit"/></button>
    </c:if>
</div>
</body>
</html>
