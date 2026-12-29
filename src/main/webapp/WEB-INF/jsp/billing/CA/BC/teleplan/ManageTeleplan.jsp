<!DOCTYPE html>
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


    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

--%>

<%@page import="java.util.*" %>
<%@ page import="io.github.carlos_emr.carlos.billings.ca.bc.Teleplan.TeleplanSequenceDAO" %>
<%@ page import="io.github.carlos_emr.carlos.billings.ca.bc.Teleplan.TeleplanUserPassDAO" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>

<%@ taglib uri="/WEB-INF/oscar-tag.tld" prefix="oscar" %>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>


<%@ taglib uri="carlos" prefix="carlos" %>
<% TeleplanUserPassDAO dao = new TeleplanUserPassDAO();
    String superUser = (String) session.getAttribute("user");
    String roleName = session.getAttribute("userrole") + "," + superUser;
%>
<!DOCTYPE html>
<html>

    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="admin.admin.manageTeleplan"/></title>
        <base href="<%= io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlAttribute(request.getContextPath() + "/") %>">
        <link href="<%=request.getContextPath() %>/library/bootstrap/5.3.8/css/bootstrap.min.css" rel="stylesheet">

        <style type="text/css">
            input[type="submit"] {
                margin-bottom: 10px;
            }
        </style>
        <script src="<%=request.getContextPath() %>/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js"></script>
    </head>

    <body>
    <h3><fmt:message key="admin.admin.manageTeleplan"/></h3>

    <div class="container-fluid card card-body bg-body-tertiary">

        <div class="alert alert-info">
            Teleplan
            <%
                TeleplanSequenceDAO seq = new TeleplanSequenceDAO();
                io.github.carlos_emr.CarlosProperties op = io.github.carlos_emr.CarlosProperties.getInstance();
            %>
            Last Sequence # = <%=seq.getLastSequenceNumber()%>   Current Datacenter #
            = <%=op.getProperty("dataCenterId", "Not Set")%>
        </div>


        <%if (request.getAttribute("error") != null) { %>
        <div class="alert alert-danger">
            <button type="button" class="btn-close" data-bs-dismiss="alert" aria-label="Close"></button>
            <carlos:encode value='<%= (String) request.getAttribute("error") %>' context="html"/>
        </div>
        <%}%>

        <c:if test="${not empty requestScope.message}">
        <div class="alert alert-success alert-dismissible" role="status">
            <button type="button" class="btn-close" data-bs-dismiss="alert" aria-label="Close"></button>
            <div style="white-space: pre-line"><carlos:encode value="${requestScope.message}"/></div>
        </div>
        </c:if>

        <security:oscarSec roleName="<%=roleName%>" objectName="_billing,_admin.billing" rights="w">
        <oscar:oscarPropertiesCheck property="BILLING_SUPERUSER" value="<%=superUser%>">
            <h4>Manually Set Sequence #</h4>
            <form action="${pageContext.request.contextPath}/billing/CA/BC/ManageTeleplan" method="post">
                <input type="hidden" name="method" value="setSequenceNumber"/>
                Sequence #: <input type="text" name="num"/>
                <input class="btn btn-secondary" type="submit" value="save"/>
            </form>
        </oscar:oscarPropertiesCheck>

        <oscar:oscarPropertiesCheck property="BILLING_SUPERUSER" value="<%=superUser%>">
            <h4>Set Teleplan UserName Password</h4>
            <form action="${pageContext.request.contextPath}/billing/CA/BC/ManageTeleplan" method="post">
                <input type="hidden" name="method" value="setUserName"/>
                <label for="teleplanUser">Username:</label> <input type="text" name="user" id="teleplanUser" required/>
                <label for="teleplanPassword">Password:</label> <input type="password" name="pass" id="teleplanPassword" required/>
                <input class="btn btn-secondary" type="submit" value="save"/>
            </form>
        </oscar:oscarPropertiesCheck>

        <% if (dao.hasUsernamePassword()) { %>

        <oscar:oscarPropertiesCheck property="BILLING_SUPERUSER" value="<%=superUser%>">
            <h4>Get Teleplan Sequence #</h4>
            <form action="${pageContext.request.contextPath}/billing/CA/BC/ManageTeleplan" method="post">
                <input type="hidden" name="method" value="getSequenceNumber"/>
                <input class="btn btn-secondary" type="submit" value="Get Teleplan Sequence #"/>
            </form>
        </oscar:oscarPropertiesCheck>

        <h4>Update Billing Codes</h4>
        <form action="${pageContext.request.contextPath}/billing/CA/BC/ManageTeleplan" method="post">
            <input type="hidden" name="method" value="updateBillingCodes"/>
            <input class="btn btn-secondary" type="submit" value="update"/>
        </form>

        <h4>Update Explanatory Codes</h4>
        <form action="${pageContext.request.contextPath}/billing/CA/BC/ManageTeleplan" method="post">
            <input type="hidden" name="method" value="updateExplanatoryCodesList"/>
            <input class="btn btn-secondary" type="submit" value="update"/>
        </form>

        <h4>Update MSP ICD9 Codes</h4>
        <form action="${pageContext.request.contextPath}/billing/CA/BC/ManageTeleplan" method="post">
            <input type="hidden" name="method" value="updateteleplanICDCodesList"/>
            <input class="btn btn-secondary" type="submit" value="update"/>
        </form>

        <oscar:oscarPropertiesCheck property="BILLING_SUPERUSER" value="<%=superUser%>">
            <h4>Change Teleplan Password</h4>
            <form action="${pageContext.request.contextPath}/billing/CA/BC/ManageTeleplan" method="post">
                <input type="hidden" name="method" value="changePass"/>
                <label for="changedPassword">New Password:</label> <input type="password" name="newpass" id="changedPassword" required/>
                <label for="confirmedPassword">Confirm Password:</label> <input type="password" name="confpass" id="confirmedPassword" required/>
                <input class="btn btn-secondary" type="submit" value="save"/>
            </form>
        </oscar:oscarPropertiesCheck>

        <%-- Overwrites the stored Teleplan password, so only for the billing superuser, as the controller requires. --%>
        <oscar:oscarPropertiesCheck property="BILLING_SUPERUSER" value="<%=superUser%>">
            <h4>Set Teleplan Password</h4>
            <form action="${pageContext.request.contextPath}/billing/CA/BC/ManageTeleplan" method="post">
                <input type="hidden" name="method" value="setPass"/>
                <label for="storedPassword">New Password:</label> <input type="password" name="newpass" id="storedPassword" required/>
                <input class="btn btn-secondary" type="submit" value="save"/>
            </form>
        </oscar:oscarPropertiesCheck>

        <%-- The remittance import needs the billing administration right, as the controller requires. --%>
        <security:oscarSec roleName="${sessionScope.userrole},${sessionScope.user}" objectName="_admin.billing" rights="w">
        <h4>Get Remittance</h4>
        <form action="${pageContext.request.contextPath}/billing/CA/BC/ManageTeleplan" method="post">
            <input type="hidden" name="method" value="remit"/>
            <input class="btn btn-secondary" type="submit" value="Get Remittance"/>
        </form>
        </security:oscarSec>
        <%}%>
        </security:oscarSec>
    </div>
    </body>
</html>
