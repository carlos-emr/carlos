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
    SPDX-License-Identifier: GPL-3.0-or-later

--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="billing.bc.fee.invalidPrice" var="invalidPriceMessage"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title>Add Billing Code</title>
    <carlos:stylesheet href="/encounter/encounterStyles.css"/>
    <carlos:stylesheet href="/share/css/extractedFromPages.css" media="all"/>
    <carlos:stylesheet href="/css/billing/CA/BC/billingCodeAdmin.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/billing/CA/BC/billingAddCode.js" defer="defer"/>
</head>
<body class="BodyStyle">
<table class="MainTable" id="scrollNumber1">
    <tr class="MainTableTopRow">
        <td class="MainTableTopRowLeftColumn">Billing</td>
        <td class="MainTableTopRowRightColumn">
            <table class="TopStatusBar">
                <tr>
                    <td>Add Billing Code</td>
                    <td>&nbsp;</td>
                    <td style="text-align: right"><a
                            href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/encounter/ViewHelp"
                            target="_blank" rel="noopener" data-on-click="open-window"
                            data-window-size="400x300"><fmt:message key="global.help"/></a> | <%@ include file="/WEB-INF/jsp/includes/about-license-links.jspf" %></td>
                </tr>
            </table>
        </td>
    </tr>
    <tr>
        <td class="MainTableLeftColumn" valign="top">&nbsp; &nbsp;</td>
        <td class="MainTableRightColumn" valign="top">
            <form name="BillingAddCodeForm" action="${pageContext.request.contextPath}/billing/CA/BC/billingAddCode" method="post" data-on-submit="billing.bc.fee.checkUnits" data-invalid-price-message="${carlos:forHtmlAttribute(invalidPriceMessage)}">
                <c:if test="${not empty returnMessage}">
                    <table>
                        <tr>
                            <td class="bc-fee-message"><carlos:encode value="${returnMessage}"/></td>
                        </tr>
                    </table>
                </c:if>
                <table width="50%">
                    <tr>
                        <td width="23%"><strong>Service Code:</strong></td>
                        <td width="77%"><input type="text" name="code" maxlength="5" value="${carlos:forHtmlAttribute(serviceCodeForm.code)}" /></td>
                    </tr>
                    <tr>
                        <td><strong>Description:</strong></td>
                        <td><input type="text" name="desc" id="desc" value="${carlos:forHtmlAttribute(serviceCodeForm.desc)}" /></td>
                    </tr>
                    <tr>
                        <td><strong>Price:</strong></td>
                        <td><input type="text" name="value" id="value" value="${carlos:forHtmlAttribute(serviceCodeForm.value)}" /></td>
                    </tr>
                    <tr>
                        <td>&nbsp;</td>
                        <td>
                            <input type="submit" value="Add" />
                            <button type="button" data-on-click="billing.bc.fee.back" data-back-url="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/BC/ViewBillingCodeAdjust">Back</button>
                        </td>
                    </tr>
                </table>
            </form>
        </td>
    </tr>
    <tr>
        <td class="MainTableBottomRowLeftColumn"></td>
        <td class="MainTableBottomRowRightColumn"></td>
    </tr>
</table>
</body>
</html>
