<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
    This software is published under the GPL GNU General Public License.

    The answer of BillingCorrectionController to a correction that is refused:
    the page a biller reads when BillingCorrectionService refused a bill
    correction (BillingCorrectionRefusedException) for a reason they can act
    on, for example a settle that would leave more paid than the corrected
    total. The controller has already set HTTP 409 and Cache-Control: no-store,
    and the service's transaction rolled the whole correction back: nothing in
    the submission was saved.

    Request attributes (set by BillingCorrectionController):
      correctionRefusalKey       bundle key of the reason
                                 (billing.billingCorrection.refused.*)
      correctionRefusalArgument  the reason's {0}: a service code, or null.
                                 Never a patient value; shown encoded.
      correctionBillingNo        the bill number, for the link that reopens
                                 the bill

    The Reopen link keeps the admin correction view when the form was posted
    from it (adminSubmit). No other request data is printed.

    @since 2026-12-10
--%><%@ page contentType="text/html;charset=UTF-8" pageEncoding="UTF-8" %>

<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.request.locale.language}">
<head>
    <meta charset="UTF-8">
    <link rel="icon" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/images/favicon.ico"/>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <title><fmt:message key="billing.billingCorrection.refused.title"/></title>
</head>
<body class="p-4">
<h1 class="h4"><fmt:message key="billing.billingCorrection.refused.title"/></h1>
<%-- The reason keys go through MessageFormat (a fmt:param is always given), so their
     translations write an apostrophe as U+2019. Exporting var and encoding with
     carlos:encode escapes both the message template and the argument once (null-safe). --%>
<fmt:message key="${correctionRefusalKey}" var="refusedMsg"><fmt:param value="${empty correctionRefusalArgument ? '' : correctionRefusalArgument}"/></fmt:message>
<div class="alert alert-warning" role="alert" id="billing-correction-refused"><carlos:encode value="${refusedMsg}"/></div>
<button type="button" class="btn btn-secondary" data-on-click="go-back">
    <fmt:message key="billing.billingCorrection.refused.back"/>
</button>
<a class="btn btn-primary" id="billing-correction-reopen"
   href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/ON/BillingONCorrection?billing_no=${carlos:forUriComponent(correctionBillingNo)}<c:if test="${not empty param.adminSubmit}">&amp;admin</c:if>">
    <fmt:message key="billing.billingCorrection.refused.reopen"/>
</a>
</body>
</html>
