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
  DisplayMessages.jsp - Main mailbox display interface for CARLOS EMR Messenger.

  View model: MessageListViewModel (request attribute "page") prepared by
  MessageListController#showMailbox / MessageListViewModelAssembler.
  Behavior lives in /js/messenger/displayMessages.js.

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
    <title><fmt:message key="messenger.DisplayMessages.title"/></title>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:stylesheet href="/share/css/global.css"/>
    <carlos:stylesheet href="/css/fontawesome-all.min.css"/>
    <carlos:stylesheet href="/css/carlosPage.css"/>
    <carlos:stylesheet href="/css/messenger/displayMessages.css"/>
    <c:if test="${page.scheduleNav.showScheduleNav}">
        <carlos:stylesheet href="/css/topnav.css"/>
    </c:if>
    <carlos:script src="/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/messenger/messengerCommon.js" defer="defer"/>
    <carlos:script src="/js/messenger/displayMessages.js" defer="defer"/>
</head>
<body class="BodyStyle">
<div data-start="messenger.displayMessages">
    <%@ include file="messengerScheduleNav.jspf" %>
    <div class="page-header-bar page-header-bar--flex">
        <h4 class="page-header-title">
            <i class="fa-regular fa-envelope page-header-icon" title="<fmt:message key="messenger.DisplayMessages.msgMessenger"/>"></i>
            &nbsp;<c:choose>
                <c:when test="${page.pageType eq 0}"><fmt:message key="messenger.DisplayMessages.msgInbox"/></c:when>
                <c:when test="${page.pageType eq 1}"><fmt:message key="messenger.DisplayMessages.msgSentTitle"/></c:when>
                <c:when test="${page.pageType eq 2}"><fmt:message key="messenger.DisplayMessages.msgArchived"/></c:when>
                <c:when test="${page.pageType eq 3}">Messages related to <carlos:encode value="${page.demographicName}" context="html"/></c:when>
            </c:choose>
        </h4>
        <form action="${pageContext.request.contextPath}/messenger/DisplayMessages" method="post" class="page-header-search-form">
            <input name="boxType" type="hidden" value="${carlos:forHtmlAttribute(page.pageType)}"/>
            <input name="orderby" type="hidden" value="${carlos:forHtmlAttribute(page.orderby)}"/>
            <c:if test="${page.pageType eq 3}">
                <input name="demographic_no" type="hidden" value="${carlos:forHtmlAttribute(page.demographicNo)}"/>
            </c:if>
            <c:if test="${page.scheduleNav.showScheduleNav}">
                <input name="scheduleNav" type="hidden" value="1"/>
            </c:if>
            <div class="input-group input-group-sm">
                <input name="searchString"
                       type="text"
                       class="form-control"
                       placeholder="<fmt:message key="messenger.DisplayMessages.btnSearch"/>"
                       value="${carlos:forHtmlAttribute(page.searchString)}"/>
                <button name="btnSearch" type="submit" class="btn btn-primary" title="<fmt:message key="messenger.DisplayMessages.btnSearch"/>">
                    <i class="fa-solid fa-magnifying-glass"></i>
                </button>
                <button name="btnClearSearch" type="submit" class="btn btn-outline-secondary" title="<fmt:message key="messenger.DisplayMessages.btnClearSearch"/>">
                    <i class="fa-solid fa-xmark"></i>
                </button>
            </div>
        </form>
    </div>

    <form action="${carlos:forHtmlAttribute(page.listFormAction)}" method="post" id="msgList">
        <c:if test="${page.pageType eq 3}">
            <input name="demographic_no" type="hidden" value="${carlos:forHtmlAttribute(page.demographicNo)}"/>
        </c:if>
        <c:if test="${page.scheduleNav.showScheduleNav}">
            <input name="scheduleNav" type="hidden" value="1"/>
        </c:if>

        <c:if test="${not empty page.updateFailureCount}">
            <div class="alert alert-warning alert-dismissible fade show" role="alert">
                <fmt:message key="messenger.DisplayMessages.updatePartialFailure"/>
                <button type="button" class="btn-close" data-bs-dismiss="alert" aria-label="Close"></button>
            </div>
        </c:if>

        <table class="MainTable msg-list-table" id="scrollNumber1" role="presentation">
            <tr>
                <td class="MainTableRightColumn">
                    <table class="msg-list-table" role="presentation">
                        <tr>
                            <td>
                                <ul class="nav nav-tabs">
                                    <li class="nav-item">
                                        <a class="nav-link" href="${carlos:forHtmlAttribute(page.composeUrl)}">
                                            <fmt:message key="messenger.DisplayMessages.btnCompose"/>
                                        </a>
                                    </li>
                                    <li class="nav-item">
                                        <a class="nav-link${page.pageType eq 0 ? ' active' : ''}" href="${carlos:forHtmlAttribute(page.inboxUrl)}">
                                            <fmt:message key="messenger.DisplayMessages.btnRefresh"/>
                                        </a>
                                    </li>
                                    <li class="nav-item">
                                        <a class="nav-link${page.pageType eq 1 ? ' active' : ''}" href="${carlos:forHtmlAttribute(page.sentUrl)}">
                                            <fmt:message key="messenger.DisplayMessages.btnSent"/>
                                        </a>
                                    </li>
                                    <li class="nav-item">
                                        <a class="nav-link${page.pageType eq 2 ? ' active' : ''}" href="${carlos:forHtmlAttribute(page.deletedUrl)}">
                                            <fmt:message key="messenger.DisplayMessages.btnDeletedMessage"/>
                                        </a>
                                    </li>
                                    <c:if test="${page.scheduleNav.showExitButton}">
                                        <li class="nav-item">
                                            <button type="button" class="nav-link plain-button" data-on-click="messenger.exit">
                                                <fmt:message key="messenger.DisplayMessages.btnExit"/>
                                            </button>
                                        </li>
                                    </c:if>
                                </ul>
                            </td>
                        </tr>
                        <tr>
                            <td class="msg-list-actions-cell">
                                <span class="action-controls msg-list-controls-hidden">
                                    <c:if test="${page.pageType eq 0}">
                                        <button formaction="${carlos:forHtmlAttribute(page.archiveAction)}" type="submit" class="btn btn-light" title="<fmt:message key="messenger.DisplayMessages.formArchive"/>"><i class="fa-solid fa-box-archive"></i>&nbsp;<fmt:message key="messenger.DisplayMessages.formArchive"/></button>
                                        <button formaction="${carlos:forHtmlAttribute(page.markReadAction)}" type="submit" class="btn btn-light" title="<fmt:message key="messenger.DisplayMessages.markRead"/>"><i class="fa-solid fa-envelope-open-text"></i>&nbsp;<fmt:message key="messenger.DisplayMessages.markRead"/></button>
                                        <button formaction="${carlos:forHtmlAttribute(page.markUnreadAction)}" type="submit" class="btn btn-light" title="<fmt:message key="messenger.DisplayMessages.markUnRead"/>"><i class="fa-solid fa-envelope"></i>&nbsp;<fmt:message key="messenger.DisplayMessages.markUnRead"/></button>
                                    </c:if>
                                    <c:if test="${page.pageType eq 2}">
                                        <button formaction="${carlos:forHtmlAttribute(page.restoreAction)}" type="submit" class="btn btn-light" title="<fmt:message key="messenger.DisplayMessages.formUnarchive"/>"><i class="fa-solid fa-box-open"></i>&nbsp;<fmt:message key="messenger.DisplayMessages.formUnarchive"/></button>
                                    </c:if>
                                    &nbsp;
                                </span>
                                <span class="float-end">
                                    <c:if test="${not empty page.previousUrl}">
                                        <a href="${carlos:forHtmlAttribute(page.previousUrl)}" title="previous page"><fmt:message key="messenger.DisplayMessages.btnPrevious"/></a>
                                    </c:if>
                                    <c:if test="${not empty page.nextUrl}">
                                        <a href="${carlos:forHtmlAttribute(page.nextUrl)}" title="next page"><fmt:message key="messenger.DisplayMessages.btnNext"/></a>
                                    </c:if>
                                </span>
                            </td>
                        </tr>
                        <tr>
                            <td>
                                <table class="table table-sm table-striped table-hover">
                                    <thead>
                                    <tr>
                                        <th class="align-left">
                                            <c:if test="${page.pageType ne 1}">
                                                <input type="checkbox"
                                                       name="checkA"
                                                       id="checkA"
                                                       class="msg-list-check-all"
                                                       data-form="msgList"
                                                       data-on-click="messenger.checkAll"
                                                       title="<fmt:message key="messenger.DisplayMessages.msgAllMessage"/>"/>
                                            </c:if>
                                        </th>
                                        <th class="msg-list-status-col">
                                            <a class="nav-link" href="${carlos:forHtmlAttribute(page.statusSortUrl)}">
                                                <fmt:message key="messenger.DisplayMessages.msgStatus"/>
                                                <i class="fa-solid fa-caret-down"></i>
                                            </a>
                                        </th>
                                        <th class="align-left">
                                            <c:choose>
                                                <c:when test="${page.pageType eq 1}">
                                                    <a class="nav-link" href="${carlos:forHtmlAttribute(page.sentToSortUrl)}">
                                                        <fmt:message key="messenger.DisplayMessages.msgTo"/>
                                                        <i class="fa-solid fa-caret-down"></i>
                                                    </a>
                                                </c:when>
                                                <c:otherwise>
                                                    <a class="nav-link" href="${carlos:forHtmlAttribute(page.fromSortUrl)}">
                                                        <fmt:message key="messenger.DisplayMessages.msgFrom"/>
                                                        <i class="fa-solid fa-caret-down"></i>
                                                    </a>
                                                </c:otherwise>
                                            </c:choose>
                                        </th>
                                        <th class="align-left">
                                            <a class="nav-link" href="${carlos:forHtmlAttribute(page.subjectSortUrl)}">
                                                <fmt:message key="messenger.DisplayMessages.msgSubject"/>
                                                <i class="fa-solid fa-caret-down"></i>
                                            </a>
                                        </th>
                                        <th class="align-left">
                                            <a class="nav-link" href="${carlos:forHtmlAttribute(page.dateSortUrl)}">
                                                <fmt:message key="messenger.DisplayMessages.msgDate"/>
                                                <i class="fa-solid fa-caret-down"></i>
                                            </a>
                                        </th>
                                        <th class="align-left">
                                            <a class="nav-link" href="${carlos:forHtmlAttribute(page.linkedSortUrl)}">
                                                <fmt:message key="messenger.DisplayMessages.msgLinked"/>
                                                <i class="fa-solid fa-caret-down"></i>
                                            </a>
                                        </th>
                                    </tr>
                                    </thead>
                                    <tbody>
                                    <c:forEach items="${page.rows}" var="row">
                                        <tr class="${row.integrated ? 'integratedMessage' : ''}">
                                            <td class="msg-list-check-col">
                                                <c:if test="${page.pageType ne 1}">
                                                    <input type="checkbox"
                                                           class="chk"
                                                           name="messageNo"
                                                           data-on-change="messenger.syncControls"
                                                           value="${carlos:forHtmlAttribute(row.messageId)}"/>
                                                </c:if>
                                            </td>
                                            <td class="${row.unread ? 'msg-status-bold' : ''}">
                                                <fmt:message key="${row.statusKey}"/>
                                            </td>
                                            <td>
                                                <c:choose>
                                                    <c:when test="${page.pageType eq 1}">
                                                        <span class="recipientList"><carlos:encode value="${row.sentTo}" context="html"/></span>
                                                    </c:when>
                                                    <c:otherwise>
                                                        <carlos:encode value="${row.sentBy}" context="html"/>
                                                    </c:otherwise>
                                                </c:choose>
                                            </td>
                                            <td>
                                                <a href="${carlos:forHtmlAttribute(row.viewUrl)}">
                                                    <carlos:encode value="${row.subject}" context="html"/>
                                                </a>
                                                <c:if test="${row.hasAttachment}">
                                                    &nbsp;<i class="fa-solid fa-paperclip" title="attachment"></i>
                                                </c:if>
                                            </td>
                                            <td title="${carlos:forHtmlAttribute(row.date)}&nbsp;&nbsp;${carlos:forHtmlAttribute(row.time)}">
                                                <carlos:encode value="${row.date}" context="html"/>
                                            </td>
                                            <td>
                                                <carlos:encode value="${row.nameAge}" context="html"/>
                                            </td>
                                        </tr>
                                    </c:forEach>
                                    <tr>
                                        <td colspan="6">
                                            <span class="action-controls msg-list-controls-hidden">
                                                <c:if test="${page.pageType eq 0}">
                                                    <button formaction="${carlos:forHtmlAttribute(page.archiveAction)}" type="submit" class="btn btn-light" title="<fmt:message key="messenger.DisplayMessages.formArchive"/>"><i class="fa-solid fa-box-archive"></i>&nbsp;<fmt:message key="messenger.DisplayMessages.formArchive"/></button>
                                                    <button formaction="${carlos:forHtmlAttribute(page.markReadAction)}" type="submit" class="btn btn-light" title="<fmt:message key="messenger.DisplayMessages.markRead"/>"><i class="fa-solid fa-envelope-open-text"></i>&nbsp;<fmt:message key="messenger.DisplayMessages.markRead"/></button>
                                                    <button formaction="${carlos:forHtmlAttribute(page.markUnreadAction)}" type="submit" class="btn btn-light" title="<fmt:message key="messenger.DisplayMessages.markUnRead"/>"><i class="fa-solid fa-envelope"></i>&nbsp;<fmt:message key="messenger.DisplayMessages.markUnRead"/></button>
                                                </c:if>
                                                <c:if test="${page.pageType eq 2}">
                                                    <button formaction="${carlos:forHtmlAttribute(page.restoreAction)}" type="submit" class="btn btn-light" title="<fmt:message key="messenger.DisplayMessages.formUnarchive"/>"><i class="fa-solid fa-box-open"></i>&nbsp;<fmt:message key="messenger.DisplayMessages.formUnarchive"/></button>
                                                </c:if>
                                                &nbsp;
                                            </span>
                                            <span class="float-end">
                                                <c:if test="${not empty page.previousUrl}">
                                                    <a href="${carlos:forHtmlAttribute(page.previousUrl)}" title="previous page"><fmt:message key="messenger.DisplayMessages.btnPrevious"/></a>
                                                </c:if>
                                                <c:if test="${not empty page.nextUrl}">
                                                    <a href="${carlos:forHtmlAttribute(page.nextUrl)}" title="next page"><fmt:message key="messenger.DisplayMessages.btnNext"/></a>
                                                </c:if>
                                            </span>
                                        </td>
                                    </tr>
                                    </tbody>
                                </table>
                            </td>
                        </tr>
                    </table>
                </td>
            </tr>
            <tr>
                <td class="MainTableBottomRowLeftColumn"></td>
            </tr>
        </table>
    </form>
</div>
</body>
</html>
