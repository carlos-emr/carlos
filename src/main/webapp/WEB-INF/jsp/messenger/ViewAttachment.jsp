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
  ViewAttachment.jsp - Hierarchical chart-item attachment viewer.

  View model: MessageAttachmentViewModel (request attribute "page") prepared by
  MessageAttachmentController#showChartItems. Does not require msgSessionBean (DEF-188).
  Tree interaction lives in /js/messenger/viewAttachment.js.

  @since 2003
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="global.btnClose" var="closeLabel"/>
<fmt:message key="messenger.ViewAttachment.saveAttachments" var="saveAttachmentsMsg"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <meta charset="UTF-8"/>
    <title><fmt:message key="messenger.ViewAttachment.title"/></title>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:stylesheet href="/css/fontawesome-all.min.css"/>
    <carlos:stylesheet href="/share/css/global.css"/>
    <carlos:stylesheet href="/css/carlosPage.css"/>
    <carlos:stylesheet href="/messenger/encounterStyles.css"/>
    <carlos:stylesheet href="/share/css/extractedFromPages.css"/>
    <carlos:stylesheet href="/css/messenger/messengerCommon.css"/>
    <carlos:script src="/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/messenger/messengerCommon.js" defer="defer"/>
    <carlos:script src="/js/messenger/viewAttachment.js" defer="defer"/>
</head>
<body>
<div class="container-fluid px-2 py-2"
     data-start="messenger.attachmentTree"
     data-settings="${carlos:forJsonAttribute(page.settings)}">

    <div id="jsAlertBanner"
         class="alert alert-danger alert-dismissible msg-alert-banner-hidden"
         role="alert">
        <span id="jsAlertText"></span>
        <button type="button"
                class="btn-close"
                data-on-click="messenger.dismissAlert"
                aria-label="${carlos:forHtmlAttribute(closeLabel)}"></button>
    </div>

    <div class="page-header-bar d-flex align-items-center justify-content-between py-2 mb-2 border-bottom"
         id="header">
        <div class="d-flex align-items-center gap-2">
            <i class="fa-regular fa-paperclip" aria-hidden="true"></i>
            <span class="fw-semibold"><fmt:message key="messenger.CreateMessage.msgMessenger"/></span>
        </div>
        <div class="d-flex align-items-center gap-3">
            <span class="text-muted small">
                <fmt:message key="messenger.generatePreviewPDF.attachDocFor"/>
            </span>
            <a href="${pageContext.request.contextPath}/encounter/ViewAbout" target="_blank" rel="noopener" class="small text-decoration-none">
                <fmt:message key="global.about"/>
            </a>
            <a href="${pageContext.request.contextPath}/encounter/ViewLicense" target="_blank" rel="noopener" class="small text-decoration-none">
                <fmt:message key="global.license"/>
            </a>
        </div>
    </div>

    <div class="bg-light border rounded p-2">
        <div class="mb-2">
            <button type="button"
                    class="btn btn-outline-secondary btn-sm"
                    data-on-click="messenger.closeAttachment">
                <i class="fa-regular fa-circle-xmark" aria-hidden="true"></i>
                <fmt:message key="messenger.generatePreviewPDF.btnClose"/>
            </button>
        </div>
        <form method="post" action="${pageContext.request.contextPath}/messenger/AdjustAttachments">
            <input type="hidden" name="xmlDoc" value="${carlos:forHtmlAttribute(page.xmlDocEncoded)}"/>
            <input type="hidden" name="id" value="${carlos:forHtmlAttribute(page.attId)}"/>
            <input type="hidden" name="attachmentKey" value="${carlos:forHtmlAttribute(page.attachmentKey)}"/>

            <table class="MainTable cell-padding-0 cell-spacing-0" id="scrollNumber1">
                <tr>
                    <td class="MainTableLeftColumn">&nbsp;</td>
                    <td class="MainTableRightColumn">
                        <hr class="msg-tree-rule"/>
                        <div class="msg-tree-spacer"></div>

                        <span class="treeNode msg-tree-toggle"
                              role="button"
                              tabindex="0"
                              aria-expanded="true"
                              data-on-click="messenger.toggleTree"
                              data-on-keydown="messenger.toggleTreeKey"><img class="treeNode" src="${pageContext.request.contextPath}/messenger/img/minus.gif" alt=""/><fmt:message key="messenger.ViewAttachment.title"/></span>
                        <table class="treeTable cell-spacing-0 cell-padding-3" id="tblRoot">
                            <c:forEach items="${page.tables}" var="table">
                                <tr>
                                    <td>
                                        <span class="treeNode msg-tree-toggle"
                                              role="button"
                                              tabindex="0"
                                              aria-expanded="false"
                                              data-on-click="messenger.toggleTree"
                                              data-on-keydown="messenger.toggleTreeKey"><img class="treeNode" src="${pageContext.request.contextPath}/messenger/img/plus.gif" alt=""/>${carlos:forHtml(table.name)}</span>
                                        <table class="treeTable msg-tree-hidden cell-spacing-0 cell-padding-3">
                                            <c:forEach items="${table.items}" var="item">
                                                <tr>
                                                    <td>
                                                        <span class="treeNode msg-tree-toggle"
                                                              role="button"
                                                              tabindex="0"
                                                              aria-expanded="false"
                                                              data-on-click="messenger.toggleTree"
                                                              data-on-keydown="messenger.toggleTreeKey"><img class="treeNode" src="${pageContext.request.contextPath}/messenger/img/plus.gif" alt=""/>${carlos:forHtml(item.name)}: ${carlos:forHtml(item.value)}</span>
                                                        <table class="content msg-tree-hidden cell-spacing-0 cell-padding-3">
                                                            <c:forEach items="${item.fields}" var="field">
                                                                <tr>
                                                                    <td class="msg-tree-field-label">${carlos:forHtml(field.name)}: </td>
                                                                    <td>${carlos:forHtml(field.value)}</td>
                                                                </tr>
                                                            </c:forEach>
                                                        </table>
                                                    </td>
                                                </tr>
                                            </c:forEach>
                                        </table>
                                    </td>
                                </tr>
                            </c:forEach>
                        </table>
                        <br/>
                        <div class="msg-tree-controls">
                            <input type="submit" value="${carlos:forHtmlAttribute(saveAttachmentsMsg)}"/>
                            <a href="#" data-on-click="messenger.expandAll"><fmt:message key="global.expandall"/></a>
                            &nbsp;|&nbsp;
                            <a href="#" data-on-click="messenger.collapseAll"><fmt:message key="global.collapseall"/></a>
                        </div>
                    </td>
                </tr>
                <tr>
                    <td class="MainTableBottomRowLeftColumn"></td>
                    <td class="MainTableBottomRowRightColumn"></td>
                </tr>
            </table>
        </form>
    </div>
</div>
</body>
</html>
