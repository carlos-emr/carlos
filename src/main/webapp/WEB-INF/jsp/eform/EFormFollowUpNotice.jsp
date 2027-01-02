<%-- Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
     SPDX-License-Identifier: AGPL-3.0-or-later

     Shown after an eForm save whose promised follow-up tickler was not created, when the next step is
     a fax or an email. Both leave the eForm page, so the warning must be read here, before they start.
     Internal result of the CSRF-protected save; it carries no clinical field of the form.

     @since 2026-12-24 --%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="https://owasp.org/www-project-csrfguard/Owasp.CsrfGuard.tld" prefix="csrf" %>
<carlos:scriptPolicy/>
<fmt:setBundle basename="oscarResources"/>
<!DOCTYPE html>
<html lang="<carlos:encode value="${pageContext.request.locale.language}" context="htmlAttribute"/>">
<head>
    <meta charset="UTF-8">
    <title><fmt:message key="eform.followUpTickler.title"/></title>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:stylesheet href="/css/eform/eformFollowUpNotice.css"/>
</head>
<body>
<main class="container py-4 eform-follow-up-main">
    <h1 class="h4"><fmt:message key="eform.followUpTickler.title"/></h1>
    <p class="alert alert-warning" role="alert"><carlos:encode value="${requestScope.warningMessage}"/></p>
    <c:choose>
        <c:when test="${not empty requestScope.preparedFaxTarget}">
            <form method="post" action="<carlos:encode value="${requestScope.preparedFaxTarget}" context="htmlAttribute"/>">
                <input type="hidden" name="<csrf:tokenname/>" value="<csrf:tokenvalue/>"/>
                <button type="submit" class="btn btn-primary"><fmt:message key="global.btnContinue"/></button>
            </form>
        </c:when>
        <c:when test="${not empty requestScope.preparedEmailTarget}">
            <a class="btn btn-primary" href="<carlos:encode value="${requestScope.preparedEmailTarget}" context="htmlAttribute"/>"><fmt:message key="global.btnContinue"/></a>
        </c:when>
    </c:choose>
</main>
</body>
</html>
