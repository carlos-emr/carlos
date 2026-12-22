<%--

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

    SPDX-License-Identifier: GPL-3.0-or-later

--%>
<!DOCTYPE html>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>


<%@ page import="io.github.carlos_emr.carlos.billings.ca.bc.MSP.MSPReconcile" %>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_billing" rights="w" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_billing");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>

<%
    if ("false".equals(request.getParameter("settled"))) {
        MSPReconcile rec = new MSPReconcile();
        request.setAttribute("skippedBgClaims", rec.settleBGBillsWithReport());
%>
<jsp:forward page="/billing/CA/BC/ViewSettleBG">
    <jsp:param name="settled" value="true"/>
</jsp:forward>
<%}%>
<html>
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title>Automate Internal Adjustments</title>
    <link href="<%=request.getContextPath() %>/library/bootstrap/5.3.8/css/bootstrap.min.css" rel="stylesheet">
</head>
<body>
<h3><fmt:message key="admin.admin.settlePaidClaims"/></h3>

<div class="container-fluid card card-body bg-body-tertiary">
    <%
        if ("true".equals(request.getParameter("settled"))) {
    %>
    <c:choose>
        <c:when test="${not empty requestScope.skippedBgClaims}">
            <div class="alert alert-warning" role="alert">
                Some BG claims could not be adjusted. Check the billing lines and their invoices before retrying.
                <ul>
                    <c:forEach items="${requestScope.skippedBgClaims}" var="line">
                        <li>Billing line <carlos:encode value="${line}" context="html"/></li>
                    </c:forEach>
                </ul>
            </div>
        </c:when>
        <c:otherwise><h4>BG claim adjustment completed</h4></c:otherwise>
    </c:choose>
    <%} else {%>
    <h4>Automatically settle claims that have been over/under paid(BG)</h4>
    <form method="post" action="<%= request.getContextPath() %>/billing/CA/BC/ViewSettleBG">
        <input type="hidden" name="settled" value="false"/> <br>
        <input class="btn btn-primary" type="submit" name="Continue" value="Submit">
    </form>
    <%}%>
</div>
</body>
</html>
