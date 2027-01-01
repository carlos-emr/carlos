<%--
    Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
    This software is published under the GPL GNU General Public License.

    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.
    SPDX-License-Identifier: GPL-3.0-or-later
--%>
<%--
    billingCorrectionSubmit.jsp (view) - BC billing correction result page.
    Displayed after BcCorrectionController completes the correction.
    @since 2026
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title>Billing Correction</title>
    <carlos:stylesheet href="/css/billing/CA/BC/billingCorrection.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
</head>
<body>
<table border="0" cellspacing="0" cellpadding="0" width="100%">
    <tr class="${not empty correctionError ? 'bc-correction-header-error' : 'bc-correction-header-ok'}">
        <th align="center" nowrap="nowrap"><font face="Helvetica" color="#FFFFFF">
            <c:choose>
                <c:when test="${not empty correctionError}">Billing Correction Failed</c:when>
                <c:otherwise>Billing Correction Successfully Done</c:otherwise>
            </c:choose>
        </font></th>
    </tr>
</table>
<%-- Why nothing was saved (issue #7114); fixed text, never invoice content. --%>
<c:choose>
    <c:when test="${not empty correctionStale}">
        <p>The invoice was changed after this correction was started, for example by a correction submitted
            from another window. Nothing was saved. Open the invoice again to see its current state and redo the correction.</p>
    </c:when>
    <c:when test="${not empty correctionExpired}">
        <p>This correction is no longer open: it was already submitted, or too many other corrections were started
            since. Nothing was saved by this request. Open the invoice again to check it.</p>
    </c:when>
</c:choose>

<form action="${pageContext.request.contextPath}/billing/CA/BC/ViewBillingCorrection">
    <input type="hidden" name="billing_no" value="">
    <c:if test="${empty correctionError}">
        <input type="submit" value="Correct Another One" name="submit">
    </c:if>
    <input type="button"
           value="${not empty correctionError ? 'Close this window' : 'Successful - Close this window'}"
           data-on-click="close-window">
</form>
</body>
</html>
