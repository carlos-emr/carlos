<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
    This software is published under the GPL GNU General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU General Public License
    as published by the Free Software Foundation; either version 3
    of the License, or (at your option) any later version.

    CARLOS EMR Project
    https://github.com/carlos-emr/carlos
--%>
<%--
    faxNotAvailable.jsp
    Shown when a document cannot be faxed (no fax accounts, wrong content type, missing file, etc.).
    The "message" request attribute carries the human-readable reason set by FaxDocumentController.

    @since 2026-06
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <meta charset="UTF-8"/>
    <title><fmt:message key="faxNotAvailable.title"/></title>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <c:if test="${requestScope.documentCapacityBusy}">
        <carlos:script src="/js/annotationCapacityWait.js" defer="defer"/>
    </c:if>
</head>
<body class="p-4">
<c:choose>
<c:when test="${requestScope.documentCapacityBusy}">
<div class="alert alert-info" role="status">
    <p><fmt:message key="faxAnnotateViewer.status.documentServerBusy"/></p>
    <button type="button" class="btn btn-secondary btn-sm" data-on-click="close-window"><fmt:message key="faxNotAvailable.close"/></button>
</div>
</c:when>
<c:otherwise>
<div class="alert alert-warning" role="alert">
    <h5 class="alert-heading"><fmt:message key="faxNotAvailable.heading"/></h5>
    <p class="mb-2"><carlos:encode value="${requestScope.message}" context="html"/></p>
    <hr/>
    <button type="button" class="btn btn-secondary btn-sm" data-on-click="close-window"><fmt:message key="faxNotAvailable.close"/></button>
</div>
</c:otherwise>
</c:choose>
</body>
</html>
