<%--
    SPDX-FileCopyrightText: 2026 CARLOS Contributors
    SPDX-License-Identifier: AGPL-3.0-or-later
--%>
<%-- Close the cancelled email window. --%>
<%@ page contentType="text/html; charset=UTF-8" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.response.locale.toLanguageTag())}">
<head>
    <meta charset="UTF-8">
    <title><fmt:message key="email.compose.title"/></title>
    <script>window.close();</script>
</head>
<body>
    <button type="button" onclick="window.close()">
        <fmt:message key="global.btnClose"/>
    </button>
</body>
</html>
