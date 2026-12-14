<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
    This software is published under the GPL GNU General Public License.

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
