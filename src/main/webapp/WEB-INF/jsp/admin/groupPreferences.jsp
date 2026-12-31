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

<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>

<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%@ taglib uri="carlos" prefix="carlos" %>

<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_admin" rights="w" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_admin");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>

<c:set var="root" value="${carlos:forHtmlAttribute(pageContext.request.contextPath)}"/>
<html>
    <head>
    <link rel="icon" href="${root}/images/favicon.ico"/>
        <script type="text/javascript" src="${root}/js/global.js"></script>
        <script type="text/javascript" src="${root}/library/jquery/jquery-3.7.1.min.js"></script>
        <script src="${root}/library/jquery/jquery-compat.js"></script>
        <title><fmt:message key="admin.grouppref.title"/></title>
    </head>


    <body topmargin="0" leftmargin="0" rightmargin="0">

        <c:if test="${saved}">
        <span style="color:red"><fmt:message key="admin.grouppref.msgSaved"/></span>
        </c:if>
        <!--Header-->
        <table border=0 cellspacing=0 cellpadding=0 width="100%">
            <tr bgcolor="#486ebd">
                <th align=CENTER NOWRAP>
                    <font face="Helvetica" color="#FFFFFF">
                        <fmt:message key="admin.grouppref.title"/>
                    </font>
                </th>
            </tr>
        </table>

        <!--Group/Billing Form Content-->
        <div style="text-align: center">
            <table border="0" cellpadding="0" cellspacing="0" width="80%"
                   style="margin-left:auto; margin-right:auto; text-align:left">
                <tr>
                    <td width="100%">

                        <table BORDER="0" CELLPADDING="0" CELLSPACING="1" WIDTH="100%" BGCOLOR="#C0C0C0">
                            <tr BGCOLOR="#CCFFFF">
                                <td ALIGN="center" style="font-weight:bold; font-family:sans-serif"><fmt:message key="admin.grouppref.selectBillingForm"/></td>
                                <td ALIGN="center">
                                    <form action="${root}/admin/GroupPreference" method="get">
                                    <select id="chosenForm" name="chosenForm" onchange="this.form.submit()"
                                            aria-label="<fmt:message key='admin.grouppref.selectBillingForm'/>">
                                        <option value=""></option>
                                        <c:forEach items="${forms}" var="form">
                                        <option value="${carlos:forHtmlAttribute(form.serviceType)}" ${form.serviceType eq chosenForm ? 'selected' : ''}><carlos:encode value="${form.serviceTypeName}"/></option>
                                        </c:forEach>
                                    </select>
                                    </form>
                                </td>
                            </tr>

                            <c:forEach items="${groups}" var="group" varStatus="row">
                            <tr BGCOLOR="${row.count % 2 == 0 ? 'ivory' : 'white'}">
                                <td>&nbsp; <carlos:encode value="${group.name}"/>
                                </td>
                                <td ALIGN="center">
                                    <input type="checkbox" name="data" form="groupPreference" value="${carlos:forHtmlAttribute(group.name)}"
                                           aria-label="${carlos:forHtmlAttribute(group.name)}" ${group.usesForm ? 'checked' : ''}>
                                    <c:if test="${group.usesForm}">
                                    <input type="hidden" name="assigned" form="groupPreference" value="${carlos:forHtmlAttribute(group.name)}">
                                    </c:if>
                                </td>
                            </tr>
                            </c:forEach>
                        </table>
                    </td>
                </tr>
            </table>
        </div>
        <!--footer-->
        <table width="100%" BGCOLOR="#486ebd">
            <tr>
                <td align="center">
                    <form id="groupPreference" method="post" action="${root}/admin/GroupPreferenceSave">
                        <input type="hidden" name="chosenForm" value="${carlos:forHtmlAttribute(chosenForm)}">
                        <input type="submit" name="Submit" value="<fmt:message key='admin.adminnewgroup.btnSubmit'/>" ${empty chosenForm ? 'disabled' : ''}>
                    </form>
                </td>
            </tr>
        </table>

    <br>

    </body>
</html>
    
