<%-- SPDX-License-Identifier: GPL-2.0-or-later --%>
<%@ page contentType="text/html; charset=UTF-8" session="false" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<!doctype html>
<html lang="en">
<head>
    <meta charset="utf-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <title>CARLOS Mobile administration</title>
    <link rel="stylesheet" href="<c:url value='/library/bootstrap/5.3.8/css/bootstrap.min.css'/>">
</head>
<body>
<main class="container py-4">
    <h1>CARLOS Mobile</h1>
    <h2>Enrol a device</h2>
    <p>Verify the clinician and compare the device thumbprint in person.
        The assignment expires after 90 days. Enrolling enables the registered public client.</p>
    <form method="post" class="row g-3 mb-5">
        <%@ include file="csrf.jspf" %>
        <label class="col-md-4">Login ID <input class="form-control" name="login" required></label>
        <label class="col-md-4">Provider number <input class="form-control" name="provider" required></label>
        <label class="col-md-4">Facility ID <input class="form-control" name="facility" required></label>
        <label>SHA-256 public key thumbprint <input class="form-control" name="key" required maxlength="43"></label>
        <label><input type="checkbox" name="verified" value="verified" required> I verified this key</label>
        <div><button class="btn btn-primary" name="operation" value="enrol">Enrol</button></div>
    </form>
    <h2>Device assignments and grants</h2>
    <c:forEach items="${mobileRows}" var="row">
        <section class="border-bottom py-3">
            <p>Login <c:out value="${row.login}"/> / provider <c:out value="${row.provider}"/> /
                facility <c:out value="${row.facility}"/> / <c:out value="${row.status}"/> until
                <c:out value="${row.expires}"/></p>
            <code><c:out value="${row.key}"/></code>
            <form method="post">
                <%@ include file="csrf.jspf" %>
                <input type="hidden" name="ref" value="<c:out value='${row.key}'/>">
                <button class="btn btn-outline-danger my-2" name="operation" value="device">Revoke device</button>
            </form>
            <c:if test="${not empty row.grant}">
                <form method="post">
                    <%@ include file="csrf.jspf" %>
                    <input type="hidden" name="ref" value="<c:out value='${row.grant}'/>">
                    Grant expires <c:out value="${row.grantExpiry}"/>
                    <button class="btn btn-outline-danger" name="operation" value="grant">Revoke grant</button>
                </form>
            </c:if>
        </section>
    </c:forEach>
    <h2 class="mt-5">Disable carlos-mobileapp</h2>
    <p>This removes every assignment and grant for the client.</p>
    <form method="post">
        <%@ include file="csrf.jspf" %>
        <button class="btn btn-danger" name="operation" value="client">Revoke client</button>
    </form>
</main>
</body>
</html>
