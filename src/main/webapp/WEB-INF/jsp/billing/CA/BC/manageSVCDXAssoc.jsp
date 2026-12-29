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
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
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

<%@page
        import="java.util.*" %>
<%@ page import="io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.ServiceCodeAssociation" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
        <title><fmt:message key="oscar.billing.CA.BC.billingBC.manageSVCDXAssoc.title"/></title>
        <link rel="stylesheet" type="text/css"
              href="<%= request.getContextPath() %>/encounter/encounterStyles.css">
        <script type="text/javascript">


        </script>
        <link rel="stylesheet" type="text/css" media="all" href="<%= request.getContextPath() %>/share/css/extractedFromPages.css"/>
    </head>
    <body class="BodyStyle" vlink="#0000FF">
    <h2><% 
    java.util.List<String> actionErrors = (java.util.List<String>) request.getAttribute("actionErrors");
    if (actionErrors != null && !actionErrors.isEmpty()) {
%>
    <div class="action-errors">
        <ul>
            <% for (String error : actionErrors) { %>
                <li><%= error %></li>
            <% } %>
        </ul>
    </div>
<% } %></h2>
    <!--  -->
    <table class="MainTable" id="scrollNumber1" name="encounterTable">
        <tr>
            <td class="MainTableRightColumn">
                <table width="100%" border="1" cellspacing="0" cellpadding="0">
                    <tr class="TopStatusBar">
                        <td>
                            <h3><fmt:message key="oscar.billing.CA.BC.billingBC.manageSVCDXAssoc.title"/></h3>
                        </td>
                        <td style="text-align: right" colspan="2"><a
                                href="javascript:popupStart(300,400,'<%=request.getContextPath()%>/encounter/ViewHelp')"> <fmt:message key="global.help"/> </a> | <a
                                href="<%=request.getContextPath()%>/encounter/ViewAbout" target="_blank" rel="noopener"> <fmt:message key="global.about"/> </a> | <a
                                href="<%=request.getContextPath()%>/encounter/ViewLicense" target="_blank" rel="noopener"> <fmt:message key="global.license"/> </a></td>
                    </tr>
                    <tr bgcolor="CCCCFF">
                        <th><fmt:message key="oscar.billing.CA.BC.billingBC.manageSVCDXAssoc.svc"/></th>
                        <th><fmt:message key="oscar.billing.CA.BC.billingBC.manageSVCDXAssoc.dx"/></th>
                        <th><fmt:message key="oscar.billing.CA.BC.billingBC.manageSVCDXAssoc.options"/></th>
                    </tr>
                    <%
                        ArrayList lst = (ArrayList) request.getAttribute("assocs");
                        for (int i = 0; i < lst.size(); i++) {
                            ServiceCodeAssociation assoc = (ServiceCodeAssociation) lst.get(i);
                    %>
                    <tr align="center" class="assocRow"
                        bgcolor="<%=i%2==0?"FFFFFF":"EEEEFF"%>">
                        <td><carlos:encode value='<%= assoc.getServiceCode() %>'/>
                        </td>
                        <td>
                            <%
                                List dxcodes = assoc.getDxCodes();
                                for (int j = 0; j < dxcodes.size(); j++) {
                                    String s = (String) dxcodes.get(j);
                                    out.print(SafeEncode.forHtmlContent(s) + "<br>");
                                }
                            %>
                        </td>
                        <td><a
                                href="editServiceCodeAssocAction?svcCode=<carlos:encode value='<%= assoc.getServiceCode() %>' context="uriComponent"/>">Edit</a>
                            <br>
                            <a href="javascript:void(0)"
                                    onclick="document.getElementById('deleteAssocForm_<%=i%>').submit()">Remove</a>
                            <form id="deleteAssocForm_<%=i%>" method="post"
                                  action="deleteServiceCodeAssoc" style="display:none">
                                <input type="hidden" name="svcCode" value="<carlos:encode value='<%= assoc.getServiceCode() %>' context="htmlAttribute"/>"/>
                            </form>
                        </td>
                    </tr>
                    <%} %>
                    <tr bgcolor="CCCCFF">
                        <td colspan="3">
                            <%-- No svcCode: the editor opens empty, in create mode (#4439 D14). --%>
                            <div align="center"><a href="<%= request.getContextPath() %>/billing/CA/BC/editServiceCodeAssocAction">Create
                                New Association</a></div>
                        </td>
                    </tr>
                </table>
            </td>
        </tr>
        <tr>
            <td class="MainTableBottomRowRightColumn"></td>
        </tr>
    </table>
    </body>
</html>
