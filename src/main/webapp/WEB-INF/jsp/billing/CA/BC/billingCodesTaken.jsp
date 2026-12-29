<%--
    SPDX-FileCopyrightText: 2026 CARLOS Contributors
    SPDX-License-Identifier: AGPL-3.0-or-later

    Writes the codes taken from a list into the page that opened it, and closes the list. The values are those of
    BillingCodeSearchController: the name of the form, and its fields with their codes.

    @since 2026-12-29
--%>
<%@ page contentType="text/html; charset=UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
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
<c:choose>
    <c:when test="${empty fields}">
        <p><fmt:message key="billing.bc.codeList.msgNoneSelected"/></p>
        <button type="button" onclick="history.back();"><fmt:message key="global.btnBack"/></button>
    </c:when>
    <c:otherwise>
        <script>
            const form = window.opener.document.forms["<carlos:encode value='${form}' context='javaScriptBlock'/>"];
            <c:forEach items="${fields}" var="field">
            form.elements["<carlos:encode value='${field.key}' context='javaScriptBlock'/>"].value = "<carlos:encode value='${field.value}' context='javaScriptBlock'/>";
            </c:forEach>
            window.close();
        </script>
    </c:otherwise>
</c:choose>
</body>
</html>
