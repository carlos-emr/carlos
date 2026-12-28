<%--
    SPDX-License-Identifier: GPL-3.0-or-later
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

    This view renders only after a committed payment or correction.
--%><%@ page contentType="text/html;charset=UTF-8" pageEncoding="UTF-8" %>

<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
<head>
    <meta charset="UTF-8">
    <link rel="icon" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/images/favicon.ico"/>
    <link rel="stylesheet" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/library/bootstrap/5.3.8/css/bootstrap.min.css">
    <title><fmt:message key="billing.billingCorrection.saved.title"/></title>
</head>
<body class="p-4">
<h1 class="h4"><fmt:message key="billing.billingCorrection.saved.title"/></h1>
<p role="status"><fmt:message key="billing.billingCorrection.saved.reload"/></p>
<a class="btn btn-primary" id="billing-correction-reopen"
   href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/ON/BillingONCorrection?billing_no=${carlos:forUriComponent(correctionBillingNo)}<c:if test="${not empty param.adminSubmit}">&amp;admin</c:if>">
    <fmt:message key="billing.billingCorrection.refused.reopen"/>
</a>
</body>
</html>
