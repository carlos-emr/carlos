<%--
    Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
    This software is published under the GPL GNU General Public License.

    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.
--%>
<%--
    billingCannotDelete.jsp (view) - BC billing cannot-delete response.
    Rendered by BcClaimUnbillController when
    the billing record, or one of its Teleplan lines, was already sent to MSP or paid
    (BcClaimStatus), when a line still carries a payment received on it (paymentRecorded),
    and, without the cannotDelete attribute, when there was nothing to delete.
    @since 2026
--%>
<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <carlos:script src="/js/global.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
</head>
<body>
<center>
    <table border="0" cellspacing="0" cellpadding="0" width="90%">
        <tr bgcolor="#486ebd">
            <th align="CENTER"><font face="Helvetica" color="#FFFFFF">DELETE A BILLING RECORD</font></th>
        </tr>
    </table>
    <p>
    <h1><c:choose>
        <c:when test="${not empty paymentRecorded}">Sorry, cannot delete a bill that has a payment recorded on it.</c:when>
        <c:when test="${not empty cannotDelete}">Sorry, cannot delete billed items.</c:when>
        <c:otherwise>Unable to delete billing record.</c:otherwise>
    </c:choose></h1>

    <form><input type="button" value="Back to previous page" data-on-click="close-window"></form>
</center>
</body>
</html>
