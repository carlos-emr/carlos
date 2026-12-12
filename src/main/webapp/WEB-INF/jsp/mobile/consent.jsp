<%-- SPDX-License-Identifier: GPL-2.0-or-later --%>
<%@ page contentType="text/html; charset=UTF-8" session="false" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<!doctype html>
<html>
<head>
    <meta charset="utf-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <title>Approve CARLOS Mobile access</title>
    <link rel="stylesheet" href="<c:url value='/library/bootstrap/5.3.8/css/bootstrap.min.css'/>">
</head>
<body>
<main class="container py-5">
    <h1>Approve CARLOS Mobile access</h1>
    <p>Allow <strong><carlos:encode value="${mobileClient}"/></strong> to access CARLOS as
        <carlos:encode value="${mobileProvider}"/> at <carlos:encode value="${mobileFacility}"/>?</p>
    <p>Read permissions for up to 15 minutes</p>
    <ul>
        <c:forEach items="${mobileScopes}" var="scope"><li><carlos:encode value="${scope}"/></li></c:forEach>
    </ul>
    <form method="post" action="<c:url value='/oauth2/consent'/>">
        <input type="hidden" name="request" value="${carlos:forHtmlAttribute(mobileRequest)}">
        <button class="btn btn-outline-secondary" name="decision" value="deny">Deny</button>
        <button class="btn btn-primary" name="decision" value="approve">Approve</button>
    </form>
</main>
</body>
</html>
