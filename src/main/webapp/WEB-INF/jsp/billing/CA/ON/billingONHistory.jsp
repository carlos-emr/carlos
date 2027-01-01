<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
    Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.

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

    CARLOS EMR Project
    https://github.com/carlos-emr/carlos
--%>
<%--
  Purpose: Supports billingONHistory in the Ontario billing workflow.
  Expected request model data includes: historyModel.
  Keep request setup in the controller and use CARLOS encoding helpers
  for dynamic output rendered by the page.
--%>
<%--
    Ontario Billing History popup.

    Purpose: Displays all billing history records for a demographic in a DataTables-powered
    table with Bootstrap styling.

    Parameters:
        demographic_no  - Patient demographic number (required; name is resolved server-side)
        orderby         - Sort column (appointment_date) — unused, kept for URL compatibility
        displaymode     - Display mode (appt_history) — unused, kept for URL compatibility
        dboperation     - Database operation (appt_history) — unused, kept for URL compatibility

    @since 2006
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ page errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message var="msgOnUnbilledText" key="provider.appointmentProviderAdminDay.onUnbilled"/>
<fmt:message var="dtLanguageCode" key="global.i18n.datatablescode"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <meta charset="UTF-8">
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="billing.billingONHistory.title"/></title>
    <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
    <carlos:stylesheet href="/library/DataTables/DataTables-1.13.11/css/dataTables.bootstrap5.min.css" type="text/css"/>
    <carlos:stylesheet href="/css/carlosPage.css"/>
    <carlos:script src="/library/DataTables/DataTables-1.13.11/js/jquery.dataTables.min.js" defer="defer"/>
    <carlos:script src="/library/DataTables/DataTables-1.13.11/js/dataTables.bootstrap5.min.js" defer="defer"/>
    <carlos:script src="/share/javascript/carlosCsrfForm.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/billing/CA/ON/billingONHistory.js" defer="defer"/>
</head>
<body>

<c:if test="${historyModel.partial}">
    <div style="background:#fff3cd;color:#7a5b00;border:1px solid #d4a700;padding:8px;margin:4px 0;">
        <strong>Billing history may be incomplete.</strong>
        A loader error truncated this list &#8212; please refresh or contact admin before
        re-billing this patient.
    </div>
</c:if>

<c:if test="${historyModel.patientNameUnavailable}">
    <div style="background:#fff3cd;color:#7a5b00;border:1px solid #d4a700;padding:8px;margin:4px 0;">
        <strong>Patient name is temporarily unavailable.</strong>
        Confirm the demographic before acting on this history.
    </div>
</c:if>

<nav class="navbar navbar-dark bg-dark">
    <div class="container-fluid">
        <span class="navbar-brand"><fmt:message key="billing.billingONHistory.title"/></span>
        <span class="navbar-text text-white-50">
            <em><carlos:encode value="${historyModel.patientDisplayName}" context="html"/></em>
            &nbsp;(<carlos:encode value="${historyModel.demographicNo}" context="html"/>)
        </span>
    </div>
</nav>

<fmt:message var="msgBillingDisplay" key="billing.billingONHistory.titleBillingDisplay"/>
<fmt:message var="msgBillingCorrection" key="billing.billingONHistory.titleBillingCorrection"/>
<fmt:message var="msgEdit" key="billing.billingONHistory.btnEdit"/>
<fmt:message var="msgPrint" key="billing.billingONHistory.btnPrint"/>
<fmt:message var="msgUnbill" key="billing.billingONHistory.btnUnbill"/>

