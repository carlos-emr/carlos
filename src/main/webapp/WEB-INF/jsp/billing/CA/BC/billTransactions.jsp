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
<%@page import="java.util.*" %>
<%@ page import="io.github.carlos_emr.carlos.entities.BillHistory" %>
<%@ page import="io.github.carlos_emr.carlos.entities.Provider" %>
<%@ page import="io.github.carlos_emr.carlos.billings.ca.bc.data.BillingHistoryDAO" %>
<%@ page import="io.github.carlos_emr.carlos.billings.ca.bc.MSP.MSPReconcile" %>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_report,_admin.reporting,_admin" rights="r"
                   reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_report&type=_admin.reporting&type=_admin");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>

<%
    java.text.NumberFormat nf = java.text.NumberFormat.getCurrencyInstance(java.util.Locale.CANADA);
    String billNo = request.getParameter("billNo");
    String billMasterNo = request.getParameter("billMasterNo");
    MSPReconcile rec = new MSPReconcile();
    BillingHistoryDAO dao = new BillingHistoryDAO();
    List billingTransactions = new ArrayList();
    if (billNo != null) {
        billingTransactions = dao.getBillHistoryByBillNo(billNo);
    } else if (billMasterNo != null) {
        billingTransactions = dao.getBillHistory(billMasterNo);
    }
%>
<link href="<%= request.getContextPath() %>/share/css/oscar.css" rel="stylesheet"
      type="text/css"/>
<link rel="stylesheet" type="text/css" media="all" href="<%= request.getContextPath() %>/share/css/extractedFromPages.css"/>
<table width="100%">
    <tr class="SectionHead">
        <td colspan="8" class="bCellData">Bill Transaction History</td>
    </tr>
    <tr class="ColHead">
        <td>STAT</td>
        <td>SEQ #</td>
        <td>INS</td>
        <td>PRACT</td>
        <td>BILL AMT</td>
        <td>TYPE</td>
        <td>AMT ADJ.</td>
        <td>UPDATED</td>
    </tr>
    <%
        for (Iterator iter = billingTransactions.iterator(); iter.hasNext(); ) {
            BillHistory item = (BillHistory) iter.next();
            Provider provider = rec.getProvider(item.getPractitioner_no(), 0);
    %>
    <tr align="center">
        <td><%=rec.getStatusDesc(item.getBillingStatus())%>
        </td>
        <td><%=item.getSeqNum()%>
        </td>
        <td><%=item.getBillingtype()%>
        </td>
        <td><%=provider.getInitials()%>
        </td>
        <%
            //for display purposes need to negate value so that
            //a postive internal adjustment appears as a "debit"
            if ("10".equals(item.getPaymentTypeId())) {
                item.setAmountReceived(item.getAmountReceived() * -1);
            }
        %>
        <td><%=item.hasKnownAmount() ? nf.format(item.getAmount()) : "Unknown"%>
        </td>
        <td><%=item.getPaymentTypeDesc()%>
        </td>
        <td><%=nf.format(item.getAmountReceived())%>
        </td>
        <td><%=item.getArchiveDate()%>
        </td>
    </tr>
    <%}%>
</table>
