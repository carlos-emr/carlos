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
  Page role: Displays BC MSP Teleplan remittance practitioner totals (S22), adjustments (S23), and messages (S25).
  Expected request model data: remittanceSummary (RemittanceViewModel.SummaryView).
--%>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <carlos:stylesheet href="/billing/billing.css"/>
    <carlos:stylesheet href="/css/billing/CA/BC/remittanceReports.css"/>
    <carlos:script src="/js/global.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <title>Teleplan Reconcilliation</title>
</head>
<body class="bc-remittance-body">
<table border="0" cellspacing="0" cellpadding="0" width="100%">
    <tr class="bc-remittance-banner">
        <th align="left"><input type="button" name="print" value="Print" data-on-click="print-page"/></th>
        <th align="center"><span class="bc-remittance-banner-title">Teleplan Reconcilliation - Summary Report</span></th>
        <th align="right"><input type="button" name="close" value="Close" data-on-click="close-window"/></th>
    </tr>
</table>
<table border="0" cellspacing="0" cellpadding="0" width="100%">
    <tr class="bc-remittance-filter-bar">
        <th align="center">
            <form method="get" action="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/BC/ViewGenTAS22">
                <input type="hidden" name="rano" value="${carlos:forHtmlAttribute(remittanceSummary.raNo())}"/>
                <select name="proNo">
                    <option value="all"<c:if test="${remittanceSummary.allPicked()}"> selected="selected"</c:if>>All Providers</option>
                    <c:forEach var="provider" items="${remittanceSummary.providers()}">
                        <option value="${carlos:forHtmlAttribute(provider.practitionerNo())}"<c:if test="${provider.picked()}"> selected="selected"</c:if>><carlos:encode value="${provider.lastName()}"/>,<carlos:encode value="${provider.firstName()}"/></option>
                    </c:forEach>
                </select>
                <input type="submit" name="submit" value="Generate"/>
            </form>
        </th>
    </tr>
</table>
<table width="100%" border="1" cellspacing="0" cellpadding="0" class="bc-remittance-table">
    <tr>
        <td width="10%" height="16">Payment Date</td>
        <td width="10%" height="16">Practitioner #</td>
        <td width="10%" height="16">Practitioner Name</td>
        <td width="10%" height="16" align="right">Billed</td>
        <td width="10%" height="16" align="right">Paid</td>
        <td width="50%" height="16">Status &nbsp;</td>
    </tr>
    <c:forEach var="row" items="${remittanceSummary.practitionerTotals()}">
        <tr>
            <td width="10%" height="16"><carlos:encode value="${row.payment()}" context="html"/></td>
            <td width="10%" height="16"><carlos:encode value="${row.practitionerNo()}" context="html"/></td>
            <td width="10%" height="16"><carlos:encode value="${row.practitionerName()}" context="html"/></td>
            <td width="10%" height="16" align="right"><carlos:encode value="${row.amountBilled()}" context="html"/></td>
            <td width="10%" height="16" align="right"><carlos:encode value="${row.amountPaid()}" context="html"/></td>
            <td width="50%" height="16"><carlos:encode value="${row.statusLabel()}" context="html"/></td>
        </tr>
    </c:forEach>
</table>
<table width="100%" border="1" cellspacing="0" cellpadding="0" class="bc-remittance-table">
    <tr>
        <td width="10%" height="16">Payment Date</td>
        <td width="5%" height="16">Payee</td>
        <td width="5%" height="16">AJ. Code</td>
        <td width="10%" height="16">Pract #</td>
        <td width="10%" height="16">Practitioner</td>
        <td width="10%" height="16">Calc Method</td>
        <td width="5%" height="16">Regular %</td>
        <td width="5%" height="16">One-Time %</td>
        <td width="5%" height="16">Net AMT</td>
        <td width="5%" height="16">Regular AMT</td>
        <td width="5%" height="16">Onetime AMT</td>
        <td width="5%" height="16">Balance FWD.</td>
        <td width="10%" height="16">AJ. Made</td>
        <td width="10%" height="16">AJ. Outstanding</td>
    </tr>
    <c:forEach var="adj" items="${remittanceSummary.adjustments()}">
        <tr>
            <td width="10%" height="16"><carlos:encode value="${adj.payment()}" context="html"/>&nbsp;</td>
            <td width="5%" height="16"><carlos:encode value="${adj.payeeNo()}" context="html"/>&nbsp;</td>
            <td width="5%" height="16"><carlos:encode value="${adj.ajc()}" context="html"/>&nbsp;</td>
            <td width="10%" height="16"><carlos:encode value="${adj.aji()}" context="html"/>&nbsp;</td>
            <td width="10%" height="16"><carlos:encode value="${adj.ajm()}" context="html"/>&nbsp;</td>
            <td width="10%" height="16"><carlos:encode value="${adj.calcMethod()}" context="html"/>&nbsp;</td>
            <td width="5%" height="16" align="right"><carlos:encode value="${adj.regularPercent()}" context="html"/>&nbsp;</td>
            <td width="5%" height="16" align="right"><carlos:encode value="${adj.oneTimePercent()}" context="html"/>&nbsp;</td>
            <td width="5%" height="16" align="right"><carlos:encode value="${adj.netAmount()}" context="html"/>&nbsp;</td>
            <td width="5%" height="16" align="right"><carlos:encode value="${adj.regularAmount()}" context="html"/>&nbsp;</td>
            <td width="5%" height="16" align="right"><carlos:encode value="${adj.oneTimeAmount()}" context="html"/>&nbsp;</td>
            <td width="5%" height="16" align="right"><carlos:encode value="${adj.balanceForward()}" context="html"/>&nbsp;</td>
            <td width="10%" height="16" align="right"><carlos:encode value="${adj.adjMade()}" context="html"/>&nbsp;</td>
            <td width="10%" height="16" align="right"><carlos:encode value="${adj.adjOutstanding()}" context="html"/>&nbsp;</td>
        </tr>
    </c:forEach>
</table>
<table width="100%" border="1" cellspacing="0" cellpadding="0" class="bc-remittance-table">
    <tr>
        <td width="10%" height="16">Payment Date</td>
        <td width="10%" height="16">Payee</td>
        <td width="10%" height="16">Practitioner</td>
        <td width="70%" height="16">Message</td>
    </tr>
    <c:forEach var="msg" items="${remittanceSummary.messages()}">
        <tr>
            <td width="10%" height="16"><carlos:encode value="${msg.payment()}" context="html"/>&nbsp;</td>
            <td width="10%" height="16"><carlos:encode value="${msg.payeeNo()}" context="html"/>&nbsp;</td>
            <td width="10%" height="16"><carlos:encode value="${msg.practitionerNo()}" context="html"/>&nbsp;</td>
            <td width="70%" height="16"><carlos:encode value="${msg.message()}" context="html"/>&nbsp;</td>
        </tr>
    </c:forEach>
</table>
</body>
</html>
