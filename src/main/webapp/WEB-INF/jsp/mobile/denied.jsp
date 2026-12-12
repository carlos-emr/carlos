<%-- SPDX-License-Identifier: GPL-2.0-or-later --%>
<%@ page contentType="text/html; charset=UTF-8" session="false" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<!doctype html>
<html>
<head>
    <meta charset="utf-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <meta http-equiv="refresh" content="0;url=${carlos:forHtmlAttribute(mobileDeniedReturn)}">
    <title>CARLOS Mobile access denied</title>
</head>
<body>
<main>
    <h1>CARLOS Mobile access denied</h1>
    <p>The signed-in account or facility does not match the approved device.</p>
    <a href="${carlos:forHtmlAttribute(mobileDeniedReturn)}" rel="noreferrer">Return to the app</a>
</main>
</body>
</html>
