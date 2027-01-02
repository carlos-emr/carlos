<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.

    This software is published under the GPL GNU General Public License.
    SPDX-License-Identifier: GPL-3.0-or-later

--%>
<%--
    Purpose: Say that a saved eForm could not be prepared for faxing and that no fax was sent.
        The eForm viewer cannot show this: preparing a fax is a POST, and the viewer takes only GET.
    Features: Localized message, retry of the same preparation, close.
    Parameters: errorMessage (String) request attribute containing the localized failure message.
    Access control: Reached only through FaxController.prepare, which requires the _fax read privilege.
    @since 2026-12-25
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.toLanguageTag())}">
<head>
    <meta charset="UTF-8">
    <title><fmt:message key="fax.eformError.title"/></title>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:stylesheet href="/css/fax/eformFaxError.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/fax/eformFaxError.js" defer="defer"/>
</head>
<body>
<div class="card fax-error-card">
    <div class="card-header bg-warning-subtle">
        <h1 class="h5 mb-0"><fmt:message key="fax.eformError.title"/></h1>
    </div>
    <div class="card-body">
        <p id="eformFaxErrorMessage" role="alert">${carlos:forHtmlContent(requestScope.errorMessage)}</p>
        <p><fmt:message key="fax.eformError.saved"/></p>
        <button id="retryEformFax" type="button" class="btn btn-primary" data-on-click="fax-error.retry">
            <fmt:message key="fax.eformError.retry"/>
        </button>
        <button type="button" class="btn btn-secondary" data-on-click="close-window">
            <fmt:message key="global.btnClose"/>
        </button>
    </div>
</div>
</body>
</html>
