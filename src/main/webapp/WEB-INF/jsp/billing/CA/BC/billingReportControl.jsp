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
    billingReportControl.jsp - British Columbia billing report selection and results.
    Features: provider/date filters and independent, default-off No-Show and
    Cancelled opt-ins for unbilled appointments. Lowercase custom statuses remain eligible.
    Request parameters: reportAction, providerview, xml_vdate, xml_appointment_date,
    includeNoShow and includeCancelled. Each status opt-in requires one true value;
    missing or repeated values preserve the exclusion default.
    @since 2026-09-26 (status opt-ins)
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="billing.bc.report.billed" var="billedLabel"/>
<fmt:message key="billing.bc.report.unsettled" var="unsettledLabel"/>
<fmt:message key="billing.unbilled.label" var="unbilledFilterLabel"/>
<fmt:message key="billing.unbilled.includeNoShow" var="includeNoShowLabel"/>
<fmt:message key="billing.unbilled.includeCancelled" var="includeCancelledLabel"/>
<c:set var="control" value="${billingReportControlModel}"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
    <title>Billing Report</title>
    <carlos:script src="/js/global.js" defer="defer"/>
    <carlos:script src="/share/javascript/carlosCsrfForm.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/billing/CA/BC/billingReportControl.js" defer="defer"/>
</head>

<body bgcolor="#FFFFFF" text="#000000" leftmargin="0" rightmargin="0"
      topmargin="10">
<table width="100%" border="0" cellspacing="0" cellpadding="0">
    <tr bgcolor="#FFFFFF">
        <td align="right"><a href="${pageContext.request.contextPath}/oscarReport/ViewManageProvider?action=billingreport"
                             data-on-click="open-window"
                             data-window="manageProvider"
                             data-window-size="720x700"><span
                style="font-family: Arial, Helvetica, sans-serif; font-size: xx-small">Manage Provider
            List </span></a></td>
    </tr>
</table>
<table width="100%" border="0" cellspacing="0" cellpadding="0">
    <tr bgcolor="#000000">
        <td height="40" width="10%"></td>
        <td width="90%" align="left">
            <p><font face="Verdana, Arial, Helvetica, sans-serif"
                     color="#FFFFFF"><b><font
                    face="Arial, Helvetica, sans-serif" size="4">CARLOS <font
                    size="3">Billing</font></font></b></font></p>
        </td>
    </tr>
</table>

