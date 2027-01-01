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
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" session="false" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <meta charset="UTF-8"/>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <title><fmt:message key="global.error"/></title>
</head>
<body class="p-4">
<div class="alert alert-danger" role="alert">
    <h5 class="alert-heading"><fmt:message key="dms.error.uploadError"/></h5>
    <%-- The message can hold the submitted file name, so encode it. --%>
    <c:choose>
        <c:when test="${not empty requestScope.actionErrors}">
            <p class="mb-0"><c:forEach items="${requestScope.actionErrors}" var="uploadError" varStatus="status"><c:if test="${not status.first}"> </c:if><carlos:encode value="${uploadError}"/></c:forEach></p>
        </c:when>
        <c:otherwise>
            <p class="mb-0"><fmt:message key="dms.error.uploadError"/></p>
        </c:otherwise>
    </c:choose>
</div>
<button type="button" class="btn btn-secondary" data-on-click="go-back">
    <fmt:message key="global.btnBack"/>
</button>
</body>
</html>
