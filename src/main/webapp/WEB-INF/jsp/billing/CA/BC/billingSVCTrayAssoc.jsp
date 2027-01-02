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

    SPDX-License-Identifier: GPL-3.0-or-later

--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <carlos:stylesheet href="/share/css/extractedFromPages.css" media="all"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/billing/CA/BC/billingSVCTrayAssoc.js" defer="defer"/>
        <title>Manage Procedure and Tray Fee Associations</title>
        <%@ include file="/WEB-INF/jsp/common/carlosTableAssets.jspf" %>
    </head>
    <body>
    <%-- The only error list on this page. The messages echo the submitted service codes; the tag encodes them. --%>
    <c:if test="${not empty actionErrors}">
        <div class="action-errors">
            <carlos:messages value="${actionErrors}" cssClass="errorMessage"/>
        </div>
    </c:if>
    <form id="supServiceCodeAssocActionForm" name="supServiceCodeAssocActionForm" action="${pageContext.request.contextPath}/billing/CA/BC/supServiceCodeAssocSave" method="post">
        <input type="hidden" name="id" id="id"/>
        <fieldset>
            <legend> Edit Procedure/Tray Fee
                Associations
            </legend>
            <p><label for="primaryCode"> Procedure Fee Code: </label>
                <input type="text" name="primaryCode" id="primaryCode" value="${carlos:forHtmlAttribute(primaryCode)}"/>
                <a href="#"
                   data-on-click="billing.bc.trayAssoc.search"
                   data-search-url="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/BC/support/BillingFeeItem"
                   data-form="supServiceCodeAssocActionForm"
                   data-field="primaryCode">Search</a>
            </p>
            <p><label for="secondaryCode"> Tray Fee Code: </label>
                <input type="text" name="secondaryCode" id="secondaryCode" value="${carlos:forHtmlAttribute(secondaryCode)}"/>
                <a href="#"
                   data-on-click="billing.bc.trayAssoc.search"
                   data-search-url="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/BC/support/BillingFeeItem"
                   data-form="supServiceCodeAssocActionForm"
                   data-field="secondaryCode">Search</a>
            </p>
            <input type="submit" name="submitButton" value="Save Association"/>
            <button type="button" data-on-click="billing.bc.trayAssoc.clear">Clear</button>
        </fieldset>
    </form>
    <%-- Navigation replaces results only, preserving unsaved fee codes. Sorting remains within each page. --%>
    <div id="serverTableRegion" data-server-page-region>
    <p/><c:if test="${not empty list}">
<table class="displayGrid" data-carlos-table data-page-size="0" data-default-sort="1" data-default-order="descending">
<thead><tr>
        <th scope="col">Procedure Fee Code</th>
        <th scope="col">Tray Fee Code</th>
        <th scope="col">Options</th>
    </tr></thead>
<tbody><c:forEach var="tableRow" items="${list}" varStatus="tableRowStatus"><tr class="${tableRowStatus.count % 2 == 0 ? 'even' : 'odd'}">
        <td data-sort-value="${carlos:forHtmlAttribute(carlos:tableSortValue(tableRow.billingServiceNo))}" data-sort-type="${carlos:tableSortType(tableRow.billingServiceNo)}"><carlos:encode value="${tableRow.billingServiceNo}"/></td>
        <td data-sort-value="${carlos:forHtmlAttribute(carlos:tableSortValue(tableRow.billingServiceTrayNo))}" data-sort-type="${carlos:tableSortType(tableRow.billingServiceTrayNo)}"><carlos:encode value="${tableRow.billingServiceTrayNo}"/></td>
        <td><a href="#"
               data-on-click="billing.bc.trayAssoc.edit"
               data-primary="${carlos:forHtmlAttribute(tableRow.billingServiceNo)}"
               data-secondary="${carlos:forHtmlAttribute(tableRow.billingServiceTrayNo)}">Edit</a><br /><a href="#"
               data-on-click="billing.bc.trayAssoc.delete"
               data-delete-action="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/BC/supServiceCodeAssocDelete"
               data-id="${carlos:forHtmlAttribute(tableRow.id)}">Delete</a></td>
    </tr></c:forEach></tbody>
</table>
</c:if>
<c:if test="${empty list}">Nothing found to display.</c:if>
<%@ include file="/WEB-INF/jspf/server-table-page.jspf" %>
</div>
    </body>
</html>
