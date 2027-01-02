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
  CreateMessage.jsp - Message composition interface for CARLOS EMR Messenger.

  View model: MessageComposeViewModel (request attribute "page") prepared by
  MessageComposeController / MessageController via MessageComposeViewModelAssembler.
  Behavior lives in /js/messenger/createMessage.js.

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
    <title><fmt:message key="messenger.CreateMessage.title"/></title>
    <carlos:stylesheet href="/library/toastui/toastui-editor.min.css"/>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:stylesheet href="/share/css/global.css"/>
    <carlos:stylesheet href="/css/fontawesome-all.min.css"/>
    <carlos:stylesheet href="/css/carlosPage.css"/>
    <carlos:stylesheet href="/css/messenger/messengerCommon.css"/>
    <carlos:stylesheet href="/css/messenger/createMessage.css"/>
    <c:if test="${page.scheduleNav.showScheduleNav}">
        <carlos:stylesheet href="/css/topnav.css"/>
    </c:if>
    <carlos:script src="/library/dompurify/purify.min.js" defer="defer"/>
    <carlos:script src="/library/toastui/toastui-editor-all.min.js" defer="defer"/>
    <c:if test="${not empty page.toastUiI18nCode}">
        <carlos:script src="/library/toastui/i18n/${page.toastUiI18nCode}.js" defer="defer"/>
    </c:if>
    <carlos:script src="/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/share/javascript/messengerMarkdown.js" defer="defer"/>
    <carlos:script src="/js/messenger/messengerCommon.js" defer="defer"/>
    <carlos:script src="/js/messenger/createMessage.js" defer="defer"/>
