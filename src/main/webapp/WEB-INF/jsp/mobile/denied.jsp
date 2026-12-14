<%--
  SPDX-License-Identifier: GPL-2.0-or-later
  Copyright (C) 2026 CARLOS Contributors
--%>
<%--
  Explain a denied mobile authorization after a login or facility mismatch.
  Return the clinician to the registered application with the denial response.
  MobileStaff supplies mobileDeniedReturn, the validated callback URL as request attributes.
  @since 2026.08
--%>
<%@ page contentType="text/html; charset=UTF-8" session="false" %>
<%@ page import="io.github.carlos_emr.carlos.utility.LocaleUtils" %>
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
    <title><fmt:message key="mobile.denied.title"/></title>
</head>
<body>
<main>
    <h1><fmt:message key="mobile.denied.title"/></h1>
    <p><fmt:message key="mobile.denied.msgMismatch"/></p>
    <a id="return-to-client" href="${carlos:forHtmlAttribute(mobileDeniedReturn)}" rel="noreferrer"><fmt:message key="mobile.denied.linkReturn"/></a>
</main>
<script>
    // Complete the denial from this page outside the staff form redirect chain.
    // The same registered link remains usable when scripting is disabled.
    window.location.replace(document.getElementById("return-to-client").href);
</script>
</body>
</html>
