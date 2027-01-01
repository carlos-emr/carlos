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
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="global.javascript.calendar" var="calendarLang"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
    <title>Billing Report</title>
    <carlos:stylesheet href="/share/calendar/calendar.css" media="all" title="win2k-cold-1"/>
    <carlos:stylesheet href="/share/css/extractedFromPages.css" media="all"/>
    <carlos:script src="/share/calendar/calendar.js" defer="defer"/>
    <c:choose>
        <c:when test="${calendarLang == 'calendar-fr.js'}">
            <carlos:script src="/share/calendar/lang/calendar-fr.js" defer="defer"/>
        </c:when>
        <c:when test="${calendarLang == 'calendar-es.js'}">
            <carlos:script src="/share/calendar/lang/calendar-es.js" defer="defer"/>
        </c:when>
        <c:when test="${calendarLang == 'calendar-pl.js'}">
            <carlos:script src="/share/calendar/lang/calendar-pl.js" defer="defer"/>
        </c:when>
        <c:when test="${calendarLang == 'calendar-pt.js'}">
            <carlos:script src="/share/calendar/lang/calendar-pt.js" defer="defer"/>
        </c:when>
        <c:otherwise>
            <carlos:script src="/share/calendar/lang/calendar-en.js" defer="defer"/>
        </c:otherwise>
    </c:choose>
    <carlos:script src="/share/calendar/calendar-setup.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/billing/CA/BC/billingAccountReports.js" defer="defer"/>
