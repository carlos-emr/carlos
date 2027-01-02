<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.

    This software is published under the GPL GNU General Public License.
    CARLOS EMR Project
    https://github.com/carlos-emr/carlos
--%>

<%--
/**
 * Form XML Import Confirmation
 *
 * Confirmation page shown after a successful form/eForm XML archive import
 * (see FrmXmlUploadController). Informs the admin that the import completed and
 * automatically returns them to Administration after a short delay.
 *
 * Main Features:
 * - Success message with a manual "Return to Administration now" link
 * - Client-side redirect to /administration after 3 seconds (setTimeout, not
 *   a meta refresh, so the delay is not silently forced on assistive tech)
 *
 * Request Attributes: none; /form/xmlUpload answers with this page after an
 * import without errors.
 *
 * @since 2026-08-05
 */
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <meta charset="UTF-8">
    <title><fmt:message key="form.xmlUploadSuccess.title"/></title>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/form/carlosFormXmlUploadSuccess.js" defer="defer"/>
</head>
<body class="bg-body-tertiary" data-start="form.xmlUploadSuccess" data-redirect-url="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/administration">
    <main class="container py-5">
        <div class="alert alert-success">
            <h1 class="h3"><fmt:message key="form.xmlUploadSuccess.heading"/></h1>
            <output class="d-block"><fmt:message key="form.xmlUploadSuccess.message"/></output>
            <a class="btn btn-primary" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/administration"><fmt:message key="form.xmlUploadSuccess.returnLink"/></a>
        </div>
    </main>
</body>
</html>