<table width="100%" border="0" bgcolor="#EEEEFF">
    <form name="serviceform" method="get" action="${pageContext.request.contextPath}/billing/CA/BC/ViewBillingReportControl">
        <tr>
            <td width="30%" align="right"><font size="2" color="#333333"
                                                face="Verdana, Arial, Helvetica, sans-serif"> <input
                    type="radio" name="reportAction" id="reportUnbilled" value="unbilled"
                ${control.reportAction eq 'unbilled' ? 'checked' : ''}> <label for="reportUnbilled">Unbilled</label> <input
                    type="radio" name="reportAction" id="reportBilled" value="billed"
                ${control.reportAction eq 'billed' ? 'checked' : ''}> <label for="reportBilled"><carlos:encode value="${billedLabel}"/></label> <input
                    type="radio" name="reportAction" id="reportUnsettled" value="unsettled"
                ${control.reportAction eq 'unsettled' ? 'checked' : ''}> <label for="reportUnsettled"><carlos:encode value="${unsettledLabel}"/></label></font></td>
            <td width="50%">
                <div align="right"></div>
                <div align="center"><font
                        face="Verdana, Arial, Helvetica, sans-serif" size="2" color="#333333"><b>Select
                    provider </b></font> <select name="providerview">
                    <c:forEach var="providerOption" items="${control.providerOptions}">
                        <option value="${carlos:forHtmlAttribute(providerOption.providerNo)}"
                                ${control.providerView eq providerOption.providerNo ? 'selected' : ''}><carlos:encode value="${providerOption.lastName}"/>,
                            <carlos:encode value="${providerOption.firstName}"/>
                        </option>
                    </c:forEach>
                </select></div>
            </td>
            <td width="20%"><font color="#333333" size="2"
                                  face="Verdana, Arial, Helvetica, sans-serif"> <input
                    type="hidden" name="verCode" value="V03"> <input
                    type="submit" name="Submit" value="Create Report"> </font></td>
        </tr>
        <tr>
            <td width="19%">
                <div align="right"><input type="button" name="print"
                                          value="Print" data-on-click="print-page"> <font color="#003366"><font
                        face="Arial, Helvetica, sans-serif" size="2"><b> <font
                        color="#333333">Service Date-Range</font></b></font></font></div>
            </td>
            <td width="41%">
                <div align="center"><input type="text" name="xml_vdate"
                                           value="${carlos:forHtmlAttribute(control.xmlVdate)}"> <font size="1"
                                                                         face="Arial, Helvetica, sans-serif"><a href="${pageContext.request.contextPath}/billing/CA/BC/ViewBillingCalendarPopup?type=&amp;returnItem=xml_vdate&amp;returnForm=serviceform&amp;year=${carlos:forUriComponent(control.curYear)}&amp;month=${carlos:forUriComponent(control.curMonth)}"
                                                                                                                data-on-click="open-window"
                                                                                                                data-window="calendarPopup"
                                                                                                                data-window-size="300x300">Begin:</a></font>
                </div>
            </td>
            <td width="40%"><input type="text" name="xml_appointment_date"
                                   value="${carlos:forHtmlAttribute(control.xmlAppointmentDate)}"> <font size="1"
                                                                            face="Arial, Helvetica, sans-serif"><a
                    href="${pageContext.request.contextPath}/billing/CA/BC/ViewBillingCalendarPopup?type=&amp;returnItem=xml_appointment_date&amp;returnForm=serviceform&amp;year=${carlos:forUriComponent(control.curYear)}&amp;month=${carlos:forUriComponent(control.curMonth)}"
                    data-on-click="open-window"
                    data-window="calendarPopup"
                    data-window-size="300x300">End:</a></font>
            </td>
        </tr>
        <tr>
            <%-- Unbilled report only: No-Show / Cancelled visits stay excluded unless
                 opted in (issue #3960; filter UI from open-osp/Open-O PR #134/#186). --%>
            <td style="width:30%;text-align:right;font-size:small;color:#333;font-family:Verdana,Arial,Helvetica,sans-serif">
                <b><carlos:encode value="${unbilledFilterLabel}"/>:</b>
                <label><input type="checkbox" name="includeNoShow" value="true"
                    ${control.includeNoShow ? 'checked' : ''}><carlos:encode value="${includeNoShowLabel}"/></label>
                <label><input type="checkbox" name="includeCancelled" value="true"
                    ${control.includeCancelled ? 'checked' : ''}><carlos:encode value="${includeCancelledLabel}"/></label>
            </td>
            <td></td>
            <td></td>
        </tr>
    </form>
</table>
<c:choose>
    <c:when test="${empty control.reportAction}">
        <p>&nbsp;</p>
    </c:when>
    <c:when test="${control.reportAction eq 'unbilled'}">
        <%@ include file="billingReport_unbilled.jspf" %>
    </c:when>
    <c:when test="${control.reportAction eq 'billed'}">
        <%@ include file="billingReport_billed.jspf" %>
    </c:when>
    <c:when test="${control.reportAction eq 'unsettled'}">
        <%@ include file="billingReport_unsettled.jspf" %>
    </c:when>
    <c:when test="${control.reportAction eq 'billob'}">
        <%@ include file="billingReport_billob.jspf" %>
    </c:when>
    <c:when test="${control.reportAction eq 'flu'}">
        <%@ include file="billingReport_flu.jspf" %>
    </c:when>
</c:choose>

</body>
</html>
