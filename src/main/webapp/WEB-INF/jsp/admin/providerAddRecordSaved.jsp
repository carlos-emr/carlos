<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
    SPDX-License-Identifier: AGPL-3.0-or-later

    "providerSaved" result of admin/ProviderAddARecord, the answer to a repeat of an
    Add a Provider Record form that already added its provider (a double click, a
    second click during a slow save, or a reload of the result). The repeat wrote
    nothing. The browser keeps whichever answer arrives last, often this one, so it
    shows what provideraddarecord.jsp showed for the first post. It echoes no request
    data.

    @since 2026-12-25
--%><%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<!DOCTYPE html>
<html lang="${pageContext.request.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="admin.provideraddrecord.title"/></title>
    <link rel="stylesheet" href="${pageContext.request.contextPath}/web.css">
</head>
<body>
<div style="text-align: center">
    <table border="0" cellspacing="0" cellpadding="0" width="100%">
        <tr bgcolor="#486ebd">
            <th><span style="font-family: Helvetica; color: #FFFFFF">
                <fmt:message key="admin.provideraddrecord.description"/>
            </span></th>
        </tr>
    </table>
    <h1><fmt:message key="admin.provideraddrecord.msgAdditionSuccess"/></h1>
</div>
</body>
</html>
