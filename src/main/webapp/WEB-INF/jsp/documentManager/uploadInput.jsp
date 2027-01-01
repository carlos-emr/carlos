<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
    This software is published under the GPL GNU General Public License.

    What documentManager/addDocument, updateDocument, and UploadInboxDocument answer when
    the upload itself is refused (an empty file, more than 50 MB, a body that cannot be
    read) and nothing was stored. Two kinds of client need different answers:

      - the legacy inbox uploader (UploadInboxDocument, raw XHR via noswfupload.js):
        that client treats any 2xx as success, so a 200 would silently report a REJECTED
        upload as uploaded. It reads the oscar_error* headers on >= 400, so answer with
        sendError.
      - every browser form (eDocs add, Add Link, edit): show the refusal below.

    Do not show documentReport.jsp instead, as a refused Add does: that page is
    built from fields of the form (function, functionid, doctype). They are gone
    if the body could not be read, and the page is blank.
--%><%@ page contentType="text/html;charset=UTF-8" session="false"
%><%@ page import="java.util.Collection" %><%@ page import="io.github.carlos_emr.carlos.utility.LocaleUtils"
%><%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %><%
    Collection<String> uploadErrors = (Collection<String>) request.getAttribute("actionErrors");
    String message = (uploadErrors == null || uploadErrors.isEmpty())
            ? LocaleUtils.getBundle().getString("dms.error.uploadError")
            : String.join(" ", uploadErrors);

    String originalUri = (String) request.getAttribute(jakarta.servlet.RequestDispatcher.FORWARD_REQUEST_URI);
    if (originalUri != null && originalUri.endsWith("/documentManager/UploadInboxDocument")) {
        // Servlet headers are ISO-8859-1, so a localized message with non-Latin-1 characters
        // would reach the browser mangled. Percent-encode UTF-8 text and strip the fallback
        // header to printable ASCII so CR/LF cannot inject headers.
        response.setHeader("oscar_error_utf8", io.github.carlos_emr.carlos.utility.SafeEncode.forUriComponent(message));
        response.setHeader("oscar_error", message.replaceAll("[^\\x20-\\x7E]", "?"));
        response.sendError(jakarta.servlet.http.HttpServletResponse.SC_BAD_REQUEST, message);
        return;
    }
%><fmt:setBundle basename="oscarResources"/><!DOCTYPE html>
<html lang="${pageContext.request.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <link rel="stylesheet" href="${pageContext.request.contextPath}/library/bootstrap/5.3.8/css/bootstrap.min.css">
    <title><fmt:message key="global.error"/></title>
</head>
<body class="p-4">
<div class="alert alert-danger" role="alert">
    <h5 class="alert-heading"><fmt:message key="dms.error.uploadError"/></h5>
    <%-- The message can hold the submitted file name, so encode it. --%>
    <p class="mb-0"><%= io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlContent(message) %></p>
</div>
<button type="button" class="btn btn-secondary" onclick="history.back();">
    <fmt:message key="global.btnBack"/>
</button>
</body>
</html>
