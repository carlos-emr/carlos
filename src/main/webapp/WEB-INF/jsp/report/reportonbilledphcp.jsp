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
<%--
    PHCP billed-encounter report rendered from BilledPhcpReportViewModel prepared by
    BilledPhcpReportViewModelAssembler. Only unmapped diagnoses are highlighted gold.
    @since 2027-01-01
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" errorPage="/WEB-INF/jsp/error/errorpage.jsp" buffer="64kb" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="report.reportonbilledphcp.title"/></title>
        <carlos:stylesheet href="/css/receptionistapptstyle.css"/>
        <carlos:stylesheet href="/css/report-print.css"/>
        <carlos:stylesheet href="/share/calendar/calendar.css" media="all" title="win2k-cold-1"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/share/calendar/calendar.js" defer="defer"/>
        <c:choose>
            <c:when test="${page.calendarLang eq 'calendar-fr.js'}">
                <carlos:script src="/share/calendar/lang/calendar-fr.js" defer="defer"/>
            </c:when>
            <c:when test="${page.calendarLang eq 'calendar-es.js'}">
                <carlos:script src="/share/calendar/lang/calendar-es.js" defer="defer"/>
            </c:when>
            <c:when test="${page.calendarLang eq 'calendar-pl.js'}">
                <carlos:script src="/share/calendar/lang/calendar-pl.js" defer="defer"/>
            </c:when>
            <c:when test="${page.calendarLang eq 'calendar-pt.js'}">
                <carlos:script src="/share/calendar/lang/calendar-pt.js" defer="defer"/>
            </c:when>
            <c:otherwise>
                <carlos:script src="/share/calendar/lang/calendar-en.js" defer="defer"/>
            </c:otherwise>
        </c:choose>
        <carlos:script src="/share/calendar/calendar-setup.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/report/reportOnBilledPhcp.js" defer="defer"/>
    </head>
    <body bgproperties="fixed" topmargin="0" leftmargin="0" rightmargin="0" data-start="report.phcp">
    <fmt:message key="report.reportonbilledphcp.alertSelectItems" var="alertSelectItems"/>
    <fmt:message key="report.reportonbilledphcp.button.go" var="btnGoLabel"/>
    <fmt:message key="global.btnPrint" var="btnPrintLabel"/>
    <fmt:message key="global.btnExit" var="btnExitLabel"/>
    <table border="0" cellspacing="0" cellpadding="0" width="100%">
        <tr bgcolor="#486ebd">
            <th align="center" width="90%"><font face="Helvetica" color="#FFFFFF"><fmt:message key="report.reportonbilledphcp.header.report"/></font></th>
        </tr>
    </table>
    <form name="myform" class="report-print-hide"
          action="${pageContext.request.contextPath}/report/ViewReportonbilledphcp" method="post"
          data-on-submit="report.phcp.validate"
          data-alert-select-items="${carlos:forHtmlAttribute(alertSelectItems)}">
        <table width="100%" border="0" bgcolor="ivory" cellspacing="1" cellpadding="1">
            <tr bgcolor="lightsteelblue">
                <td><fmt:message key="report.reportonbilledphcp.label.code"/> <br>
                    <select name="codeType">
                        <option value=""><fmt:message key="report.reportonbilledphcp.option.code"/></option>
                        <option value="DxCode"><fmt:message key="report.reportonbilledphcp.option.dxCode"/></option>
                        <option value="ServiceCode"><fmt:message key="report.reportonbilledphcp.option.serviceCode"/></option>
                    </select>
                </td>
                <td nowrap>
                    <fmt:message key="report.reportonbilledphcp.label.start"/>
                    <input type="text" name="startDate" id="startDate" value="${carlos:forHtmlAttribute(page.startDate)}" size="10" readonly>
                    <img src="${pageContext.request.contextPath}/images/cal.gif" id="startDate_cal" alt="">
                    <fmt:message key="report.reportonbilledphcp.label.end"/>
                    <input type="text" name="endDate" id="endDate" value="${carlos:forHtmlAttribute(page.endDate)}" size="10" readonly>
                    <img src="${pageContext.request.contextPath}/images/cal.gif" id="endDate_cal" alt="">
                </td>
                <td>
                    <fmt:message key="report.reportonbilledphcp.label.provider"/>
                    <select name="providerNoDoctor">
                        <option value=""><fmt:message key="report.reportonbilledphcp.option.doctor"/></option>
                        <c:forEach var="provider" items="${page.doctors}">
                            <option value="${carlos:forHtmlAttribute(provider.providerNo)}"><carlos:encode value="${provider.displayName}"/></option>
                        </c:forEach>
                    </select>
                    <select name="providerNoResident">
                        <option value=""><fmt:message key="report.reportonbilledphcp.option.resident"/></option>
                        <c:forEach var="provider" items="${page.residents}">
                            <option value="${carlos:forHtmlAttribute(provider.providerNo)}"><carlos:encode value="${provider.displayName}"/></option>
                        </c:forEach>
                    </select>
                    <select name="providerNoNP">
                        <option value=""><fmt:message key="report.reportonbilledphcp.option.nurse"/></option>
                        <c:forEach var="provider" items="${page.nurses}">
                            <option value="${carlos:forHtmlAttribute(provider.providerNo)}"><carlos:encode value="${provider.displayName}"/></option>
                        </c:forEach>
                    </select>
                    <select name="providerNoSW">
                        <option value=""><fmt:message key="report.reportonbilledphcp.option.socialWorker"/></option>
                        <c:forEach var="provider" items="${page.socialWorkers}">
                            <option value="${carlos:forHtmlAttribute(provider.providerNo)}"><carlos:encode value="${provider.displayName}"/></option>
                        </c:forEach>
                    </select>
                </td>
                <td><input type="submit" name="submit" value="${carlos:forHtmlAttribute(btnGoLabel)}"></td>
            </tr>
        </table>
    </form>

    <c:if test="${page.hasReport}">
    <table border="0" cellspacing="0" cellpadding="0" width="100%">
        <tr bgcolor="#669999">
            <th align="left"><font face="Helvetica" color="white"><carlos:encode value="${page.providerDisplayName}"/> - <fmt:message key="report.reportonbilledphcp.header.patientVisitList"/></font></th>
            <th width="10%" nowrap class="report-print-hide">
                <input type="button" name="Button" value="${carlos:forHtmlAttribute(btnPrintLabel)}" data-on-click="print-page">
                <input type="button" name="Button" value="${carlos:forHtmlAttribute(btnExitLabel)}" data-on-click="close-window">
            </th>
        </tr>
    </table>
    <table border="0" cellspacing="0" cellpadding="0" width="100%">
        <tr>
            <td><fmt:message key="report.reportonbilledphcp.label.period"/> ( <carlos:encode value="${page.startDate}"/> ~ <carlos:encode value="${page.endDate}"/> )</td>
        </tr>
    </table>
    <table class="report-print-table report-print-wide" width="100%" border="1" bgcolor="#ffffff" cellspacing="0" cellpadding="0">
        <thead>
        <tr bgcolor="#CCCC99">
            <th colspan="2" width="10%">
                <c:choose>
                    <c:when test="${page.diagnosisMode}"><fmt:message key="report.reportonbilledphcp.header.dxCode"/></c:when>
                    <c:otherwise><fmt:message key="report.reportonbilledphcp.header.serviceCode"/></c:otherwise>
                </c:choose>
            </th>
            <th colspan="2" width="6%"><fmt:message key="report.reportonbilledphcp.header.total"/></th>
            <th colspan="2" width="6%"><fmt:message key="report.reportonbilledphcp.header.sexF"/></th>
            <th colspan="2" width="6%"><fmt:message key="report.reportonbilledphcp.header.sexM"/></th>
            <th colspan="2" width="6%"><fmt:message key="report.reportonbilledphcp.header.age0_1"/></th>
            <th colspan="2" width="6%"><fmt:message key="report.reportonbilledphcp.header.age2_11"/></th>
            <th colspan="2" width="6%"><fmt:message key="report.reportonbilledphcp.header.age12_20"/></th>
            <th colspan="2" width="6%"><fmt:message key="report.reportonbilledphcp.header.age21_34"/></th>
            <th colspan="2" width="6%"><fmt:message key="report.reportonbilledphcp.header.age35_50"/></th>
            <th colspan="2" width="6%"><fmt:message key="report.reportonbilledphcp.header.age51_64"/></th>
            <th colspan="2" width="6%"><fmt:message key="report.reportonbilledphcp.header.age65_70"/></th>
            <th colspan="2" width="6%"><fmt:message key="report.reportonbilledphcp.header.age71Plus"/></th>
        </tr>
        <tr align="center" bgcolor="#CCCC99">
            <td><fmt:message key="report.reportonbilledphcp.header.code"/></td>
            <td><fmt:message key="report.reportonbilledphcp.header.description"/></td>
            <c:forEach begin="1" end="11">
                <td><fmt:message key="report.reportonbilledphcp.header.pt"/></td>
                <td><fmt:message key="report.reportonbilledphcp.header.visit"/></td>
            </c:forEach>
        </tr>
        </thead>
        <tbody>
        <c:forEach var="row" items="${page.rows}">
            <c:choose>
                <c:when test="${row.categoryRow}">
                    <tr bgcolor="${carlos:forHtmlAttribute(row.rowColor)}">
                        <td colspan="24"><carlos:encode value="${row.categoryLabel}"/></td>
                    </tr>
                </c:when>
                <c:otherwise>
                    <tr bgcolor="${carlos:forHtmlAttribute(row.rowColor)}" align="center">
                        <td><carlos:encode value="${row.code}"/></td>
                        <td><carlos:encode value="${row.description}"/></td>
                        <c:forEach var="metric" items="${row.metrics}">
                            <td><carlos:encode value="${metric}"/></td>
                        </c:forEach>
                    </tr>
                </c:otherwise>
            </c:choose>
        </c:forEach>
        <tr bgcolor="#CCCC99">
            <th colspan="2" width="10%">
                <c:choose>
                    <c:when test="${page.diagnosisMode}"><fmt:message key="report.reportonbilledphcp.header.dxCode"/></c:when>
                    <c:otherwise><fmt:message key="report.reportonbilledphcp.header.serviceCode"/></c:otherwise>
                </c:choose>
            </th>
            <th colspan="2" width="6%"><fmt:message key="report.reportonbilledphcp.header.total"/></th>
            <th colspan="2" width="6%"><fmt:message key="report.reportonbilledphcp.header.sexF"/></th>
            <th colspan="2" width="6%"><fmt:message key="report.reportonbilledphcp.header.sexM"/></th>
            <th colspan="2" width="6%"><fmt:message key="report.reportonbilledphcp.header.age0_1"/></th>
            <th colspan="2" width="6%"><fmt:message key="report.reportonbilledphcp.header.age2_11"/></th>
            <th colspan="2" width="6%"><fmt:message key="report.reportonbilledphcp.header.age12_20"/></th>
            <th colspan="2" width="6%"><fmt:message key="report.reportonbilledphcp.header.age21_34"/></th>
            <th colspan="2" width="6%"><fmt:message key="report.reportonbilledphcp.header.age35_50"/></th>
            <th colspan="2" width="6%"><fmt:message key="report.reportonbilledphcp.header.age51_64"/></th>
            <th colspan="2" width="6%"><fmt:message key="report.reportonbilledphcp.header.age65_70"/></th>
            <th colspan="2" width="6%"><fmt:message key="report.reportonbilledphcp.header.age71Plus"/></th>
        </tr>
        <tr align="center" bgcolor="#CCCC99">
            <td><fmt:message key="report.reportonbilledphcp.header.code"/></td>
            <td><fmt:message key="report.reportonbilledphcp.header.description"/></td>
            <c:forEach begin="1" end="11">
                <td><fmt:message key="report.reportonbilledphcp.header.pt"/></td>
                <td><fmt:message key="report.reportonbilledphcp.header.visit"/></td>
            </c:forEach>
        </tr>
        <tr align="center">
            <td colspan="2" align="right"><fmt:message key="report.reportonbilledphcp.label.subTotal"/></td>
            <c:forEach var="subtotal" items="${page.subTotals}">
                <td><carlos:encode value="${subtotal}"/></td>
            </c:forEach>
        </tr>
        </tbody>
    </table>
    </c:if>
    </body>
</html>