<div class="container-fluid mt-3"
     data-start="billing.history"
     data-confirm-unbill="${carlos:forHtmlAttribute(msgOnUnbilledText)}"
     data-unbill-address="${pageContext.request.contextPath}/billing/CA/ON/BillingDeleteNoAppt"
     data-demographic-no="${carlos:forHtmlAttribute(historyModel.demographicNo)}"
     data-dt-language-url="${pageContext.request.contextPath}/library/DataTables/i18n/${carlos:forUriComponent(dtLanguageCode)}.json">
    <table id="billingHistoryTable" class="table table-striped table-hover table-bordered">
        <thead>
            <tr>
                <th><fmt:message key="billing.billingONHistory.colInvoiceNo"/></th>
                <th><fmt:message key="billing.billingONHistory.colBillingDoctor"/></th>
                <th><fmt:message key="billing.billingONHistory.colApptDate"/></th>
                <th><fmt:message key="billing.billingONHistory.colBillType"/></th>
                <th><fmt:message key="billing.billingONHistory.colServiceCode"/></th>
                <th><fmt:message key="billing.billingONHistory.colDx"/></th>
                <th><fmt:message key="billing.billingONHistory.colBalance"/></th>
                <th><fmt:message key="billing.billingONHistory.colFee"/></th>
                <th><fmt:message key="billing.billingONHistory.colComments"/></th>
            </tr>
        </thead>
        <tbody>
        <c:forEach var="row" items="${historyModel.rows}">
            <tr>
                <td class="text-center">
                    <a href="${pageContext.request.contextPath}/billing/CA/ON/ViewBillingONDisplay?billing_no=${carlos:forUriComponent(row.invoiceId)}"
                       data-on-click="open-window"
                       data-window="billcorrection"
                       data-window-size="800x600"
                       title="${carlos:forHtmlAttribute(msgBillingDisplay)}"><carlos:encode value="${row.invoiceId}" context="html"/>
                    </a>

                    <c:if test="${row.canEdit}">
                        <a href="${pageContext.request.contextPath}/billing/CA/ON/BillingONCorrection?billing_no=${carlos:forUriComponent(row.invoiceId)}"
                           data-on-click="open-window"
                           data-window="billcorrection"
                           data-window-size="800x600"
                           title="${carlos:forHtmlAttribute(msgBillingCorrection)}"><carlos:encode value="${msgEdit}" context="html"/></a>
                    </c:if>

                    <a href="${pageContext.request.contextPath}/billing/CA/ON/ViewBillingON3rdInv?billingNo=${carlos:forUriComponent(row.invoiceId)}"
                       data-on-click="open-window"
                       data-window="billcorrection"
                       data-window-size="800x600"><carlos:encode value="${msgPrint}" context="html"/></a>
                </td>
                <td class="text-center"><carlos:encode value="${row.providerLastFirst}" context="html"/></td>
                <td class="text-center"><carlos:encode value="${row.billingDate}" context="html"/></td>
                <td class="text-center"><carlos:encode value="${row.billType}" context="html"/></td>
                <td class="text-center"><carlos:encode value="${row.serviceCode}" context="html"/></td>
                <td class="text-center"><carlos:encode value="${row.dx}" context="html"/></td>
                <td class="text-center">
                    <c:choose>
                        <c:when test="${row.balanceShown}"><carlos:encode value="${row.balance}" context="html"/></c:when>
                        <c:otherwise>&nbsp;</c:otherwise>
                    </c:choose>
                </td>
                <td class="text-center"><carlos:encode value="${row.total}" context="html"/></td>
                <td class="text-center">
                    <c:if test="${row.unbillLinkShown}">
                        <button type="button" class="link-button"
                                data-on-click="billing.history.unbill"
                                data-billing-no="${carlos:forHtmlAttribute(row.invoiceId)}"><carlos:encode value="${msgUnbill}" context="html"/></button>
                    </c:if>
                    <c:if test="${not row.unbillLinkShown}">&nbsp;</c:if>
                </td>
            </tr>
        </c:forEach>
        </tbody>
    </table>

    <div class="d-flex justify-content-between mt-3 mb-3">
        <button type="button" class="btn btn-secondary" data-on-click="go-back"><fmt:message key="billing.billingONHistory.btnBack"/></button>
        <button type="button" class="btn btn-primary" data-on-click="close-window"><fmt:message key="billing.billingONHistory.btnClose"/></button>
    </div>
</div>

</body>
</html>
