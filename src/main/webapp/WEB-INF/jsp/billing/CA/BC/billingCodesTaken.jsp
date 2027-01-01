<%--
    SPDX-License-Identifier: GPL-3.0-or-later
    Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
    The way the codes get into the page that opened the list comes from billingDigNewUpdate.jsp,
    billingCodeNewUpdate.jsp and billingReferCodeUpdate.jsp.

    Writes the codes taken from a list into the page that opened it, and closes the list. The values are those of
    BillingCodeSearchController: the name of the form, and its fields with their codes.

    @since 2026-12-29
--%>
<%@ page contentType="text/html; charset=UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="billing.bc.title" var="billingTitle"/>
<fmt:message key="billing.bc.codeList.msgNoneSelected" var="noneSelectedMsg"/>
<fmt:message key="global.btnBack" var="backLabel"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
<head>
    <link rel="icon" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/images/favicon.ico"/>
    <title><carlos:encode value="${billingTitle}"/></title>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/billing/CA/BC/billingCodesTaken.js" defer="defer"/>
</head>
<body>
<c:choose>
    <c:when test="${empty fields}">
        <p><carlos:encode value="${noneSelectedMsg}"/></p>
        <button type="button" data-on-click="go-back"><carlos:encode value="${backLabel}"/></button>
    </c:when>
    <c:otherwise>
        <div hidden="hidden" data-start="billing.bc.codesTaken" data-form="${carlos:forHtmlAttribute(form)}">
            <c:forEach items="${fields}" var="field">
                <span data-bc-code-field="${carlos:forHtmlAttribute(field.key)}"
                      data-bc-code-value="${carlos:forHtmlAttribute(field.value)}"></span>
            </c:forEach>
        </div>
    </c:otherwise>
</c:choose>
</body>
</html>
