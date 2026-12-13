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
        <label class="col-md-4">Login ID <input class="form-control" name="login" required></label>
        <label class="col-md-4">Provider number <input class="form-control" name="provider" required></label>
        <label class="col-md-4">Facility ID <input class="form-control" name="facility" required></label>
        <label>SHA-256 public key thumbprint (43 unpadded base64url characters)
            <input class="form-control" name="key" required pattern="[A-Za-z0-9_\-]{43}"
                   title="Enter exactly 43 unpadded base64url characters. Do not paste a hexadecimal digest.">
        </label>
        <label><input type="checkbox" name="verified" value="verified" required> I verified this key</label>
        <div><button class="btn btn-primary" name="operation" value="enrol">Enrol</button></div>
    </form>
    <h2>Device assignments and grants</h2>
    <c:forEach items="${mobileRows}" var="row">
        <section class="border-bottom py-3">
            <p>Login <carlos:encode value="${row.login}"/> / provider <carlos:encode value="${row.provider}"/> /
                facility <carlos:encode value="${row.facility}"/> / <carlos:encode value="${row.status}"/> / expiry
                <carlos:encode value="${row.expires}"/></p>
            <code><carlos:encode value="${row.key}"/></code>
            <form method="post">
                <input type="hidden" name="ref" value="${carlos:forHtmlAttribute(row.assignment)}">
                <button class="btn btn-outline-danger my-2" name="operation" value="device">Revoke device
                    <span class="visually-hidden"><carlos:encode value="${row.deviceReference}"/>
                        for login <carlos:encode value="${row.login}"/> at facility <carlos:encode value="${row.facility}"/>
                        <c:if test="${not empty row.grant}">including grant <carlos:encode value="${row.reference}"/></c:if>
                    </span>
                </button>
            </form>
            <c:if test="${not empty row.grant}">
                <form method="post">
                    <input type="hidden" name="ref" value="${carlos:forHtmlAttribute(row.grant)}">
                    <p>Grant <code><carlos:encode value="${row.reference}"/></code>
                        issued <carlos:encode value="${row.issued}"/> /
                        expires <carlos:encode value="${row.grantExpiry}"/></p>
                    <p>Scopes <carlos:encode value="${row.scopes}"/></p>
                    <button class="btn btn-outline-danger" name="operation" value="grant">Revoke grant
                        <span class="visually-hidden"><carlos:encode value="${row.reference}"/></span>
                    </button>
                </form>
            </c:if>
        </section>
    </c:forEach>
    <h2 class="mt-5">Disable carlos-mobileapp</h2>
    <p>This removes every assignment and grant for the client.</p>
    <form method="post">
        <button class="btn btn-danger" name="operation" value="client">Revoke client</button>
    </form>
</main>
</body>
</html>
