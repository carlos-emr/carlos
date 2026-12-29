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

<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_admin.billing,_admin" rights="w" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_admin&type=_admin.billing");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>

<%
    if (session.getAttribute("user") == null) response.sendRedirect(request.getContextPath() + "/logoutPage");
%>

<%@ page import="io.github.carlos_emr.carlos.providers.data.ProviderData" %>
<%@ page import="io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.TeleplanSubmissionPage" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.ProviderDataDao" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>

<%@ taglib uri="carlos" prefix="carlos" %>
<html>
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="admin.admin.simulateSubFile2"/></title>
    <link href="<%=request.getContextPath() %>/library/bootstrap/5.3.8/css/bootstrap.min.css" rel="stylesheet">
    <link href="<%=request.getContextPath() %>/css/fontawesome-all.min.css" rel="stylesheet">
    <script language="JavaScript">

        var checkSubmitFlg = false;

        function checkSubmit() {
            if (checkSubmitFlg == true) {
                return false;
            }
            checkSubmitFlg = true;
            document.forms[0].Submit.disabled = true;
            return true;
        }

    </script>

    <style>
        @media print {
            .noprint {
                display: none;
            }
        }
    </style>
</head>

<body>
<h3><fmt:message key="admin.admin.simulateSubFile2"/></h3>
<div class="container-fluid card card-body bg-body-tertiary noprint">

    <c:if test="${!empty error}">${carlos:forHtml(error)}</c:if>

    <form action="${pageContext.request.contextPath}/billing/CA/BC/SimulateTeleplanFile"
               onsubmit="return checkSubmit();" class="d-flex flex-wrap align-items-center gap-2">
        <label for="provider">Select provider</label>
        <select id="provider" name="providers">
            <option value="all">All Providers</option>
            <%
                for (ProviderData provider : TeleplanSubmissionPage.selectedProviders(SpringUtils.getBean(ProviderDataDao.class), "all")) {
                    pageContext.setAttribute("practitioner", provider.getOhip_no());
            %>
            <option value="${carlos:forHtmlAttribute(practitioner)}"<c:if test="${param.providers eq practitioner}"> selected</c:if>>
                <carlos:encode value='<%= provider.getLast_name() %>' context="html"/>,<carlos:encode value='<%= provider.getFirst_name() %>' context="html"/>
            </option>
            <%}%>
        </select>
        <label for="billingFrom"><fmt:message key="billing.bc.teleplan.billingFrom"/></label>
        <input id="billingFrom" type="date" name="xml_vdate" value="${carlos:forHtmlAttribute(param.xml_vdate)}">
        <label for="billingThrough"><fmt:message key="billing.bc.teleplan.billingThrough"/></label>
        <input id="billingThrough" type="date" name="xml_appointment_date" value="${carlos:forHtmlAttribute(param.xml_appointment_date)}">
        <input class="btn btn-primary" type="submit" name="Submit" value="Create Report">
    </form>

</div>

<%if (request.getAttribute("TeleplanHtmlFile") != null) {%>
<button class="btn noprint" type='button' value='Print' onClick="window.print()"><i class="fa-solid fa-print"></i> Print
</button>
<%
        out.println(request.getAttribute("TeleplanHtmlFile"));
    }
%>

</body>
</html>
