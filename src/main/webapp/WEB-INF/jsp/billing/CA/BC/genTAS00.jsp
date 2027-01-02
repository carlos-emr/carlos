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
  Page role: Displays BC MSP Teleplan remittance claims paid with explanation, refused, held, or moved.
  Expected request model data: remittanceView (RemittanceViewModel.ClaimListView).
--%>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="billing.bc.remittance.paidWithExplanation" var="paidWithExpLabel"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <carlos:stylesheet href="/billing/billing.css"/>
    <carlos:stylesheet href="/css/billing/CA/BC/remittanceReports.css"/>
    <carlos:script src="/js/global.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <title>Teleplan Reconcilliation - <carlos:encode value="${paidWithExpLabel}"/></title>
</head>
<body class="bc-remittance-body">
<table border="0" cellspacing="0" cellpadding="0" width="100%">
    <tr class="bc-remittance-banner">
        <th align="left"><input type="button" name="print" value="Print" data-on-click="print-page"/></th>
        <th align="center"><span class="bc-remittance-banner-title">Teleplan Reconcilliation - <carlos:encode value="${paidWithExpLabel}"/></span></th>
        <th align="right"><input type="button" name="close" value="Close" data-on-click="close-window"/></th>
    </tr>
</table>
<table border="0" cellspacing="0" cellpadding="0" width="100%">
    <tr class="bc-remittance-filter-bar">
        <th align="center">
            <form method="get" action="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/BC/ViewGenTAS00">
                <input type="hidden" name="rano" value="${carlos:forHtmlAttribute(remittanceView.raNo())}"/>
                <select name="proNo">
                    <option value="all"<c:if test="${remittanceView.allPicked()}"> selected="selected"</c:if>>All Providers</option>
                    <c:forEach var="provider" items="${remittanceView.providers()}">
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
        <td width="5%" height="16">Office No</td>
        <td width="5%" height="16">Practitioner</td>
        <td width="5%" height="16">Service Code</td>
        <td width="5%" height="16" align="right">Billed Amount</td>
        <td width="5%" height="16" align="right">Paid Amount</td>
        <td width="2%" height="16">EP1</td>
        <td width="2%" height="16">EP2</td>
        <td width="2%" height="16">EP3</td>
        <td width="2%" height="16">AJC1</td>
        <td width="5%" height="16">AJA1</td>
        <td width="2%" height="16">AJC2</td>
        <td width="5%" height="16">AJA2</td>
        <td width="2%" height="16">AJC3</td>
        <td width="5%" height="16">AJA3</td>
        <td width="2%" height="16">AJC4</td>
        <td width="5%" height="16">AJA4</td>
        <td width="2%" height="16">AJC5</td>
        <td width="5%" height="16">AJA5</td>
        <td width="2%" height="16">AJC6</td>
        <td width="5%" height="16">AJA6</td>
        <td width="2%" height="16">AJC7</td>
        <td width="5%" height="16">AJA7</td>
        <td width="10%" height="16">Status</td>
    </tr>
    <c:forEach var="row" items="${remittanceView.rows()}">
        <tr>
            <td width="5%" height="16"><c:choose><c:when test="${row.officeNoLinked()}"><a href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/BC/reprocessBill?billingmaster_no=${carlos:forUriComponent(row.officeNo())}" data-on-click="open-window" data-window="attachment" data-window-size="750x700"><carlos:encode value="${row.officeNo()}" context="html"/></a></c:when><c:otherwise><carlos:encode value="${row.officeNo()}" context="html"/></c:otherwise></c:choose>&nbsp;</td>
            <td width="5%" height="16"><carlos:encode value="${row.practitionerNo()}" context="html"/>&nbsp;</td>
            <td width="5%" height="16"><carlos:encode value="${row.billFeeSchedule()}" context="html"/>&nbsp;</td>
            <td width="5%" height="16" align="right"><carlos:encode value="${row.billAmount()}" context="html"/>&nbsp;</td>
            <td width="5%" height="16" align="right"><carlos:encode value="${row.paidAmount()}" context="html"/></td>
            <td width="2%" height="16"><carlos:encode value="${row.exp1()}" context="html"/>&nbsp;</td>
            <td width="2%" height="16"><carlos:encode value="${row.exp2()}" context="html"/>&nbsp;</td>
            <td width="2%" height="16"><carlos:encode value="${row.exp3()}" context="html"/>&nbsp;</td>
            <td width="2%" height="16"><carlos:encode value="${row.ajc1()}" context="html"/>&nbsp;</td>
            <td width="5%" height="16"><carlos:encode value="${row.aja1()}" context="html"/>&nbsp;</td>
            <td width="2%" height="16"><carlos:encode value="${row.ajc2()}" context="html"/>&nbsp;</td>
            <td width="5%" height="16"><carlos:encode value="${row.aja2()}" context="html"/>&nbsp;</td>
            <td width="2%" height="16"><carlos:encode value="${row.ajc3()}" context="html"/>&nbsp;</td>
            <td width="5%" height="16"><carlos:encode value="${row.aja3()}" context="html"/>&nbsp;</td>
            <td width="2%" height="16"><carlos:encode value="${row.ajc4()}" context="html"/>&nbsp;</td>
            <td width="5%" height="16"><carlos:encode value="${row.aja4()}" context="html"/>&nbsp;</td>
            <td width="2%" height="16"><carlos:encode value="${row.ajc5()}" context="html"/>&nbsp;</td>
            <td width="5%" height="16"><carlos:encode value="${row.aja5()}" context="html"/>&nbsp;</td>
            <td width="2%" height="16"><carlos:encode value="${row.ajc6()}" context="html"/>&nbsp;</td>
            <td width="5%" height="16"><carlos:encode value="${row.aja6()}" context="html"/>&nbsp;</td>
            <td width="2%" height="16"><carlos:encode value="${row.ajc7()}" context="html"/>&nbsp;</td>
            <%-- Pre-existing layout displays s00Type in this column while aja7 remains omitted. --%>
            <td width="5%" height="16"><carlos:encode value="${row.s00Type()}" context="html"/>&nbsp;</td>
            <td width="5%" height="16" align="right"><carlos:encode value="${row.lineStatusLabel()}" context="html"/></td>
        </tr>
    </c:forEach>
</table>
</body>
</html>
