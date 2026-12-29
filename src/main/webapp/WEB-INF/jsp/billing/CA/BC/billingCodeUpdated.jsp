<%--
    SPDX-FileCopyrightText: 2026 CARLOS Contributors
    SPDX-License-Identifier: AGPL-3.0-or-later

    The answer after the description of a code was changed in a list: leads back to the list, which shows the new text.

    @since 2026-12-29
--%>
<%@ page contentType="text/html; charset=UTF-8" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
<head>
    <link rel="icon" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/images/favicon.ico"/>
    <title><fmt:message key="billing.bc.title"/></title>
</head>
<body>
<p><fmt:message key="billing.bc.codeList.msgSaved"/></p>
<script>history.back();</script>
</body>
</html>
