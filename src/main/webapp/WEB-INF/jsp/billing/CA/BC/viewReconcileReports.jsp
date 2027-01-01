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

    Modifications by CARLOS Contributors, 2027: migrated to script-free JSTL/EL rendering with external JS/CSS.
    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.
    SPDX-License-Identifier: GPL-3.0-or-later

--%>
<%--
  Page role: Lists imported BC MSP Teleplan reconciliation headers and links to detail/summary reports.
  Expected request model data: reconcileReports (RemittanceViewModel.ReconcileReportListView).
--%>
<%@ page errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="billing.bc.remittance.paidAsBilled" var="paidAsBilledLabel"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/"/>
    <carlos:stylesheet href="/billing/billing.css"/>
    <carlos:stylesheet href="/css/billing/CA/BC/remittanceReports.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <title>Billing Reconcilliation</title>
</head>
<body class="bc-remittance-body">
<table border="0" cellspacing="0" cellpadding="0" width="100%">
    <tr class="bc-remittance-banner">
        <th align="left">
            <input type="button" name="print" value="Print" data-on-click="print-page"/>
        </th>
        <th align="center">
            <span class="bc-remittance-banner-title">Billing Reconcilliation</span>
        </th>
        <th align="right">
            <input type="button" name="close" value="Close" data-on-click="close-window"/>
        </th>
    </tr>
</table>
<table width="100%" border="1" cellspacing="0" cellpadding="0" class="bc-remittance-table">
    <tr>
        <td width="5%" height="16">Payment Date</td>
        <td width="10%" height="16" align="right">Payable</td>
        <td width="10%" height="16" align="right">Amount Billed</td>
        <td width="10%" height="16" align="right">Amount Paid</td>
        <td width="10%" height="16" align="right">Balance Fwd</td>
        <td width="10%" height="16" align="right">Cheque Amount</td>
        <td width="10%" height="16" align="right">New Balance</td>
        <td width="20%" height="16">Action</td>
        <td width="5%" height="16">Status</td>
    </tr>
    <c:forEach var="row" items="${reconcileReports.rows()}">
        <tr>
            <td><carlos:encode value="${row.paymentDate()}" context="html"/></td>
            <td align="right"><carlos:encode value="${row.payable()}" context="html"/></td>
            <td align="right"><carlos:encode value="${row.amountBilled()}" context="html"/></td>
            <td align="right"><carlos:encode value="${row.amountPaid()}" context="html"/></td>
            <td align="right"><carlos:encode value="${row.balanceForward()}" context="html"/></td>
            <td align="right"><carlos:encode value="${row.chequeAmount()}" context="html"/></td>
            <td align="right"><carlos:encode value="${row.newBalance()}" context="html"/></td>
            <td>&nbsp;&nbsp;
                Billed(
                <a href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/BC/createBillingReportAction?docFormat=pdf&amp;repType=REP_MSPREM&amp;rano=${carlos:forUriComponent(row.raNo())}&amp;selPayee=${carlos:forUriComponent(row.payeeNo())}" target="_blank" rel="noopener">PDF</a>|<a href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/BC/createBillingReportAction?docFormat=csv&amp;repType=REP_MSPREM&amp;rano=${carlos:forUriComponent(row.raNo())}&amp;selPayee=${carlos:forUriComponent(row.payeeNo())}" target="_blank" rel="noopener">CSV</a>) |
                <a href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/BC/ViewGenTAS00?rano=${carlos:forUriComponent(row.raNo())}&amp;proNo=" target="_blank" rel="noopener">Detail</a> |
                <a href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/BC/ViewGenTAS01?rano=${carlos:forUriComponent(row.raNo())}&amp;proNo=" target="_blank" rel="noopener"><carlos:encode value="${paidAsBilledLabel}"/></a> |
                <a href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/BC/ViewGenTAS22?rano=${carlos:forUriComponent(row.raNo())}&amp;proNo=" target="_blank" rel="noopener">Summary</a>
                (
                <a href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/BC/createBillingReportAction?docFormat=pdf&amp;repType=REP_MSPREMSUM&amp;rano=${carlos:forUriComponent(row.raNo())}&amp;proNo=" target="_blank" rel="noopener">PDF</a>|<a href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/BC/createBillingReportAction?docFormat=csv&amp;repType=REP_MSPREMSUM&amp;rano=${carlos:forUriComponent(row.raNo())}&amp;proNo=" target="_blank" rel="noopener">CSV</a>)
            </td>
            <td><carlos:encode value="${row.status()}" context="html"/></td>
        </tr>
        <tr>
            <td colspan="10" class="bc-remittance-spacer">&nbsp;</td>
        </tr>
    </c:forEach>
</table>
</body>
</html>
