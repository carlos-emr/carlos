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
    <meta charset="UTF-8"/>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title>CARLOS Nature of Injury</title>
    <carlos:stylesheet href="/share/css/oscar.css"/>
    <carlos:stylesheet href="/css/billing/CA/BC/supportPicker.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/billing/CA/BC/supportPicker.js" defer="defer"/>
</head>
<body class="carlos-support-body">
<table class="carlos-support-banner">
    <tr>
        <td class="carlos-support-banner-spacer"></td>
        <td class="carlos-support-banner-title">CARLOS Nature of Injury</td>
    </tr>
</table>
<br/>
<table class="carlos-support-table"
       data-start="billing.supportPicker"
       data-form-name="${carlos:forHtmlAttribute(page.formName())}"
       data-field-name="${carlos:forHtmlAttribute(page.fieldName())}">
    <tr class="carlos-support-header">
        <td>Link</td>
        <td>Level 1</td>
        <td>Level 2</td>
        <td>Level 3</td>
        <td>Usage Note</td>
    </tr>
    <c:forEach var="row" items="${page.rows()}" varStatus="ctr">
        <tr class="carlos-support-row ${ctr.index % 2 == 1 ? 'carlos-support-row-alt' : ''}">
            <td class="SmallerText">
                <a href="#"
                   data-on-click="billing.supportPicker.pick"
                   data-code="${carlos:forHtmlAttribute(row.code())}"><carlos:encode value="${row.code()}"/></a>
            </td>
            <td class="SmallerText"><carlos:encode value="${row.level1()}"/></td>
            <td class="SmallerText"><carlos:encode value="${row.level2()}"/></td>
            <td class="SmallerText"><carlos:encode value="${row.level3()}"/></td>
            <td class="SmallerText"><carlos:encode value="${row.usageNote()}"/></td>
        </tr>
    </c:forEach>
    <tr class="carlos-support-header">
        <td colspan="5">&nbsp;</td>
    </tr>
</table>
</body>
</html>
