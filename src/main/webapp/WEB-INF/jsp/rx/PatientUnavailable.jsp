<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
    SPDX-License-Identifier: AGPL-3.0-or-later
    CARLOS EMR Project https://github.com/carlos-emr/carlos
--%>
<%@ page contentType="text/html; charset=UTF-8" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<fmt:setBundle basename="oscarResources"/>
<!DOCTYPE html>
<html lang="<c:out value="${pageContext.request.locale.language}"/>">
<head>
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <title><fmt:message key="SearchDrug.patientUnavailable"/></title>
    <link rel="stylesheet" href="<c:out value='${pageContext.request.contextPath}'/>/library/bootstrap/5.3.8/css/bootstrap.min.css">
</head>
<body>
<main class="container py-5" id="rx-patient-unavailable">
    <h1 class="h4"><fmt:message key="SearchDrug.patientUnavailable"/></h1>
    <p><fmt:message key="SearchDrug.selectPatient"/></p>
    <a class="btn btn-primary" href="<c:out value='${pageContext.request.contextPath}'/>/demographic/ViewSearch">
        <fmt:message key="demographic.search.msgSearchPatient"/>
    </a>
</main>
</body>
</html>
