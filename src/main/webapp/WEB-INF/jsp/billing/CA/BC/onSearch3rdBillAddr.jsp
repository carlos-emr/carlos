<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
    Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.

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

    CARLOS EMR Project
    https://github.com/carlos-emr/carlos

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
    <meta charset="UTF-8"/>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title>Add/Edit 3rd Bill Address</title>
    <carlos:stylesheet href="/billing/CA/BC/billingON.css"/>
    <carlos:stylesheet href="/css/billing/CA/BC/onSearch3rdBillAddr.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/billing/CA/BC/onSearch3rdBillAddr.js" defer="defer"/>
</head>
<body class="carlos-third-party-body">
<form method="post" name="titlesearch" action="${pageContext.request.contextPath}/billing/CA/BC/ViewOnSearch3rdBillAddr">
    <table border="0" cellpadding="1" cellspacing="0" width="100%" class="myDarkGreen">
        <tr>
            <td class="searchTitle" colspan="4"><span class="carlos-search-title-text">Search Address</span></td>
        </tr>
        <tr class="myYellow">
            <td class="blueText" width="10%" nowrap="nowrap">
                <input type="radio" name="search_mode" value="search_name"
                       <c:if test="${empty page.searchMode() or page.searchMode() eq 'search_name'}">checked="checked"</c:if>/> Name
            </td>
            <td class="blueText" nowrap="nowrap">
                <input type="radio" name="search_mode" value="postcode"
                       <c:if test="${page.searchMode() eq 'postcode'}">checked="checked"</c:if>/> Postcode
            </td>
            <td class="blueText" nowrap="nowrap">
                <input type="radio" name="search_mode" value="telephone"
                       <c:if test="${page.searchMode() eq 'telephone'}">checked="checked"</c:if>/> Tel.
            </td>
            <td valign="middle" rowspan="2" align="left">
                <input type="text" data-start="focus-and-select" name="keyword" value="" size="17" maxlength="100"/>
                <input type="hidden" name="orderby" value="${carlos:forHtmlAttribute(page.orderBy())}"/>
                <input type="hidden" name="limit1" value="0"/>
                <input type="hidden" name="limit2" value="${carlos:forHtmlAttribute(page.pageSize())}"/>
                <input type="hidden" name="submit" value="Search"/>
                <input type="submit" value="Search"/>
            </td>
        </tr>
    </table>
    <input type="hidden" name="param" value="${carlos:forHtmlAttribute(page.targetParam())}"/>
    <input type="hidden" name="param2" value="${carlos:forHtmlAttribute(page.targetParam2())}"/>
    <table width="95%" border="0">
        <tr>
            <td align="left">Results based on keyword(s): <carlos:encode value="${page.keyword()}"/></td>
        </tr>
    </table>
</form>

<center>
    <table width="100%" border="0" cellpadding="0" cellspacing="2" class="myYellow"
           data-start="billing.bcThirdPartySearch"
           data-param="${carlos:forHtmlAttribute(page.targetParam())}"
           data-param2="${carlos:forHtmlAttribute(page.targetParam2())}">
        <tr class="title">
            <th width="20%">Attention</th>
            <th width="20%">Company name</th>
            <th width="25%">Address</th>
            <th width="10%">City</th>
            <th width="10%">Postcode</th>
            <th>Phone</th>
        </tr>
        <c:forEach var="addr" items="${page.addresses()}" varStatus="ctr">
            <tr class="carlos-third-party-row ${ctr.index % 2 == 0 ? 'carlos-third-party-row-even' : 'carlos-third-party-row-odd'}"
                tabindex="0"
                data-on-click="billing.bcThirdPartySearch.pick"
                data-on-keydown="billing.bcThirdPartySearch.pickKey"
                data-attention="${carlos:forHtmlAttribute(addr.attention())}"
                data-company-name="${carlos:forHtmlAttribute(addr.companyName())}"
                data-address="${carlos:forHtmlAttribute(addr.address())}"
                data-city="${carlos:forHtmlAttribute(addr.city())}"
                data-province="${carlos:forHtmlAttribute(addr.province())}"
                data-postcode="${carlos:forHtmlAttribute(addr.postcode())}"
                data-bill-to="${carlos:forHtmlAttribute(addr.billTo())}">
                <td><carlos:encode value="${addr.attention()}"/></td>
                <td><carlos:encode value="${addr.displayCompanyName()}"/></td>
                <td><carlos:encode value="${addr.displayAddress()}"/></td>
                <td><carlos:encode value="${addr.city()}"/></td>
                <td><carlos:encode value="${addr.postcode()}"/></td>
                <td><carlos:encode value="${addr.telephone()}"/></td>
            </tr>
        </c:forEach>
    </table>

    <c:if test="${empty page.addresses()}">
        <fmt:message key="demographic.search.noResultsWereFound" var="noResultsMsg"/>
        <carlos:encode value="${noResultsMsg}"/>
    </c:if>

    <form method="post" name="nextform" action="${pageContext.request.contextPath}/billing/CA/BC/ViewOnSearch3rdBillAddr">
        <input type="hidden" name="submit" value="Search"/>
        <input type="hidden" name="param" value="${carlos:forHtmlAttribute(page.targetParam())}"/>
        <input type="hidden" name="param2" value="${carlos:forHtmlAttribute(page.targetParam2())}"/>
        <input type="hidden" name="keyword" value="${carlos:forHtmlAttribute(page.keyword())}"/>
        <input type="hidden" name="search_mode" value="${carlos:forHtmlAttribute(page.searchMode())}"/>
        <input type="hidden" name="orderby" value="${carlos:forHtmlAttribute(page.orderBy())}"/>
        <input type="hidden" name="limit2" value="${carlos:forHtmlAttribute(page.pageSize())}"/>
        <c:if test="${page.previousOffset() != null}">
            <fmt:message key="demographic.demographicsearch2apptresults.btnPrevPage" var="prevPageLabel"/>
            <button type="submit" class="mbttn" name="limit1" value="${carlos:forHtmlAttribute(page.previousOffset())}">
                <carlos:encode value="${prevPageLabel}"/>
            </button>
        </c:if>
        <c:if test="${page.nextOffset() != null}">
            <fmt:message key="demographic.demographicsearch2apptresults.btnNextPage" var="nextPageLabel"/>
            <button type="submit" class="mbttn" name="limit1" value="${carlos:forHtmlAttribute(page.nextOffset())}">
                <carlos:encode value="${nextPageLabel}"/>
            </button>
        </c:if>
    </form>
    <br/>
    <form method="post" action="${pageContext.request.contextPath}/billing/CA/BC/OnAddEdit3rdAddr" class="carlos-inline-form">
        <button type="submit" class="link-button">Add/Edit Address</button>
    </form>
</center>
</body>
</html>
