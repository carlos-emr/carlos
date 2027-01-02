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
    SPDX-License-Identifier: GPL-3.0-or-later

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
    <title>Adjust Billing Codes</title>
    <carlos:stylesheet href="/encounter/encounterStyles.css"/>
    <carlos:stylesheet href="/share/css/extractedFromPages.css" media="all"/>
    <carlos:stylesheet href="/css/billing/CA/BC/billingCodeAdmin.css"/>
    <carlos:script src="/share/javascript/carlosCsrfForm.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/billing/CA/BC/billingCodeAdjust.js" defer="defer"/>
</head>
<body class="BodyStyle">
<table class="MainTable" id="scrollNumber1">
    <tr class="MainTableTopRow">
        <td width="10%" class="MainTableTopRowLeftColumn">Billing</td>
        <td width="88%" class="MainTableTopRowRightColumn">
            <table class="TopStatusBar">
                <tr>
                    <td>Adjust Billing Codes</td>
                    <td>&nbsp;</td>
                    <td style="text-align: right"><a
                            href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/encounter/ViewHelp"
                            target="_blank" rel="noopener" data-on-click="open-window"
                            data-window-size="400x300"><fmt:message key="global.help"/></a> | <%@ include file="/WEB-INF/jsp/includes/about-license-links.jspf" %></td>
                </tr>
            </table>
        </td>
    </tr>
    <tr>
        <td class="MainTableLeftColumn" valign="top">&nbsp; <a
                href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/BC/ViewBillingAddCode?addNew=true">Add Code</a></td>
        <td class="MainTableRightColumn">
            <form action="${pageContext.request.contextPath}/billing/CA/BC/ViewBillingCodeAdjust" method="get">
                <c:if test="${not empty returnMessage}">
                    <table>
                        <tr>
                            <td class="bc-fee-message"><carlos:encode value="${returnMessage}"/></td>
                        </tr>
                    </table>
                </c:if>
                <table>
                    <tr>
                        <td>Billing Code <input type="text" name="bCode" maxlength="5"/>
                            <input type="submit" name="Search"/></td>
                    </tr>
                </table>
            </form>
            <c:if test="${codes != null}">
                <c:choose>
                    <c:when test="${param.sortOrder eq 'desc'}">
                        <c:set var="newOrder" value=""/>
                        <c:set var="sortArrow" value="↑"/>
                    </c:when>
                    <c:when test="${empty param.sortOrder}">
                        <c:set var="newOrder" value="desc"/>
                        <c:set var="sortArrow" value="↓"/>
                    </c:when>
                    <c:otherwise>
                        <c:set var="newOrder" value=""/>
                        <c:set var="sortArrow" value=""/>
                    </c:otherwise>
                </c:choose>
                <table border="1" width="80%">
                    <tr>
                        <%-- The list shows only codes matching bCode, so the sort link keeps the search. --%>
                        <th>Service Code<a
                                href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/BC/ViewBillingCodeAdjust?sortOrder=${carlos:forUriComponent(newOrder)}&amp;bCode=${carlos:forUriComponent(param.bCode)}"><carlos:encode value="${sortArrow}"/></a></th>
                        <th>Description</th>
                        <th>Price</th>
                        <th>Options</th>
                    </tr>
                    <c:forEach var="bcd" items="${codes}">
                        <tr align="center">
                            <td><strong><carlos:encode value="${bcd.serviceCode}"/></strong></td>
                            <td><carlos:encode value="${bcd.description}"/></td>
                            <td><carlos:encode value="${bcd.value}"/></td>
                            <td>
                                <a href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/BC/ViewBillingEditCode?codeId=${carlos:forUriComponent(bcd.billingserviceNo)}">Edit</a>
                                <br>
                                <a href="#" data-on-click="billing.bc.fee.delete"
                                   data-code-id="${carlos:forHtmlAttribute(bcd.billingserviceNo)}"
                                   data-delete-url="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/BC/DeletePrivateCode">Delete</a>
                            </td>
                        </tr>
                    </c:forEach>
                </table>
            </c:if>
        </td>
    </tr>
    <tr>
        <td class="MainTableBottomRowLeftColumn"></td>
        <td class="MainTableBottomRowRightColumn"></td>
    </tr>
</table>
</body>
</html>
