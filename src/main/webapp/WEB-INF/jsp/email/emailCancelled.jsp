<%--
    SPDX-FileCopyrightText: 2026 CARLOS Contributors
    SPDX-License-Identifier: AGPL-3.0-or-later
--%>
<%-- Close the cancelled email window. --%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.response.locale.toLanguageTag())}">
<head>
    <meta charset="UTF-8">
    <title><fmt:message key="email.compose.title"/></title>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/email/emailCancelled.js" defer="defer"/>
</head>
<body data-start="email.cancelled">
    <button type="button" data-on-click="close-window">
        <fmt:message key="global.btnClose"/>
    </button>
</body>
</html>
