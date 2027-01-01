<%--
    SPDX-License-Identifier: GPL-3.0-or-later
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
  ViewMessage.jsp - Primary message viewing interface.

  View model: MessageViewModel (request attribute "page") prepared by
  MessageController#show / MessageViewModelAssembler.
  Behavior lives in /js/messenger/viewMessage.js.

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
    <title><fmt:message key="messenger.ViewMessage.title"/></title>
    <carlos:stylesheet href="/library/toastui/toastui-editor.min.css"/>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:stylesheet href="/share/css/global.css"/>
    <carlos:stylesheet href="/css/fontawesome-all.min.css"/>
    <carlos:stylesheet href="/css/carlosPage.css"/>
    <carlos:stylesheet href="/css/messenger/messengerCommon.css"/>
    <carlos:stylesheet href="/css/messenger/viewMessage.css"/>
    <c:if test="${page.scheduleNav.showScheduleNav}">
        <carlos:stylesheet href="/css/topnav.css"/>
    </c:if>
    <carlos:script src="/library/dompurify/purify.min.js" defer="defer"/>
    <carlos:script src="/library/toastui/toastui-editor-all.min.js" defer="defer"/>
    <carlos:script src="/share/javascript/carlosCsrfForm.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/messenger/messengerCommon.js" defer="defer"/>
    <carlos:script src="/js/messenger/viewMessage.js" defer="defer"/>
