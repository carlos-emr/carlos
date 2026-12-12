<%-- SPDX-License-Identifier: GPL-2.0-or-later --%>
<%@ page contentType="text/html; charset=UTF-8" session="false" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<!doctype html>
<html lang="en">
<head>
    <meta charset="utf-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <title>Approve CARLOS Mobile access</title>
    <link rel="stylesheet" href="<c:url value='/library/bootstrap/5.3.8/css/bootstrap.min.css'/>">
</head>
<body>
<main class="container py-5">
    <h1>Approve CARLOS Mobile access</h1>
    <p>Allow <strong><c:out value="${mobileClient}"/></strong> to access CARLOS as
        <c:out value="${mobileProvider}"/> at <c:out value="${mobileFacility}"/>?</p>
    <p>Read permissions for up to 15 minutes</p>
    <ul>
        <c:forEach items="${mobileScopes}" var="scope"><li><c:out value="${scope}"/></li></c:forEach>
    </ul>
    <form method="post" action="<c:url value='/oauth2/consent'/>">
        <%@ include file="csrf.jspf" %>
        <input type="hidden" name="request" value="<c:out value='${mobileRequest}'/>">
        <button class="btn btn-outline-secondary" name="decision" value="deny">Deny</button>
        <button class="btn btn-primary" name="decision" value="approve">Approve</button>
    </form>
</main>
</body>
</html>
