<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
    This software is published under the GPL GNU General Public License.

    The page a clinician reads when an eForm asked CARLOS for something it
    could not give (EFormNotice).

    Request attributes (set by EFormNotice.describe):
      eformNoticeTitleKey    bundle key of the heading
      eformNoticeMessageKey  bundle key of the sentence saying what could not be done
      eformNoticeDetail      the form or file name that sentence is about, or null
      eformNoticeAdviceKey   bundle key of the sentence saying what to do next, or null
      noticeLocale           resolved Locale for text and html lang

    @since 2026-12-09
--%><%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<carlos:scriptPolicy/>
<c:if test="${not empty requestScope.noticeLocale}"><fmt:setLocale value="${requestScope.noticeLocale}"/></c:if>
<fmt:setBundle basename="oscarResources"/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(not empty requestScope.noticeLocale ? requestScope.noticeLocale.toLanguageTag() : pageContext.response.locale.toLanguageTag())}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/eform/eformNotice.js" defer="defer"/>
    <title><fmt:message key="${requestScope.eformNoticeTitleKey}"/></title>
</head>
<body class="p-4">
<div class="alert alert-warning" role="alert" id="eformNotice">
    <h5 class="alert-heading"><fmt:message key="${requestScope.eformNoticeTitleKey}"/></h5>
    <p id="eformNoticeMessage"><fmt:message key="${requestScope.eformNoticeMessageKey}"/></p>
    <c:if test="${not empty requestScope.eformNoticeDetail}">
        <p class="fw-bold" id="eformNoticeDetail"><carlos:encode value="${requestScope.eformNoticeDetail}"/></p>
    </c:if>
    <c:if test="${not empty requestScope.eformNoticeAdviceKey}">
        <p class="mb-0" id="eformNoticeAdvice"><fmt:message key="${requestScope.eformNoticeAdviceKey}"/></p>
    </c:if>
</div>
<button type="button" class="btn btn-secondary" id="eformNoticeClose" data-on-click="eform.closeNotice">
    <fmt:message key="global.btnClose"/>
</button>
</body>
</html>
