<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.

    This software is published under the GPL GNU General Public License.
    SPDX-License-Identifier: GPL-3.0-or-later

--%>
<%--
    The files of an eForm email could not be prepared (#4477). The eForm is saved and the draft is back,
    so loading this window again tries once more. Stays independent of the eForm viewer.

    Model: errorMessage, the localized message; composeLocale (optional Locale from EmailComposeController).
    @since 2026-11-04
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<c:if test="${not empty requestScope.composeLocale}">
    <fmt:setLocale value="${requestScope.composeLocale}"/>
</c:if>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(not empty requestScope.composeLocale ? requestScope.composeLocale.toLanguageTag() : pageContext.request.locale.toLanguageTag())}">
<head>
    <meta charset="UTF-8">
    <title><fmt:message key="email.compose.error.title"/></title>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:stylesheet href="/css/email/emailComposeError.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/email/emailComposeError.js" defer="defer"/>
</head>
<body>
<div class="card email-error-card">
    <div class="card-header bg-warning-subtle">
        <h1 class="h5 mb-0"><fmt:message key="email.compose.error.title"/></h1>
    </div>
    <div class="card-body">
        <p id="emailComposeErrorMessage" role="alert">${carlos:forHtmlContent(requestScope.errorMessage)}</p>
        <p><fmt:message key="email.compose.error.saved"/></p>
        <button id="retryEmailCompose" type="button" class="btn btn-primary" data-on-click="email-error.retry">
            <fmt:message key="email.compose.error.retry"/>
        </button>
        <button type="button" class="btn btn-secondary" data-on-click="close-window">
            <fmt:message key="global.btnClose"/>
        </button>
    </div>
</div>
</body>
</html>
