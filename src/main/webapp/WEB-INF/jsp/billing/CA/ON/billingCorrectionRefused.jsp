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

    The "correctionRefused" result of billing/CA/ON/UpdateBillingONCorrection:
    the page a biller reads when BillingCorrectionService refused a bill
    correction (BillingCorrectionRefusedException) for a reason they can act
    on, for example a settle that would leave more paid than the corrected
    total. The action has already set HTTP 409 and Cache-Control: no-store,
    and the service's transaction rolled the whole correction back: nothing in
    the submission was saved.

    Request attributes (set by UpdateBillingOnCorrection2Action):
      correctionRefusalKey       bundle key of the reason
                                 (billing.billingCorrection.refused.*)
      correctionRefusalArgument  the reason's {0}: a service code, or null.
                                 Never a patient value; shown encoded.
      correctionBillingNo        the bill number, for the link that reopens
                                 the bill

    The Reopen link keeps the admin correction view when the form was posted
    from it (adminSubmit). No other request data is printed.

    @since 2026-12-10
--%><%@ page contentType="text/html;charset=UTF-8" pageEncoding="UTF-8" %>

<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<!DOCTYPE html>
<html lang="${pageContext.request.locale.language}">
<head>
    <meta charset="UTF-8">
    <link rel="icon" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/images/favicon.ico"/>
    <link rel="stylesheet" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/library/bootstrap/5.3.8/css/bootstrap.min.css">
    <title><fmt:message key="billing.billingCorrection.refused.title"/></title>
</head>
<body class="p-4">
<h1 class="h4"><fmt:message key="billing.billingCorrection.refused.title"/></h1>
<%-- The reason keys go through MessageFormat (a fmt:param is always given), so their
     translations write an apostrophe as U+2019. The argument is HTML-encoded (carlos:encode,
     null-safe) before it is substituted: fmt:message itself prints the message unescaped. The
     param takes it as body content, not value="...", which the encoder lint reads as an
     attribute context. --%>
<div class="alert alert-warning" role="alert" id="billing-correction-refused"><fmt:message key="${correctionRefusalKey}"><fmt:param><carlos:encode value="${correctionRefusalArgument}"/></fmt:param></fmt:message></div>
<button type="button" class="btn btn-secondary" onclick="history.back()">
    <fmt:message key="billing.billingCorrection.refused.back"/>
</button>
<a class="btn btn-primary" id="billing-correction-reopen"
   href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/ON/BillingONCorrection?billing_no=${carlos:forUriComponent(correctionBillingNo)}<c:if test="${not empty param.adminSubmit}">&amp;admin</c:if>">
    <fmt:message key="billing.billingCorrection.refused.reopen"/>
</a>
</body>
</html>
