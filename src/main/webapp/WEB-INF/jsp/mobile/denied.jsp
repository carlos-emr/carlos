<%--
  SPDX-License-Identifier: GPL-3.0-or-later
  Copyright (C) 2026 CARLOS Contributors
--%>
<%--
  Explain a mobile authorization that ended without approval: a login or facility mismatch,
  or issuance paused (also by import maintenance) after the attempt was staged.
  Return the clinician to the registered application with the error response.
  MobileStaff supplies mobileDeniedReturn, the validated callback URL, as a request attribute,
  and mobileDeniedReason ("Paused") when the attempt was withdrawn because issuance is paused.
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
<c:choose>
    <c:when test="${mobileDeniedReason eq 'Paused'}">
        <fmt:message key="mobile.denied.titlePaused" var="deniedTitle"/>
        <fmt:message key="mobile.denied.msgPaused" var="deniedMessage"/>
    </c:when>
    <c:otherwise>
        <fmt:message key="mobile.denied.title" var="deniedTitle"/>
        <fmt:message key="mobile.denied.msgMismatch" var="deniedMessage"/>
    </c:otherwise>
</c:choose>
<!doctype html>
<html lang="${carlos:forHtmlAttribute(pageLocale.language)}">
<head>
    <meta charset="utf-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <title><carlos:encode value="${deniedTitle}"/></title>
</head>
<body>
<main>
    <h1><carlos:encode value="${deniedTitle}"/></h1>
    <p><carlos:encode value="${deniedMessage}"/></p>
    <a id="return-to-client" href="${carlos:forHtmlAttribute(mobileDeniedReturn)}" rel="noreferrer"><fmt:message key="mobile.denied.linkReturn"/></a>
</main>
<script>
    // Complete the denial from this page outside the staff form redirect chain.
    // The same registered link remains usable when scripting is disabled.
    window.location.replace(document.getElementById("return-to-client").href);
</script>
</body>
</html>
