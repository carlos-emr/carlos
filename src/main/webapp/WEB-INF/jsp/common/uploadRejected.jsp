<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
    This software is published under the GPL GNU General Public License.

    What the user sees when a form with files was refused before its controller
    ran: an empty file, too much text, too many files or fields, more than 50 MB,
    or a body that did not arrive whole (app/mvc/upload).

    A controller that has no page of its own able to report this names this one
    as its "input" outcome, and the status is 200. For every other controller
    PageExceptionResolver shows it with status 400.

    The page of the finished upload would be worse: it is written for a request
    that was carried out, so it says nothing (its error blocks look for
    attributes only the controller sets) or, like uploadComplete.jsp, reports the
    refused upload as finished. This page cannot be mistaken for success.

    The messages can hold the name of the file, so they are encoded.
--%><%@ page contentType="text/html;charset=UTF-8" %>

<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>

<fmt:setBundle basename="oscarResources"/>
<%--
    The page sets no status of its own. An upload page that names it as its
    "input" outcome keeps the 200 on purpose: a person reads it, scripts that
    load it into a panel drop any other status, and the browser checks pin it.
    Routes whose client looks at the status use sendError in uploadInput.jsp.
--%>
<!DOCTYPE html>
<%-- lang is set from the request locale so a screen reader announces the
     localized message below in the right language. --%>
<html lang="${pageContext.request.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <link rel="stylesheet" href="${pageContext.request.contextPath}/library/bootstrap/5.3.8/css/bootstrap.min.css">
    <title><fmt:message key="global.error"/></title>
</head>
<body class="p-4">
<div class="alert alert-danger" role="alert">
    <h5 class="alert-heading"><fmt:message key="dms.error.uploadError"/></h5>
    <%
        java.util.Collection<String> uploadErrors =
                (java.util.Collection<String>) request.getAttribute("actionErrors");
        if (uploadErrors != null && !uploadErrors.isEmpty()) {
    %>
    <ul class="mb-0">
        <% for (String uploadError : uploadErrors) { %>
        <li><%= io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlContent(uploadError) %></li>
        <% } %>
    </ul>
    <% } else { %>
    <p class="mb-0"><fmt:message key="dms.addDocument.errorZeroSize"/></p>
    <% } %>
</div>
<button type="button" class="btn btn-secondary" onclick="history.back();">
    <fmt:message key="global.btnBack"/>
</button>
</body>
</html>
