<%-- Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later. --%>
<%@ page contentType="text/html; charset=UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<!doctype html>
<html lang="${pageContext.request.locale.language}"><head><title><fmt:message key="global.error"/></title></head>
<body>
<ul role="alert">
    <c:forEach items="${phoneFormMessages}" var="message">
        <li><carlos:encode value="${message}" context="html"/></li>
    </c:forEach>
</ul>
<button type="button" onclick="history.back()"><fmt:message key="global.btnBack"/></button>
</body></html>
