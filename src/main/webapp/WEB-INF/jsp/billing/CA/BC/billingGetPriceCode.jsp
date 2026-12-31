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
<%
    String user_no = (String) session.getAttribute("user");
%>
<%@ page import="io.github.carlos_emr.carlos.billings.ca.bc.service.BcFeeResolver" %>
<%@ page import="io.github.carlos_emr.carlos.util.StringUtils" %>

<%@page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@page import="io.github.carlos_emr.carlos.commn.dao.BillingServiceDao" %>
<%@page import="io.github.carlos_emr.carlos.commn.model.BillingService" %>

<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>


<%
    BillingServiceDao billingServiceDao = SpringUtils.getBean(BillingServiceDao.class);
%>
<% String search = "search_service_price";
    String formName = request.getParameter("formName");
    String formElementCode = request.getParameter("formElementCode");
    String formElementPrice = request.getParameter("formElementPrice");
    if (formName != null && !formName.matches("[a-zA-Z_][a-zA-Z0-9_]*")) { formName = ""; }
    if (formElementCode != null && !formElementCode.matches("[a-zA-Z0-9_]+")) { formElementCode = ""; }
    if (formElementPrice != null && !formElementPrice.matches("[a-zA-Z_][a-zA-Z0-9_]*")) { formElementPrice = ""; }
%>
<html>
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
    <title>Service Code Price Search</title>
    <script LANGUAGE="JavaScript">
        function CodeAttach(cost) {
            <%if (formName == null || formName.isEmpty() || formElementPrice == null || formElementPrice.isEmpty()) {%>
            alert("Error: Missing form configuration. Cannot transfer the selected code.");
            return;
            <%} else {%>
            self.close();
            self.opener.document["<carlos:encode value='<%= formName %>' context="javaScriptBlock"/>"]["<carlos:encode value='<%= formElementPrice %>' context="javaScriptBlock"/>"].value = cost;
            <%}%>
        }
    </script>
</head>
<body bgcolor="#FFFFFF" text="#000000" topmargin="0" leftmargin="0"
      rightmargin="0">
<table border="0" cellspacing="0" cellpadding="0" width="100%">
    <tr bgcolor="#486ebd">
        <th align=CENTER NOWRAP bgcolor="#CCCCFF"><font face="Helvetica"
                                                        color="#000000">Service Code Search </font><font
                face="Arial, Helvetica, sans-serif" color="#FF0000">(Maximum 3
            selections)</font></th>
    </tr>
</table>
<table width="800" border="1">
    <%
        BillingService fee = new BcFeeResolver(billingServiceDao).feeOfBill(formElementCode,
                "Pri".equals(request.getParameter("billType")), BcFeeResolver.dayOf(request.getParameter("serviceDate")))
                .orElse(null);
        if (fee != null) {
            String cost = fee.getValue(); %>
    <tr id="serviceFee" data-price="<carlos:encode value='<%= cost %>' context="htmlAttribute"/>"
        data-description="<carlos:encode value='<%= fee.getDescription() %>' context="htmlAttribute"/>"
        data-taxable="<carlos:encode value='<%= String.valueOf(fee.getGstFlag()) %>' context="htmlAttribute"/>"><td></td></tr>
    <script LANGUAGE="JavaScript">
        <!--
        CodeAttach('<carlos:encode value='<%= StringUtils.noNull(cost) %>' context="javaScriptBlock"/>');
        -->
    </script>
    <%} else {%>
    <tr bgcolor="#ffffff">
        <td colspan="2"><font face="Arial, Helvetica, sans-serif"
                              size="2">No match found. </font></td>
    </tr>
    <%}%>
</table>
</body>
</html>
