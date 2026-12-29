<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<%--
    Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
    This software is published under the GPL GNU General Public License.

    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.
--%>
<%--
    billingCorrectionSubmit.jsp (view) - BC billing correction result page.
    Displayed after BillingCorrectionSubmitController (BC) completes the correction.
    @since 2026
--%>
<!DOCTYPE html>
<html>
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
</head>
<body>
<table border="0" cellspacing="0" cellpadding="0" width="100%">
    <tr bgcolor="<%= request.getAttribute("correctionError") != null ? "#bd4848" : "#486ebd" %>">
        <th align="CENTER" nowrap><font face="Helvetica" color="#FFFFFF">
            <%= request.getAttribute("correctionError") != null ? "Billing Correction Failed" : "Billing Correction Successfully Done" %>
        </font></th>
    </tr>
</table>
<%-- Why nothing was saved (issue #7114); fixed text, never invoice content. --%>
<% if (request.getAttribute("correctionStale") != null) { %>
<p>The invoice was changed after this correction was started, for example by a correction submitted
    from another window. Nothing was saved. Open the invoice again to see its current state and redo the correction.</p>
<% } else if (request.getAttribute("correctionExpired") != null) { %>
<p>This correction is no longer open: it was already submitted, or too many other corrections were started
    since. Nothing was saved by this request. Open the invoice again to check it.</p>
<% } %>

<form action="${pageContext.request.contextPath}/billing/CA/BC/ViewBillingCorrection">
    <input type="hidden" name="billing_no" value="">
    <% if (request.getAttribute("correctionError") == null) { %>
    <input type="submit" value="Correct Another One" name="submit">
    <% } %>
    <input type="button" value="<%= request.getAttribute("correctionError") != null ? "Close this window" : "Successful - Close this window" %>" onClick="window.close()">
</form>
</body>
</html>
