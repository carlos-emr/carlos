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
<%--
	Author: Dennis Warren
	Date: April 2012
	
	Modified: June 2012
	- added advanced billing options.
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
    <title>CARLOS Quick Billing</title>
    <carlos:stylesheet href="/css/carlosPage.css"/>
    <carlos:stylesheet href="/css/bcbilling.css"/>
    <carlos:stylesheet href="/css/quickBillingBC.css"/>
    <carlos:stylesheet href="/library/jquery/jquery-ui-1.14.2.min.css"/>
    <carlos:stylesheet href="/library/flatpickr/flatpickr.min.css"/>
    <carlos:stylesheet href="/css/jquery.ui.autocomplete.css"/>
    <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery-ui-1.14.2.min.js" defer="defer"/>
    <carlos:script src="/library/flatpickr/flatpickr.min.js" defer="defer"/>
    <carlos:script src="/share/javascript/carlosCsrfForm.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/quickBillingBC.js" defer="defer"/>
</head>
<body id="quickBilling">

<div id="heading" class="billingHeading">
    <h1>BC MSP Quick Billing</h1>
</div>

<c:if test="${not empty page.saved}">
    <div id="saved" role="status"><carlos:encode value="${page.saved}"/> Invoice(s) Saved</div>
</c:if>
<c:if test="${not empty page.problems}">
    <div id="problems" class="errorStyle" role="alert">
        <c:forEach items="${page.problems}" var="problem"><p><carlos:encode value="${problem}"/></p></c:forEach>
    </div>
</c:if>

<fmt:message key="billing.bc.quickBilling.msgChoosePatient" var="choosePatient"/>
<fmt:message key="billing.bc.quickBilling.msgSearchFailed" var="searchFailed"/>
<form action="${pageContext.request.contextPath}/quickBillingBCAddBill" id="quickBillingForm" method="post" class="bgLightLilac"
      data-start="quickBilling" data-on-submit="quickBilling.sendOnce"
      data-search-address="${pageContext.request.contextPath}/demographic/SearchDemographic"
      data-choose-patient="${carlos:forHtmlAttribute(choosePatient)}" data-search-failed="${carlos:forHtmlAttribute(searchFailed)}">
    <div id="header" class="bgLilac">
        <ul>
            <li>
                <label for="providers"><fmt:message key="billing.provider.billProvider"/></label>
                <select id="providers" name="provider" required ${page.locked ? 'disabled' : ''}>
                    <option value="">- Select Provider -</option>
                    <c:forEach items="${page.providers}" var="choice">
                        <option value="${carlos:forHtmlAttribute(choice.value)}" ${choice.value eq page.provider ? 'selected' : ''}><carlos:encode value="${choice.name}"/></option>
                    </c:forEach>
                </select>
            </li>
            <li>
                <label for="visitLocation">Service Location</label>
                <select id="visitLocation" name="visitLocation" required ${page.locked ? 'disabled' : ''}>
                    <option value="">- Service Location -</option>
                    <c:forEach items="${page.locations}" var="choice">
                        <option value="${carlos:forHtmlAttribute(choice.value)}" ${choice.value eq page.location ? 'selected' : ''}><carlos:encode value="${choice.name}"/></option>
                    </c:forEach>
                </select>
            </li>
            <li>
                <label for="visitDate">Visit Date</label>
                <input type="text" id="visitDate" name="visitDate" size="10" maxlength="10" required ${page.locked ? 'disabled' : ''}
                       value="${carlos:forHtmlAttribute(page.date)}"/>
            </li>
        </ul>
    </div>

    <div id="apeture" ${page.locked or not empty page.typed ? '' : 'hidden'}>
        <div id="ptInput">
            <ul>
                <li>
                    <label for="ptName">Pt. Name (last, first)</label>
                    <input type="text" id="ptName" name="ptName" size="30" maxlength="60" autocomplete="off" required
                           value="${carlos:forHtmlAttribute(page.typed.ptName)}"/>
                    <input type="hidden" id="ptNumber" name="ptNumber" value="${carlos:forHtmlAttribute(page.typed.ptNumber)}"/>
                    <output id="searchProblem"></output>
                </li>
                <li>
                    <label for="billingCode">Billing Code</label>
                    <input type="text" id="billingCode" name="billingCode" size="5" maxlength="6" required pattern=".*\S.*"
                           value="${carlos:forHtmlAttribute(page.typed.billingCode)}"/>
                </li>
                <li>
                    <label for="halfBilling">Unit</label>
                    <input type="text" id="halfBilling" name="halfBilling" size="3" maxlength="3" required
                           pattern="[12](\.\d?)?|0?\.(\d?[1-9]|[1-9]0)" title="0.1 - 2.9"
                           value="${empty page.typed ? '1.0' : carlos:forHtmlAttribute(page.typed.halfBilling)}"/>
                </li>
                <li>
                    <label for="dxCode1">DX Code</label>
                    <input type="text" id="dxCode1" name="dxCode1" size="4" maxlength="6" required pattern=".*\S.*"
                           value="${carlos:forHtmlAttribute(page.typed.dxCode1)}"/>
                </li>
                <li><button type="submit" id="addDemo">add</button></li>
            </ul>
        </div>

        <c:if test="${page.locked}">
            <div id="inputList">
                <table>
                    <tr>
                        <th colspan="5" scope="colgroup">
                            <span id="tableDate"><carlos:encode value="${page.date}"/></span>
                            <span id="tableName"><carlos:encode value="${page.providerName}"/></span>
                        </th>
                    </tr>
                    <tr class="bgLilac">
                        <th scope="col">HIN</th>
                        <th scope="col">Pt.Name</th>
                        <th scope="col">Service</th>
                        <th scope="col">Total</th>
                        <td></td>
                    </tr>
                    <%-- What looks like a mistake is marked, and the bill can still be sent. --%>
                    <c:forEach items="${page.bills}" var="bill">
                        <tr>
                            <td class="${empty bill.healthNumber ? 'errorStyle' : 'noErrorStyle'}"><carlos:encode value="${empty bill.healthNumber ? 'HIN not found!' : bill.healthNumber}"/></td>
                            <td><carlos:encode value="${bill.patient}"/></td>
                            <c:forEach items="${bill.services}" var="service">
                                <td class="${empty service.description ? 'errorStyle' : 'noErrorStyle'}"><carlos:encode value="${service.code}"/>:
                                    <carlos:encode value="${empty service.description ? 'Billing Code Not Found' : service.description}"/></td>
                            </c:forEach>
                            <td class="${bill.worthless ? 'errorStyle' : 'noErrorStyle'}"><fmt:formatNumber type="currency" currencySymbol="$" minFractionDigits="2" value="${bill.total}"/></td>
                            <td><button type="submit" form="removeBill" name="bill" value="${carlos:forHtmlAttribute(bill.number)}" class="link-button">remove</button></td>
                        </tr>
                    </c:forEach>
                </table>
            </div>
        </c:if>
    </div>
    <c:if test="${page.locked}">
        <div id="toolBar" class="bgLilac">
            <button type="submit" form="saveBills" id="submitList">Submit</button>
            <button type="button" id="cancelTrans" data-on-click="close-window">Cancel</button>
        </div>
    </c:if>
</form>
<form id="removeBill" action="${pageContext.request.contextPath}/quickBillingBCRemoveBill" method="post"></form>
<form id="saveBills" action="${pageContext.request.contextPath}/saveQuickBillingBC" method="post" data-on-submit="quickBilling.sendOnce"></form>
</body>
</html>
