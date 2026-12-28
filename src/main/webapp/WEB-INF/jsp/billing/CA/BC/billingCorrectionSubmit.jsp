<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<%--
    SPDX-License-Identifier: GPL-3.0-or-later
    Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
    This software is published under the GPL GNU General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU General Public License
    as published by the Free Software Foundation; either version 3
    of the License, or (at your option) any later version.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
    GNU General Public License for more details.

    You should have received a copy of the GNU General Public License
    along with this program; if not, write to the Free Software
    Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.

    This software was written for the
    Department of Family Medicine
    McMaster University
    Hamilton
    Ontario, Canada

    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.
--%>
<%--
    billingCorrectionSubmit.jsp (view) - BC billing correction result page.
    Displayed after BillingCorrectionSubmit2Action (BC) completes the correction.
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
