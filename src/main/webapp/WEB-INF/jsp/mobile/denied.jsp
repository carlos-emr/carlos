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
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<!doctype html>
<html lang="${pageContext.request.locale.language}">
<head>
    <meta charset="utf-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <meta http-equiv="refresh" content="0;url=${carlos:forHtmlAttribute(mobileDeniedReturn)}">
    <title><fmt:message key="mobile.denied.title"/></title>
</head>
<body>
<main>
    <h1><fmt:message key="mobile.denied.title"/></h1>
    <p><fmt:message key="mobile.denied.msgMismatch"/></p>
    <a href="${carlos:forHtmlAttribute(mobileDeniedReturn)}" rel="noreferrer"><fmt:message key="mobile.denied.linkReturn"/></a>
</main>
</body>
</html>
