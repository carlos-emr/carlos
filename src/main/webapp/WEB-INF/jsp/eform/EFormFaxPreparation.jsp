<%-- Copyright (c) 2026 CARLOS Contributors. GPL version 3 or later.
     Internal result of a CSRF-protected eForm save, never a GET staging endpoint.
     Do not replay the original form's clinical text or signature data to the fax route. --%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="https://owasp.org/www-project-csrfguard/Owasp.CsrfGuard.tld" prefix="csrf" %>
<carlos:scriptPolicy/>
<fmt:setBundle basename="oscarResources"/>
<!DOCTYPE html>
<html lang="${pageContext.request.locale.language}">
<head>
    <meta charset="UTF-8">
    <title><fmt:message key="fax.eformMissingContent.btnPreparingFax"/></title>
    <carlos:script src="/js/eform/eformFaxPreparation.js" defer="defer"/>
</head>
<body>
<c:if test="${not empty requestScope.preparedFaxTarget}">
    <form id="eform-fax-preparation" method="post"
          action="<carlos:encode value="${requestScope.preparedFaxTarget}" context="htmlAttribute"/>">
        <input type="hidden" name="<csrf:tokenname/>" value="<csrf:tokenvalue/>"/>
        <button type="submit"><fmt:message key="fax.eformMissingContent.btnPreparingFax"/></button>
    </form>
</c:if>
</body>
</html>