</head>
<body>
<div data-start="messenger.createMessage"
     data-settings="${carlos:forJsonAttribute(page.settings)}">
    <%@ include file="messengerScheduleNav.jspf" %>
    <div id="msg-alert-container" class="msg-compose-alerts"></div>
    <table class="msg-compose-outer" role="presentation">
        <tr>
            <td class="valign-top">
                <h4>&nbsp;<i class="fa-regular fa-envelope" title="<fmt:message key="messenger.ViewMessage.msgMessenger"/>"></i>&nbsp;<fmt:message key="messenger.CreateMessage.msgCreate"/></h4>
            </td>
            <td></td>
            <td class="align-right"></td>
        </tr>
    </table>

    <table class="MainTable msg-compose-outer" id="scrollNumber1" role="presentation">
        <tr>
            <td class="MainTableRightColumn">
                <table class="msg-compose-inner" role="presentation">
                    <tr>
                        <td>
                            <div class="msg-compose-toolbar">
                                <a class="btn btn-primary" href="${carlos:forHtmlAttribute(page.inboxUrl)}">
                                    <fmt:message key="messenger.ViewMessage.btnInbox"/>
                                </a>
                                <a class="btn btn-outline-secondary" href="${carlos:forHtmlAttribute(page.clearUrl)}">
                                    <fmt:message key="messenger.CreateMessage.btnClear"/>
                                </a>
                                <c:if test="${page.scheduleNav.showExitButton}">
                                    <button type="button" class="btn btn-outline-secondary" data-on-click="messenger.exit">
                                        <fmt:message key="messenger.CreateMessage.btnExit"/>
                                    </button>
                                </c:if>
                            </div>
                        </td>
                    </tr>
                    <tr>
                        <td>
                            <form action="${pageContext.request.contextPath}/messenger/CreateMessage"
                                  method="post"
                                  data-on-submit="messenger.validateSend">
                                <c:if test="${page.scheduleNav.showScheduleNav}">
                                    <input type="hidden" name="scheduleNav" value="1"/>
                                </c:if>
                                <input type="hidden" name="attachmentKey" value="${carlos:forHtmlAttribute(page.attachmentKey)}"/>
                                <input type="hidden"
                                       name="${carlos:forHtmlAttribute(page.formSubmissionParam)}"
                                       value="${carlos:forHtmlAttribute(page.formSubmissionToken)}"/>
                                <input type="hidden" name="archiveMessageId" value="${carlos:forHtmlAttribute(page.archiveMessageId)}"/>
                                <input type="hidden" name="archiveAfterSend" value=""/>
                                <table class="card card-body bg-body-tertiary msg-compose-outer" role="presentation">
                                    <tr class="subheader">
                                        <th><fmt:message key="messenger.CreateMessage.msgRecipients"/></th>
                                        <th colspan="2" class="align-left"><fmt:message key="messenger.CreateMessage.msgMessage"/></th>
                                    </tr>
                                    <tr>
                                        <td class="valign-top"><br/>
                                            <div class="ChooseRecipientsBox msg-compose-recipients">
                                                <table role="presentation">
                                                    <tr>
                                                        <td class="d-flex flex-wrap align-items-center gap-2 msg-compose-recipient-cell">
                                                            <c:if test="${page.recall}">
                                                                <div>
                                                                    <input name="provider"
                                                                           value="${carlos:forHtmlAttribute(page.delegate)}"
                                                                           type="checkbox"
                                                                           checked="checked"/>
                                                                    <strong><a title="default recall delegate: ${carlos:forHtmlAttribute(page.delegateName)}">default: ${carlos:forHtml(page.delegateName)}</a></strong>
                                                                </div>
                                                            </c:if>

                                                            <div id="member-groups">
                                                                <strong><fmt:message key="messenger.CreateMessage.memberGroups"/></strong>
                                                                <c:forEach items="${page.groups}" var="group">
                                                                    <details>
                                                                        <summary>
                                                                            <input type="checkbox"
                                                                                   name="tableDFR"
                                                                                   id="member_group_${carlos:forHtmlAttribute(group.safeId)}"
                                                                                   value="${carlos:forHtmlAttribute(group.id)}"
                                                                                   data-on-click="messenger.checkGroup"/>
                                                                            <label for="member_group_${carlos:forHtmlAttribute(group.safeId)}">${carlos:forHtml(group.description)}</label>
                                                                        </summary>
                                                                        <c:forEach items="${group.members}" var="member">
                                                                            <div class="group_member_contact">
                                                                                <input type="checkbox"
                                                                                       name="provider"
                                                                                       class="member_group_${carlos:forHtmlAttribute(group.safeId)}"
                                                                                       id="${carlos:forHtmlAttribute(group.safeId)}-${carlos:forHtmlAttribute(member.safeCompositeId)}"
                                                                                       value="${carlos:forHtmlAttribute(member.compositeId)}"/>
                                                                                <label for="${carlos:forHtmlAttribute(group.safeId)}-${carlos:forHtmlAttribute(member.safeCompositeId)}">
                                                                                    ${carlos:forHtml(member.lastName)}, ${carlos:forHtml(member.firstName)}
                                                                                </label>
                                                                            </div>
                                                                        </c:forEach>
                                                                    </details>
                                                                </c:forEach>
                                                            </div>

                                                            <hr class="msg-compose-divider"/>

                                                            <details open="open">
                                                                <summary>
                                                                    <strong><fmt:message key="messenger.CreateMessage.localMembers"/></strong>
                                                                </summary>
                                                                <c:forEach items="${page.localMembers}" var="member">
                                                                    <div class="member_contact">
                                                                        <input type="checkbox"
                                                                               name="provider"
                                                                               id="0-${carlos:forHtmlAttribute(member.safeCompositeId)}"
                                                                               value="${carlos:forHtmlAttribute(member.compositeId)}"
                                                                               <c:if test="${member.checked}">checked="checked"</c:if>/>
                                                                        <label for="0-${carlos:forHtmlAttribute(member.safeCompositeId)}">
                                                                            ${carlos:forHtml(member.lastName)}, ${carlos:forHtml(member.firstName)}
                                                                        </label>
                                                                    </div>
                                                                </c:forEach>
                                                            </details>
                                                        </td>
                                                    </tr>
                                                </table>
                                            </div>
                                        </td>
                                        <td class="valign-top" colspan="2">
                                            <div class="row">
                                                <div class="col-auto">
                                                    <label for="subject" class="form-label"><fmt:message key="messenger.CreateMessage.formSubject"/> :</label>
                                                </div>
                                                <div class="col">
                                                    <%-- No maxlength: browser UTF-16 truncation would silently clip emoji; server and JS check code points. --%>
                                                    <input type="text"
                                                           name="subject"
                                                           id="subject"
                                                           class="form-control w-75"
                                                           value="${carlos:forHtmlAttribute(page.subject)}"/>
                                                </div>
                                                <div id="messagediv"></div>
                                            </div>
                                            <textarea name="message" rows="15" class="msg-compose-textarea" data-start="focus">${carlos:forHtml(page.body)}</textarea>
                                            <table role="presentation">
                                                <tr>
                                                    <td>
                                                        <button type="submit"
                                                                class="btn btn-primary"
                                                                data-on-click="messenger.prepareSend"
                                                                title="<fmt:message key="messenger.CreateMessage.btnSendMessage"/>"><i class="fa-solid fa-share-from-square"></i>&nbsp;<fmt:message key="messenger.CreateMessage.btnSendMessage"/></button>
                                                    </td>
                                                    <td>
                                                        <button type="button"
                                                                class="btn btn-secondary"
                                                                id="sendArchive"
                                                                data-message-id="${carlos:forHtmlAttribute(page.archiveMessageId)}"
                                                                data-on-click="messenger.sendAndArchive"
                                                                title="<fmt:message key="messenger.CreateMessage.btnSendnArchiveMessage"/>"><i class="fa-solid fa-envelope-circle-check"></i>&nbsp;<fmt:message key="messenger.CreateMessage.btnSendnArchiveMessage"/></button>
                                                    </td>
                                                </tr>
                                            </table>
                                            <c:if test="${page.hasStagedAttachments}">
                                                <br/>
                                                <fmt:message key="messenger.CreateMessage.msgAttachments"/>
                                            </c:if>
                                            <div id="pdf-attachment-indicator" class="msg-compose-indicator-hidden">
                                                <br/>
                                                <fmt:message key="messenger.CreateMessage.msgAttachments"/>
                                            </div>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td class="subheader"></td>
                                        <td class="subheader msg-compose-bold" colspan="2">
                                            <fmt:message key="messenger.CreateMessage.msgLinkThisMessage"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td><br/><br/>&nbsp;</td>
                                        <td class="msg-compose-demo-col">
                                            <input type="text" name="keyword" id="keyword" class="form-control"/>
                                            <input type="hidden" name="demographic_no" value="${carlos:forHtmlAttribute(page.demographicNo)}"/>
                                        </td>
                                        <td>
                                            <input type="button"
                                                   class="btn btn-outline-secondary"
                                                   name="searchDemo"
                                                   data-on-click="messenger.searchDemo"
                                                   value="<fmt:message key="messenger.CreateMessage.msgSearchDemographic"/>"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td></td>
                                        <td colspan="2" class="msg-compose-bold">
                                            <fmt:message key="messenger.CreateMessage.msgSelectedDemographic"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td></td>
                                        <td>
                                            <input type="text"
                                                   name="selectedDemo"
                                                   readonly="readonly"
                                                   class="msg-plain-input"
                                                   value="${carlos:forHtmlAttribute(page.selectedDemoName)}"/>
                                        </td>
                                        <td>
                                            <input type="button"
                                                   class="btn btn-outline-secondary"
                                                   name="attachDemo"
                                                   data-on-click="messenger.attachDemo"
                                                   value="<fmt:message key="messenger.CreateMessage.msgAttachDemographic"/>"/>
                                            <input type="button"
                                                   class="btn btn-outline-secondary"
                                                   name="clearDemographic"
                                                   data-on-click="messenger.clearDemographic"
                                                   value="<fmt:message key="messenger.CreateMessage.msgClearSelectedDemographic"/>"/>
                                        </td>
                                    </tr>
                                </table>
                            </form>
                        </td>
                    </tr>
                </table>
            </td>
        </tr>
    </table>
</div>
</body>
</html>
