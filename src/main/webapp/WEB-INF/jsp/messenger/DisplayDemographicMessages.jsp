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
  DisplayDemographicMessages.jsp - Displays messages linked to a specific patient.

  View model: MessageListViewModel (request attribute "page") prepared by
  MessageListController#showForPatient / MessageListViewModelAssembler.

  @since 2002-11-08
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="messenger.ViewMessage.msgAttachments" var="attachmentLabel"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="messenger.DisplayMessages.title"/></title>
    <carlos:stylesheet href="/css/carlosPage.css"/>
    <carlos:stylesheet href="/css/encounterStyles.css"/>
    <carlos:stylesheet href="/share/css/extractedFromPages.css"/>
    <carlos:stylesheet href="/css/messenger/messengerCommon.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/messenger/messengerCommon.js" defer="defer"/>
    <carlos:script src="/js/messenger/displayDemographicMessages.js" defer="defer"/>
</head>
<body class="BodyStyle links-stay-blue">
<div data-start="messenger.displayDemographicMessages">
    <table class="MainTable" id="scrollNumber1" role="presentation">
        <tr class="MainTableTopRow">
            <td class="MainTableTopRowLeftColumn"><fmt:message key="messenger.DisplayMessages.msgMessenger"/></td>
            <td class="MainTableTopRowRightColumn">
                <table class="TopStatusBar" role="presentation">
                    <tr>
                        <td>
                            <div class="DivContentTitle">
                                <h2>Messages related to <carlos:encode value="${page.demographicName}" context="html"/></h2>
                            </div>
                        </td>
                        <td></td>
                        <td class="align-right">
                            <a href="${pageContext.request.contextPath}/encounter/ViewAbout"
                               data-on-click="open-window"
                               data-window="About CARLOS"
                               data-window-size="700x600"><fmt:message key="global.about"/></a>
                        </td>
                    </tr>
                </table>
            </td>
        </tr>
        <tr>
            <td class="MainTableLeftColumn">&nbsp;</td>
            <td class="MainTableRightColumn">
                <table class="msg-full-table" role="presentation">
                    <tr>
                        <td>
                            <table class="cell-spacing-3" role="presentation">
                                <tr>
                                    <td>
                                        <table class="messButtonsA cell-spacing-0 cell-padding-3" role="presentation">
                                            <tr>
                                                <td class="messengerButtonsA">
                                                    <button type="button"
                                                            class="plain-button messengerButtons"
                                                            data-on-click="messenger.exit">
                                                        <fmt:message key="messenger.DisplayMessages.btnExit"/>
                                                    </button>
                                                </td>
                                            </tr>
                                        </table>
                                    </td>
                                </tr>
                            </table>
                        </td>
                    </tr>
                    <tr>
                        <td>
                            <form action="${carlos:forHtmlAttribute(page.unlinkAction)}" method="post">
                                <table class="msg-demo-table cell-spacing-1">
                                    <tr>
                                        <th class="msg-demo-th-check">&nbsp;</th>
                                        <th class="msg-demo-th">
                                            <a href="${carlos:forHtmlAttribute(page.fromSortUrl)}">
                                                <fmt:message key="messenger.DisplayMessages.msgFrom"/>
                                            </a>
                                        </th>
                                        <th class="msg-demo-th">
                                            <a href="${carlos:forHtmlAttribute(page.subjectSortUrl)}">
                                                <fmt:message key="messenger.DisplayMessages.msgSubject"/>
                                            </a>
                                        </th>
                                        <th class="msg-demo-th">
                                            <a href="${carlos:forHtmlAttribute(page.dateSortUrl)}">
                                                <fmt:message key="messenger.DisplayMessages.msgDate"/>
                                            </a>
                                        </th>
                                        <th class="msg-demo-th">
                                            <a href="${carlos:forHtmlAttribute(page.linkedSortUrl)}">
                                                <fmt:message key="messenger.DisplayMessages.msgLinked"/>
                                            </a>
                                        </th>
                                    </tr>
                                    <c:forEach items="${page.rows}" var="row">
                                        <tr>
                                            <td class="${row.integrated ? 'integratedMessage' : 'normalMessage'} msg-demo-cell-check">
                                                <input type="checkbox" name="messageNo" value="${carlos:forHtmlAttribute(row.messageId)}"/>
                                                <c:if test="${row.hasFileAttach}">
                                                    <img src="${pageContext.request.contextPath}/messenger/img/clip4.jpg"
                                                         alt="${carlos:forHtmlAttribute(attachmentLabel)}"/>
                                                </c:if>
                                                &nbsp;
                                            </td>
                                            <td class="${row.integrated ? 'integratedMessage' : 'normalMessage'}">
                                                <carlos:encode value="${row.sentBy}" context="html"/>
                                            </td>
                                            <td class="${row.integrated ? 'integratedMessage' : 'normalMessage'}">
                                                <a href="${carlos:forHtmlAttribute(row.viewUrl)}">
                                                    <carlos:encode value="${row.subject}" context="html"/>
                                                </a>
                                            </td>
                                            <td class="${row.integrated ? 'integratedMessage' : 'normalMessage'}">
                                                <carlos:encode value="${row.date}" context="html"/>
                                            </td>
                                            <td class="${row.integrated ? 'integratedMessage' : 'normalMessage'}">
                                                <carlos:encode value="${row.nameAge}" context="html"/>
                                            </td>
                                        </tr>
                                    </c:forEach>
                                </table>
                                <table class="msg-demo-table" role="presentation">
                                    <tr>
                                        <td>
                                            <input type="button" value="Unlink Messages" data-on-click="messenger.unlink"/>
                                        </td>
                                        <c:if test="${not empty page.allMessagesUrl}">
                                            <td class="msg-demo-spacer"></td>
                                            <td class="align-left">
                                                <a href="${carlos:forHtmlAttribute(page.allMessagesUrl)}">
                                                    <fmt:message key="messenger.DisplayMessages.msgAllMessage"/>
                                                </a>
                                            </td>
                                        </c:if>
                                    </tr>
                                </table>
                            </form>
                        </td>
                    </tr>
                </table>
            </td>
        </tr>
        <tr>
            <td class="MainTableBottomRowLeftColumn"></td>
            <td class="MainTableBottomRowRightColumn"></td>
        </tr>
    </table>
</div>
</body>
</html>
