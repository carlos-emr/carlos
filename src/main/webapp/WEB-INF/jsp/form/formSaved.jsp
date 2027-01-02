<%-- Copyright (c) 2026 CARLOS Contributors. GPL-3.0-or-later.
     Successful form Save redirect: refresh the owning patient's panels without
     closing this form or disturbing the encounter draft, then redisplay the saved
     record. The controller of /form/forwardname checks the form and supplies
     savedFormUrl; it deliberately omits saved=true to prevent a redirect loop.
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <meta charset="UTF-8"/>
    <title>CARLOS - Saved form</title>
    <carlos:script src="/form/form-completion.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/form/carlosFormSaved.js" defer="defer"/>
</head>
<body data-start="form.saved" data-demographic-no="${carlos:forHtmlAttribute(requestScope.savedDemographicNo)}" data-saved-form-url="${carlos:forHtmlAttribute(requestScope.savedFormUrl)}">
<noscript><a href="${carlos:forHtmlAttribute(requestScope.savedFormUrl)}">Return to the saved form</a></noscript>
</body>
</html>
