<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
    SPDX-License-Identifier: AGPL-3.0-or-later

    The answer of admin/ProviderAddARecord after a provider was added, and to a repeat
    of the form that added this provider (a double click, a second click during a slow
    save, or a reload of the result). The repeat writes nothing, and the browser keeps
    whichever answer arrives last, so both are the same page. It echoes no request data.

    @since 2026-12-25
--%><%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="admin.provideraddrecord.title"/></title>
    <carlos:stylesheet href="/web.css"/>
    <carlos:stylesheet href="/css/admin/providerRecords.css"/>
</head>
<body>
<div class="provider-record-page">
    <table class="provider-record-banner" role="presentation">
        <tr>
            <th><fmt:message key="admin.provideraddrecord.description"/></th>
        </tr>
    </table>
    <h1><fmt:message key="admin.provideraddrecord.msgAdditionSuccess"/></h1>
</div>
</body>
</html>