</head>
<body>
<div data-start="messenger.viewMessage"
     data-settings="${carlos:forJsonAttribute(page.settings)}">
    <%@ include file="messengerScheduleNav.jspf" %>
    <form action="${pageContext.request.contextPath}/messenger/ReplyToSender" method="post">
        <input type="hidden" name="chartPatientNo" value="${carlos:forHtmlAttribute(page.chartPatientNo)}"/>
        <input type="hidden" name="searchString" value="${carlos:forHtmlAttribute(page.mailboxSearch)}"/>
        <input type="hidden" name="orderby" value="${carlos:forHtmlAttribute(page.mailboxOrder)}"/>
        <input type="hidden" name="boxType" value="${carlos:forHtmlAttribute(page.boxType)}"/>
        <c:if test="${page.scheduleNav.showScheduleNav}">
            <input type="hidden" name="scheduleNav" value="1"/>
        </c:if>
        <table class="MainTable msg-view-frame" id="scrollNumber1" role="presentation">
            <tr class="MainTableTopRow">
                <td class="MainTableTopRowLeftColumn">
                    <h4>&nbsp;<i class="fa-regular fa-envelope" title="<fmt:message key="messenger.ViewMessage.msgMessenger"/>"></i>&nbsp;<fmt:message key="messenger.ViewMessage.msgViewMessage"/></h4>
                </td>
                <td class="MainTableTopRowRightColumn"></td>
            </tr>
        </table>
        <table class="msg-view-frame" role="presentation">
            <tr class="msg-view-full">
                <td class="MainTableLeftColumn">&nbsp;</td>
                <td class="MainTableRightColumn Printable" colspan="2">
                    <table class="msg-view-full" role="presentation">
                        <tr class="DoNotPrint">
                            <td>
                                <table role="presentation">
                                    <tr>
                                        <c:if test="${not page.fromEncounter}">
                                            <td>
                                                <table class="messButtonsA" role="presentation">
                                                    <tr>
                                                        <td class="messengerButtonsA">
                                                            <a href="${carlos:forHtmlAttribute(page.inboxUrl)}" class="btn btn-primary">
                                                                <fmt:message key="messenger.ViewMessage.btnInbox"/>
                                                            </a>
                                                        </td>
                                                    </tr>
                                                </table>
                                            </td>
                                        </c:if>

                                        <c:if test="${page.fromSentBox}">
                                            <td>
                                                <table class="messButtonsA" role="presentation">
                                                    <tr>
                                                        <td class="messengerButtonsA">
                                                            <a href="${carlos:forHtmlAttribute(page.sentUrl)}" class="btn btn-primary">
                                                                <fmt:message key="messenger.ViewMessage.btnSent"/>
                                                            </a>
                                                        </td>
                                                    </tr>
                                                </table>
                                            </td>
                                        </c:if>

                                        <c:if test="${not page.fromEncounter}">
                                            <td>
                                                <table class="messButtonsA" role="presentation">
                                                    <tr>
                                                        <td class="messengerButtonsA">
                                                            <a href="${carlos:forHtmlAttribute(page.composeUrl)}" class="btn btn-outline-secondary">
                                                                <fmt:message key="messenger.ViewMessage.btnCompose"/>
                                                            </a>
                                                        </td>
                                                    </tr>
                                                </table>
                                            </td>
                                        </c:if>

                                        <td>
                                            <table class="messButtonsA" role="presentation">
                                                <tr>
                                                    <td class="messengerButtonsA">
                                                        <button type="button" class="btn btn-outline-secondary" data-on-click="print-page">
                                                            <fmt:message key="messenger.ViewMessage.btnPrint"/>
                                                        </button>
                                                    </td>
                                                </tr>
                                            </table>
                                        </td>

                                        <c:if test="${page.scheduleNav.showExitButton}">
                                            <td>
                                                <table class="messButtonsA" role="presentation">
                                                    <tr>
                                                        <td class="messengerButtonsA">
                                                            <button type="button" class="nav-link plain-button" data-on-click="messenger.exit">
                                                                <fmt:message key="messenger.ViewMessage.btnExit"/>
                                                            </button>
                                                        </td>
                                                    </tr>
                                                </table>
                                            </td>
                                        </c:if>
                                    </tr>
                                </table>
                            </td>
                        </tr>
                        <tr>
                            <td class="Printable">
                                <table class="card card-body bg-body-tertiary msg-view-full valign-top" role="presentation">
                                    <tr>
                                        <td class="Printable emphasis"><fmt:message key="messenger.ViewMessage.msgFrom"/>:</td>
                                        <td colspan="2" id="sentBy" class="Printable">${carlos:forHtml(page.sentBy)}</td>
                                    </tr>
                                    <tr>
                                        <td class="Printable emphasis"><fmt:message key="messenger.ViewMessage.msgTo"/>:</td>
                                        <td colspan="2" id="sentTo" class="Printable">${carlos:forHtml(page.sentTo)}</td>
                                    </tr>
                                    <tr>
                                        <td class="Printable emphasis"><fmt:message key="messenger.ViewMessage.msgSubject"/>:</td>
                                        <td colspan="2" id="msgSubject" class="Printable">${carlos:forHtml(page.subject)}</td>
                                    </tr>
                                    <tr>
                                        <td class="Printable emphasis"><fmt:message key="messenger.ViewMessage.msgDate"/>:</td>
                                        <td colspan="2" id="sentDate" class="Printable">
                                            ${carlos:forHtml(page.date)} ${carlos:forHtml(page.time)}
                                        </td>
                                    </tr>
                                    <c:if test="${page.hasAttach}">
                                        <tr class="DoNotPrint">
                                            <td><fmt:message key="messenger.ViewMessage.msgAttachments"/>:</td>
                                            <td colspan="2">
                                                <a href="${carlos:forHtmlAttribute(page.attachUrl)}"
                                                   data-on-click="open-window"
                                                   data-window="carlosMVA"
                                                   data-window-size="960x700">
                                                    <fmt:message key="messenger.ViewMessage.btnAttach"/>
                                                </a>
                                            </td>
                                        </tr>
                                    </c:if>
                                    <c:if test="${page.hasPdfAttach}">
                                        <tr class="DoNotPrint">
                                            <td><fmt:message key="messenger.ViewMessage.msgAttachments"/>:</td>
                                            <td colspan="2">
                                                <a href="${carlos:forHtmlAttribute(page.pdfAttachUrl)}"
                                                   data-on-click="open-window"
                                                   data-window="carlosMVA"
                                                   data-window-size="960x700">
                                                    <fmt:message key="messenger.ViewMessage.btnAttach"/>
                                                </a>
                                            </td>
                                        </tr>
                                    </c:if>

                                    <%-- The textarea carries no name so Reply/Forward/Delete never repost the message body. --%>
                                    <tr>
                                        <td></td>
                                        <td colspan="2" class="Printable">
                                            <p>&nbsp;</p>
                                            <div id="viewer" class="DoNotPrint"></div>
                                            <textarea id="msgBody"
                                                      aria-label="Message"
                                                      wrap="hard"
                                                      readonly="readonly"
                                                      rows="18"
                                                      cols="80"
                                                      class="DoNotPrint msg-view-body-hidden">${carlos:forHtml(page.body)}</textarea>
                                            <div id="print_helper">${carlos:forHtml(page.body)}</div>
                                        </td>
                                    </tr>

                                    <c:choose>
                                        <c:when test="${page.fromEncounter}">
                                            <tr>
                                                <td></td>
                                                <td>
                                                    <strong><fmt:message key="messenger.ViewMessage.demoLinked"/></strong>
                                                </td>
                                            </tr>
                                            <c:choose>
                                                <c:when test="${not empty page.attachedDemographics}">
                                                    <c:forEach items="${page.attachedDemographics}" var="patient">
                                                        <tr>
                                                            <td></td>
                                                            <td colspan="2">
                                                                ${carlos:forHtml(patient.name)}<br/>
                                                                <c:if test="${patient.writable}">
                                                                    <input type="button"
                                                                           class="btn DoNotPrint"
                                                                           name="writeToEncounter"
                                                                           data-demographic-no="${carlos:forHtmlAttribute(patient.demographicNo)}"
                                                                           data-message-id="${carlos:forHtmlAttribute(page.viewMessageId)}"
                                                                           data-provider-no="${carlos:forHtmlAttribute(page.providerNo)}"
                                                                           data-on-click="messenger.writeToEncounter"
                                                                           value="<fmt:message key="messenger.ViewMessage.writeToE"/>"/>
                                                                </c:if>
                                                            </td>
                                                        </tr>
                                                    </c:forEach>
                                                </c:when>
                                                <c:otherwise>
                                                    <tr>
                                                        <td></td>
                                                        <td><fmt:message key="messenger.ViewMessage.demoNotLinked"/></td>
                                                    </tr>
                                                </c:otherwise>
                                            </c:choose>
                                        </c:when>
                                        <c:otherwise>
                                            <tr class="DoNotPrint">
                                                <td></td>
                                                <td colspan="2">
                                                    <button type="submit" class="btn btn-primary" formaction="${pageContext.request.contextPath}/messenger/ReplyToSender"
                                                            title="<fmt:message key="messenger.ViewMessage.btnReply"/>"><i class="fa-solid fa-reply"></i>&nbsp;<fmt:message key="messenger.ViewMessage.btnReply"/></button>
                                                    <button type="submit" class="btn btn-primary" formaction="${pageContext.request.contextPath}/messenger/ReplyToAll"
                                                            title="<fmt:message key="messenger.ViewMessage.btnReplyAll"/>"><i class="fa-solid fa-reply-all"></i>&nbsp;<fmt:message key="messenger.ViewMessage.btnReplyAll"/></button>
                                                    <button type="submit" class="btn btn-secondary" formaction="${pageContext.request.contextPath}/messenger/ForwardMessage"
                                                            title="<fmt:message key="messenger.ViewMessage.btnForward"/>"><i class="fa-solid fa-share"></i>&nbsp;<fmt:message key="messenger.ViewMessage.btnForward"/></button>
                                                    <button type="submit" class="btn btn-danger" formaction="${pageContext.request.contextPath}/messenger/DeleteMessage"
                                                            title="<fmt:message key="messenger.ViewMessage.btnDelete"/>"><i class="fa-solid fa-trash"></i>&nbsp;<fmt:message key="messenger.ViewMessage.btnDelete"/></button>
                                                    <input type="hidden" name="messageNo" id="messageNo" value="${carlos:forHtmlAttribute(page.viewMessageId)}"/>
                                                </td>
                                            </tr>
                                            <tr class="subheader DoNotPrint">
                                                <td></td>
                                                <td colspan="2">
                                                    <strong><fmt:message key="messenger.ViewMessage.linkTo"/></strong>
                                                </td>
                                            </tr>
                                            <tr class="DoNotPrint">
                                                <td></td>
                                                <td>
                                                    <input type="text" name="keyword" id="keyword" class="form-control"/>
                                                </td>
                                                <td>
                                                    <input type="hidden" name="demographic_no" value="${carlos:forHtmlAttribute(page.demographicNo)}"/>
                                                    <input type="button"
                                                           class="btn btn-outline-secondary"
                                                           name="searchDemo"
                                                           data-on-click="messenger.searchDemo"
                                                           value="<fmt:message key="messenger.ViewMessage.searchDemo"/>"/>
                                                </td>
                                            </tr>
                                            <tr class="DoNotPrint">
                                                <td></td>
                                                <td colspan="2">
                                                    <strong><fmt:message key="messenger.ViewMessage.selectedDemo"/></strong>
                                                </td>
                                            </tr>
                                            <tr class="DoNotPrint">
                                                <td></td>
                                                <td>
                                                    <input type="text"
                                                           name="selectedDemo"
                                                           class="form-control msg-plain-input"
                                                           readonly="readonly"
                                                           value="${carlos:forHtmlAttribute(page.selectedDemoName)}"/>
                                                </td>
                                                <td>
                                                    <input type="button"
                                                           class="btn btn-outline-secondary"
                                                           name="linkDemo"
                                                           data-message-id="${carlos:forHtmlAttribute(page.viewMessageId)}"
                                                           data-provider-no="${carlos:forHtmlAttribute(page.providerNo)}"
                                                           data-on-click="messenger.linkToDemographic"
                                                           value="<fmt:message key="messenger.ViewMessage.linkToDemo"/>"/>
                                                    <input type="button"
                                                           class="btn btn-outline-secondary"
                                                           name="clearDemographic"
                                                           data-on-click="messenger.clearDemographic"
                                                           value="<fmt:message key="messenger.ViewMessage.clearDemo"/>"/>
                                                </td>
                                            </tr>
                                            <tr>
                                                <td></td>
                                                <td colspan="2">
                                                    <strong><fmt:message key="messenger.ViewMessage.demoLinked"/></strong>
                                                </td>
                                            </tr>
                                            <c:forEach items="${page.attachedDemographics}" var="patient">
                                                <tr>
                                                    <td></td>
                                                    <td>
                                                        <input type="text"
                                                               readonly="readonly"
                                                               class="msg-plain-input"
                                                               value="${carlos:forHtmlAttribute(patient.name)}"
                                                               title="${carlos:forHtmlAttribute(patient.demographicNo)}"/>
                                                        <span class="DoNotPrint">
                                                            <a href="${carlos:forHtmlAttribute(patient.editUrl)}"
                                                               data-on-click="open-window"
                                                               data-window="carlosMVA"
                                                               data-window-size="960x700"><fmt:message key="global.M"/></a>
                                                            <a href="${carlos:forHtmlAttribute(patient.encounterUrl)}"
                                                               data-on-click="open-window"
                                                               data-window="encounter"
                                                               data-window-size="960x700"><fmt:message key="global.E"/></a>
                                                            <a href="${carlos:forHtmlAttribute(patient.rxUrl)}"
                                                               data-on-click="open-window"
                                                               data-window="carlosMVA"
                                                               data-window-size="960x700">Rx</a>
                                                        </span>
                                                    </td>
                                                    <td class="DoNotPrint">
                                                        <button type="button"
                                                                class="btn btn-secondary"
                                                                name="writeEncounter"
                                                                data-demographic-no="${carlos:forHtmlAttribute(patient.demographicNo)}"
                                                                data-message-id="${carlos:forHtmlAttribute(page.viewMessageId)}"
                                                                data-provider-no="${carlos:forHtmlAttribute(page.providerNo)}"
                                                                data-on-click="messenger.writeToEncounter">
                                                            <i class="fa-solid fa-pen-to-square"></i>
                                                            <fmt:message key="messenger.ViewMessage.writeToE"/>
                                                        </button>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td></td>
                                                    <td>
                                                        <a class="DoNotPrint"
                                                           href="${carlos:forHtmlAttribute(patient.apptHistoryUrl)}"
                                                           data-on-click="open-window"
                                                           data-window="ApptHist"
                                                           data-window-size="850x400"
                                                           title="<fmt:message key="messenger.ViewMessage.clickApptHx"/>"><fmt:message key="encounter.oscarConsultationRequest.consultationFormPrint.msgappDate"/> <carlos:encode value="${patient.nextAppointmentDate}" context="html"/></a>
                                                    </td>
                                                    <td></td>
                                                </tr>
                                            </c:forEach>
                                        </c:otherwise>
                                    </c:choose>
                                </table>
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
    </form>
</div>
</body>
</html>
