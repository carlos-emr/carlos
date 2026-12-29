<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.

    This software is published under the GPL GNU General Public License.

--%>
<%--
    Purpose: Say that a saved eForm could not be prepared for faxing and that no fax was sent.
        The eForm viewer cannot show this: preparing a fax is a POST, and the viewer takes only GET.
    Features: Localized message, retry of the same preparation, close.
    Parameters: errorMessage (String) request attribute containing the localized failure message.
    Access control: Reached only through FaxController.prepareFax, which requires the _fax read privilege.
    @since 2026-12-25
--%>
<%@ page contentType="text/html; charset=UTF-8" %>
<%@ page import="io.github.carlos_emr.carlos.utility.LocaleUtils" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<% pageContext.setAttribute("faxLocale", LocaleUtils.resolveBundleLocale(request)); %>
<fmt:setLocale value="${faxLocale}"/>
<fmt:setBundle basename="oscarResources"/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(faxLocale.toLanguageTag())}">
<head>
    <meta charset="UTF-8">
    <title><fmt:message key="fax.eformError.title"/></title>
    <link rel="stylesheet" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/library/bootstrap/5.3.8/css/bootstrap.min.css">
    <style>
        body { padding: 2rem; }
        .fax-error-card { max-width: 640px; margin: 0 auto; }
    </style>
</head>
<body>
<div class="card fax-error-card">
    <div class="card-header bg-warning-subtle">
        <h1 class="h5 mb-0"><fmt:message key="fax.eformError.title"/></h1>
    </div>
    <div class="card-body">
        <p id="eformFaxErrorMessage" role="alert">${carlos:forHtmlContent(requestScope.errorMessage)}</p>
        <p><fmt:message key="fax.eformError.saved"/></p>
        <button id="retryEformFax" type="button" class="btn btn-primary" onclick="window.location.reload()">
            <fmt:message key="fax.eformError.retry"/>
        </button>
        <button type="button" class="btn btn-secondary" onclick="window.close()">
            <fmt:message key="global.btnClose"/>
        </button>
    </div>
</div>
</body>
</html>
