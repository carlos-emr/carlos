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
  SelectItems.jsp - Document transfer item selection tree.

  View model: DocumentTransferSelectViewModel (request attribute "page") prepared by
  DocumentTransferController#chooseItems / DocumentTransferViewModelAssembler.
  Tree interaction lives in /js/messenger/viewAttachment.js.

  @since 2003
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
    <title>Document Transfer</title>
    <carlos:stylesheet href="/css/carlosPage.css"/>
    <carlos:stylesheet href="/messenger/encounterStyles.css"/>
    <carlos:stylesheet href="/share/css/extractedFromPages.css"/>
    <carlos:stylesheet href="/css/messenger/messengerCommon.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/messenger/viewAttachment.js" defer="defer"/>
</head>
<body class="BodyStyle links-stay-blue">
<div data-start="messenger.attachmentTree"
     data-settings="${carlos:forJsonAttribute(page.settings)}">
    <table class="MainTable" id="scrollNumber1" role="presentation">
        <tr class="MainTableTopRow">
            <td class="MainTableTopRowLeftColumn">CARLOS Messenger</td>
            <td class="MainTableTopRowRightColumn">
                <table class="TopStatusBar" role="presentation">
                    <tr>
                        <td>Document Transfer</td>
                        <td></td>
                        <td class="align-right">
                            <a href="${pageContext.request.contextPath}/encounter/ViewAbout" target="_blank" rel="noopener">About</a>
                            |
                            <a href="${pageContext.request.contextPath}/encounter/ViewLicense" target="_blank" rel="noopener">License</a>
                        </td>
                    </tr>
                </table>
            </td>
        </tr>
        <tr>
            <td class="MainTableLeftColumn">&nbsp;</td>
            <td class="MainTableRightColumn">
                <hr class="msg-tree-rule"/>
                Please Select the eDocs you would like to transfer for this patient.
                Items without a check box will be sent by default.
                <div class="msg-tree-spacer"></div>

                <form method="post" action="${pageContext.request.contextPath}/messenger/Transfer/PostItems">
                    <input type="hidden" name="xmlDoc" value="${carlos:forHtmlAttribute(page.xmlDocEncoded)}"/>
                    <span class="treeNode msg-tree-toggle"
                          role="button"
                          tabindex="0"
                          aria-expanded="true"
                          data-on-click="messenger.toggleTree"
                          data-on-keydown="messenger.toggleTreeKey"><img class="treeNode" src="${pageContext.request.contextPath}/messenger/img/minus.gif" alt=""/>Document Transfer</span>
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
                                                          data-on-keydown="messenger.toggleTreeKey"><img class="treeNode" src="${pageContext.request.contextPath}/messenger/img/plus.gif" alt=""/><c:if test="${item.removable}"><input type="checkbox" name="item${carlos:forHtmlAttribute(item.itemId)}" data-on-click="messenger.stopBubble"/></c:if>${carlos:forHtml(item.name)}: ${carlos:forHtml(item.value)}</span>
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
                    <input type="submit" value="Send These eDocs"/>
                </form>

                <div class="msg-tree-controls">
                    <a href="#" data-on-click="messenger.expandAll">Expand All</a>
                    &nbsp;|&nbsp;
                    <a href="#" data-on-click="messenger.collapseAll">Collapse All</a>
                </div>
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
