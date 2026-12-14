<%--
  SPDX-License-Identifier: GPL-2.0-or-later
  Copyright (C) 2026 CARLOS Contributors
--%>
<%--
  Confirm a pending mobile authorization with the signed-in clinician.
  Show the client, clinician, facility and requested scopes before approval or denial.
  MobileStaff supplies mobileClient, mobileProvider, mobileFacility, mobileScopes and mobileRequest as request attributes.
  @since 2026.08
--%>
<%@ page contentType="text/html; charset=UTF-8" session="false" %>
<%@ page import="io.github.carlos_emr.carlos.utility.LocaleUtils" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<% pageContext.setAttribute("pageLocale", LocaleUtils.resolveBundleLocale(request)); %>
<fmt:setLocale value="${pageLocale}"/>
<fmt:setBundle basename="oscarResources"/>
<!doctype html>
<html lang="${carlos:forHtmlAttribute(pageLocale.language)}">
<head>
    <meta charset="utf-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <title><fmt:message key="mobile.consent.title"/></title>
    <link rel="stylesheet" href="<c:url value='/library/bootstrap/5.3.8/css/bootstrap.min.css'/>">
</head>
<body>
<main class="container py-5">
    <h1><fmt:message key="mobile.consent.title"/></h1>
    <p><fmt:message key="mobile.consent.msgAllow">
                <fmt:param value="${carlos:forHtml(mobileClient)}"/>
                <fmt:param value="${carlos:forHtml(mobileProvider)}"/>
                <fmt:param value="${carlos:forHtml(mobileFacility)}"/>
            </fmt:message></p>
    <p><fmt:message key="mobile.consent.labelScopes"/></p>
    <ul>
        <c:forEach items="${mobileScopes}" var="scope"><li><carlos:encode value="${scope}"/></li></c:forEach>
    </ul>
    <form method="post" action="<c:url value='/oauth2/consent'/>">
        <input type="hidden" name="${carlos:forHtmlAttribute(mobileCsrfName)}" value="${carlos:forHtmlAttribute(mobileCsrfToken)}">
        <input type="hidden" name="request" value="${carlos:forHtmlAttribute(mobileRequest)}">
        <button class="btn btn-outline-secondary" name="decision" value="deny"><fmt:message key="mobile.consent.btnDeny"/></button>
        <button class="btn btn-primary" name="decision" value="approve"><fmt:message key="mobile.consent.btnApprove"/></button>
    </form>
</main>
</body>
</html>
