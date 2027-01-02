<%-- Copyright (c) 2026 CARLOS Contributors. GPL-3.0-or-later. --%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="https://owasp.org/www-project-csrfguard/Owasp.CsrfGuard.tld" prefix="csrf" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!doctype html>
<html lang="${pageContext.request.locale.language}">
<head>
    <meta charset="UTF-8">
    <title><fmt:message key="global.error"/></title>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
</head>
<body>
<ul role="alert">
    <c:forEach items="${phoneFormMessages}" var="message">
        <li><carlos:encode value="${message}" context="html"/></li>
    </c:forEach>
</ul>
<c:choose>
    <c:when test="${not empty phoneRetryAction}">
        <%@ include file="/WEB-INF/jspf/carlos-phone-input.jspf" %>
        <form method="post" action="${carlos:forHtmlAttribute(pageContext.request.contextPath.concat(phoneRetryAction))}">
            <input type="hidden" name="<csrf:tokenname/>" value="<csrf:tokenvalue/>"/>
            <c:forEach items="${phoneRetryHidden}" var="field">
                <c:forEach items="${field.value}" var="value">
                    <input type="hidden" name="${carlos:forHtmlAttribute(field.key)}" value="${carlos:forHtmlAttribute(value)}"/>
                </c:forEach>
            </c:forEach>
            <c:forEach items="${phoneRetryValues}" var="field" varStatus="row">
                <p>
                    <label for="retryPhone${row.index}"><fmt:message key="${phoneRetryLabels[field.key]}"/></label>
                    <c:set var="faxField" value="${field.key eq 'xml_p_fax' or field.key eq 'appointmentCardFax.value' or field.key eq 'fax'}"/>
                    <input data-carlos-phone="${carlos:forHtmlAttribute(faxField ? 'fax' : 'phone')}"
                           type="tel" id="retryPhone${row.index}" name="${carlos:forHtmlAttribute(field.key)}"
                           value="${carlos:forHtmlAttribute(field.value)}"/>
                </p>
            </c:forEach>
            <c:if test="${phoneRetryProviderPassword}">
                <p>
                    <label for="retryProviderPassword"><fmt:message key="admin.provider.formSlpPassword"/></label>
                    <input type="password" id="retryProviderPassword" name="xml_p_slppassword" autocomplete="new-password" required/>
                </p>
            </c:if>
            <button type="submit"><fmt:message key="global.btnSave"/></button>
        </form>
    </c:when>
    <c:otherwise>
        <button type="button" data-on-click="go-back"><fmt:message key="global.btnBack"/></button>
    </c:otherwise>
</c:choose>
</body>
</html>
