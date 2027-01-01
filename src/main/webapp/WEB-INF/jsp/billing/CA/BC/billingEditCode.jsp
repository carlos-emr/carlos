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
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title>Edit Billing Code</title>
    <carlos:stylesheet href="/encounter/encounterStyles.css"/>
    <carlos:stylesheet href="/share/css/extractedFromPages.css" media="all"/>
    <carlos:script src="/share/javascript/carlosCsrfForm.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/billing/CA/BC/billingEditCode.js" defer="defer"/>
</head>
<body class="BodyStyle">
<table class="MainTable" id="scrollNumber1">
    <tr class="MainTableTopRow">
        <td class="MainTableTopRowLeftColumn">billing</td>
        <td class="MainTableTopRowRightColumn">
            <table class="TopStatusBar">
                <tr>
                    <td>Edit Billing Code <carlos:encode value="${serviceCode.serviceCode}"/> -- <carlos:encode value="${serviceCode.description}"/></td>
                    <td>&nbsp;</td>
                    <td style="text-align: right">
                        <a href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/encounter/ViewHelp"
                           target="_blank" rel="noopener" data-on-click="open-window"
                           data-window-size="400x300"><fmt:message key="global.help"/></a> |
                        <%@ include file="/WEB-INF/jsp/includes/about-license-links.jspf" %>
                    </td>
                </tr>
            </table>
        </td>
    </tr>
    <tr>
        <td class="MainTableLeftColumn" valign="top">&nbsp; &nbsp;</td>
        <td class="MainTableRightColumn">
            <table border="1" width="600px">
                <tr>
                    <th colspan="5"><carlos:encode value="${serviceCode.serviceCode}"/> -- <carlos:encode value="${serviceCode.description}"/></th>
                </tr>
                <tr>
                    <th>#</th>
                    <th>Value</th>
                    <th>Billing Service Date</th>
                    <th>Termination Date</th>
                    <th>&nbsp;</th>
                </tr>
                <c:forEach var="bs" items="${fees}" varStatus="row">
                    <%-- A missing date (a code added before Add stored an end date) shows, and posts back, as empty. --%>
                    <fmt:formatDate value="${bs.billingserviceDate}" pattern="yyyy-MM-dd" var="serviceDate"/>
                    <fmt:formatDate value="${bs.terminationDate}" pattern="yyyy-MM-dd" var="terminationDate"/>
                    <c:set var="idx" value="${row.count}"/>
                    <tr>
                        <td>
                            <carlos:encode value="${bs.billingserviceNo}"/>
                            <input type="hidden" name="id${idx}" id="id${idx}" value="${carlos:forHtmlAttribute(bs.billingserviceNo)}"/>
                        </td>
                        <td>
                            <span id="val${idx}"><carlos:encode value="${bs.value}"/></span>
                            <input type="text" name="value" id="ival${idx}" value="${carlos:forHtmlAttribute(bs.value)}" style="display:none;"/>
                        </td>
                        <td>
                            <span id="billservice${idx}"><carlos:encode value="${serviceDate}"/></span>
                            <input type="text" name="billservice" id="ibillservice${idx}" value="${carlos:forHtmlAttribute(serviceDate)}" style="display:none;"/>
                        </td>
                        <td>
                            <span id="termdate${idx}"><carlos:encode value="${terminationDate}"/></span>
                            <input type="text" name="termdate" id="itermdate${idx}" value="${carlos:forHtmlAttribute(terminationDate)}" style="display:none;"/>
                        </td>
                        <td>
                            <a id="edit${idx}" href="#" data-on-click="billing.bc.fee.edit" data-row-id="${idx}">edit</a>
                            <a id="save${idx}" style="display:none;" href="#" data-on-click="billing.bc.fee.save" data-row-id="${idx}">save</a>
                            <span id="working${idx}" style="display:none;">...</span>
                        </td>
                    </tr>
                </c:forEach>
            </table>

            <form action="${pageContext.request.contextPath}/billing/CA/BC/${param.whereTo eq 'private' ? 'ViewBillingPrivateCodeAdjust' : 'ViewBillingCodeAdjust'}" method="get">
                <input type="submit" value="Back"/>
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
