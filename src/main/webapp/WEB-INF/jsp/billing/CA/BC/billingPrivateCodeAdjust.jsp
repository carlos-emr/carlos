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
    <title><fmt:message key="admin.admin.ManagePrivFrm"/></title>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:script src="/share/javascript/carlosCsrfForm.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/billing/CA/BC/billingCodeAdjust.js" defer="defer"/>
    <%@ include file="/WEB-INF/jsp/common/carlosTableAssets.jspf" %>
</head>
<body>
<h3><fmt:message key="admin.admin.ManagePrivFrm"/></h3>
<div class="container-fluid card card-body bg-body-tertiary">
    <a href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/BC/ViewBillingAddPrivateCode?addNew=true" class="btn btn-primary">Add Code</a>

    <form action="${pageContext.request.contextPath}/billing/CA/BC/ViewBillingPrivateCodeAdjust" method="get">
        <carlos:encode value="${returnMessage}"/>
    </form>
    <c:if test="${not empty codes}">
        <table class="table table-hover table-striped" data-carlos-table data-page-size="0" data-default-sort="1" data-default-order="descending">
            <thead>
            <tr>
                <th scope="col" class="sortable"><span data-table-sort>Service Code</span></th>
                <th scope="col" class="sortable"><span data-table-sort>Description</span></th>
                <th scope="col" class="sortable"><span data-table-sort>Price</span></th>
                <th scope="col">Options</th>
            </tr>
            </thead>
            <tbody>
            <c:forEach var="tableRow" items="${codes}" varStatus="tableRowStatus">
                <tr class="${tableRowStatus.count % 2 == 0 ? 'even' : 'odd'}">
                    <td data-sort-value="${carlos:forHtmlAttribute(carlos:tableSortValue(tableRow.serviceCode))}" data-sort-type="${carlos:tableSortType(tableRow.serviceCode)}">${carlos:forHtml(tableRow.serviceCode)}</td>
                    <td data-sort-value="${carlos:forHtmlAttribute(carlos:tableSortValue(tableRow.description))}" data-sort-type="${carlos:tableSortType(tableRow.description)}">${carlos:forHtml(tableRow.description)}</td>
                    <%-- Price is a String property, which displaytag sorted as text. --%>
                    <td data-sort-value="${carlos:forHtmlAttribute(carlos:tableSortValue(tableRow.value))}" data-sort-type="${carlos:tableSortType(tableRow.value)}">${carlos:forHtml(tableRow.value)}</td>
                    <td><a href="ViewBillingEditCode?codeId=${carlos:forUriComponent(tableRow.billingserviceNo)}&amp;whereTo=private">Edit</a> <br><a href="#" data-on-click="billing.bc.fee.delete" data-code-id="${carlos:forHtmlAttribute(tableRow.billingserviceNo)}" data-delete-url="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/BC/DeletePrivateCode">Delete</a></td>
                </tr>
            </c:forEach>
            </tbody>
        </table>
    </c:if>
    <c:if test="${empty codes}">Nothing found to display.</c:if>
</div>
</body>
</html>