</head>
<body bgcolor="#FFFFFF" text="#000000" leftmargin="0" rightmargin="0" topmargin="10">
<table width="100%" border="1" align="center" cellpadding="0" cellspacing="0">
    <tr>
        <td>
            <table width="100%" border="1" cellspacing="0" cellpadding="0">
                <tr bgcolor="#FFFFFF">
                    <td>
                        <div align="right">
                            <a href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/oscarReport/ViewManageProvider?action=billingreport"
                               target="_blank" rel="noopener"
                               data-on-click="open-window" data-window="attachment" data-window-size="720x700">
                                <font face="Arial, Helvetica, sans-serif" size="1">Manage Provider List</font>
                            </a>
                        </div>
                    </td>
                </tr>
            </table>
            <table width="100%" border="0" cellspacing="0" cellpadding="0">
                <tr bgcolor="#000000">
                    <td height="40" width="10%"></td>
                    <td width="90%" align="left">
                        <p><font face="Verdana, Arial, Helvetica, sans-serif" color="#FFFFFF"><b><font
                                face="Arial, Helvetica, sans-serif" size="4">Billing Reports</font></b></font></p>
                    </td>
                    <td nowrap="nowrap" valign="bottom"><font
                            face="Verdana, Arial, Helvetica, sans-serif" color="#FFFFFF">
                        <b><carlos:encode value="${accountReportsPage.today}"/></b></font></td>
                </tr>
            </table>
            <form action="${pageContext.request.contextPath}/billing/CA/BC/createBillingReportAction" method="post"
                  data-start="billing.bc.accountReports">
                <table width="100%" border="0" bgcolor="#EEEEFF">
                    <tr>
                        <td width="34%"><font face="Verdana, Arial, Helvetica, sans-serif" size="2" color="#333333">
                            <b>Select Payee</b></font></td>
                        <td width="66%" class="bCellData"><font face="Verdana, Arial, Helvetica, sans-serif" size="2" color="#333333">
                            <b><select name="selPayee" size="1" id="selPayee">
                                <option value="ALL">All Payees</option>
                                <c:forEach var="provider" items="${accountReportsPage.providers}">
                                    <option value="${carlos:forHtmlAttribute(provider.providerNo)}"><carlos:encode value="${provider.lastName}"/> , <carlos:encode value="${provider.firstName}"/></option>
                                </c:forEach>
                            </select></b></font></td>
                    </tr>
                    <tr>
                        <td><font face="Verdana, Arial, Helvetica, sans-serif" size="2" color="#333333">
                            <b>Select Provider</b></font></td>
                        <td class="bCellData"><select name="selProv" id="select">
                            <option value="ALL">All Providers</option>
                            <c:forEach var="provider" items="${accountReportsPage.providers}">
                                <option value="${carlos:forHtmlAttribute(provider.providerNo)}"><carlos:encode value="${provider.lastName}"/> , <carlos:encode value="${provider.firstName}"/></option>
                            </c:forEach>
                        </select></td>
                    </tr>
                    <tr>
                        <td><font color="#333333" size="2" face="Verdana, Arial, Helvetica, sans-serif">
                            <b>Select Account</b></font></td>
                        <td class="bCellData"><select name="selAccount" id="select2">
                            <option value="ALL">All Accounts</option>
                            <c:forEach var="provider" items="${accountReportsPage.providers}">
                                <option value="${carlos:forHtmlAttribute(provider.providerNo)}"><carlos:encode value="${provider.lastName}"/> , <carlos:encode value="${provider.firstName}"/></option>
                            </c:forEach>
                        </select></td>
                    </tr>
                    <tr>
                        <td><font face="Verdana, Arial, Helvetica, sans-serif" size="2" color="#333333">
                            <b>Report Type</b></font></td>
                        <td class="bCellData"><select name="repType" data-on-change="billing.bc.accountReports.repTypeChange">
                            <option value="REP_INVOICE">Invoice</option>
                            <option value="REP_REJ">Rejection</option>
                            <option value="REP_ACCOUNT_REC">Accounts Receivable</option>
                            <option value="REP_WO">Write-Off</option>
                            <option value="REP_PAYREF">Payments and Refunds(Cash)</option>
                            <option value="REP_PAYREF_SUM">Payments and Refunds Summary</option>
                        </select></td>
                    </tr>
                    <tr>
                        <td><font face="Verdana, Arial, Helvetica, sans-serif" size="2" color="#333333">
                            <strong>Date Range</strong></font></td>
                        <td class="bCellData">
                            <table width="100%" border="0" cellspacing="0" cellpadding="0">
                                <tr>
                                    <td><font size="1" face="Arial, Helvetica, sans-serif">
                                        <a href="#" id="hlSDate" data-on-click="billing.bc.accountReports.noop">Start Date :</a></font></td>
                                    <td><input type="text" name="xml_vdate" id="xml_vdate"
                                               value="${carlos:forHtmlAttribute(param.xml_vdate)}" readonly="readonly">
                                        <a href="#" data-on-click="billing.bc.accountReports.clearField" data-field="xml_vdate">clear</a></td>
                                </tr>
                                <tr>
                                    <td><font size="1" face="Arial, Helvetica, sans-serif">
                                        <a href="#" id="hlADate" data-on-click="billing.bc.accountReports.noop">End Date :</a></font></td>
                                    <td><input type="text" name="xml_appointment_date" id="xml_appointment_date"
                                               value="${carlos:forHtmlAttribute(param.xml_appointment_date)}" readonly="readonly">
                                        <a href="#" data-on-click="billing.bc.accountReports.clearField" data-field="xml_appointment_date">clear</a></td>
                                </tr>
                            </table>
                        </td>
                    </tr>
                    <tr>
                        <td><font face="Verdana, Arial, Helvetica, sans-serif" size="2" color="#333333">
                            <strong>Document Format</strong></font></td>
                        <td class="bCellData"><font face="Verdana, Arial, Helvetica, sans-serif" size="2" color="#333333">
                            <strong><select name="docFormat" id="select3">
                                <option value="pdf">PDF</option>
                                <option value="csv">Spread Sheet</option>
                            </select></strong></font></td>
                    </tr>
                    <tr>
                        <td><font face="Verdana, Arial, Helvetica, sans-serif" size="2" color="#333333">
                            <strong>Insurer</strong></font></td>
                        <td class="bCellData">
                            <table width="100%">
                                <tr>
                                    <td class="bCellData"><input name="showMSP" type="checkbox" value="true" checked="checked"/> MSP</td>
                                    <td class="bCellData"><input name="showWCB" type="checkbox" value="true" checked="checked"/> WCB</td>
                                    <td class="bCellData"><input name="showPRIV" type="checkbox" value="true" checked="checked"/> Private</td>
                                    <td class="bCellData"><input name="showICBC" type="checkbox" value="true" checked="checked"/> ICBC</td>
                                </tr>
                            </table>
                        </td>
                    </tr>
                    <tr>
                        <td colspan="2">
                            <div align="center"><font color="#333333" size="2" face="Verdana, Arial, Helvetica, sans-serif">
                                <span class="bCellData"><input type="hidden" name="verCode" value="V03"/></span>
                                <input type="submit" name="Submit" value="Create Report">
                            </font></div>
                        </td>
                    </tr>
                </table>
            </form>
        </td>
    </tr>
</table>
</body>
</html>
