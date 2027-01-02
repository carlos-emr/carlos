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
    Date-picker popup for measurement report forms.
    Date parameter validation (DEF-054) and month grid assembly live in ReportCalendarPopupViewModelAssembler.
    @since 2027-01-01
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/report/reportCalendarPopup.js" defer="defer"/>
        <title><fmt:message key="billing.billingCalendarPopup.title"/></title>
    </head>
    <body bgcolor="ivory" data-start="report.calendarPopup">
    <table border="0" cellpadding="0" cellspacing="0" width="100%">
        <tr>
            <td bgcolor="#FFD7C4" width="50%" align="center">
                <a href="${pageContext.request.contextPath}/oscarReport/ViewOscarReportCalendarPopup?year=${carlos:forUriComponent(page.year)}&amp;month=${carlos:forUriComponent(page.month)}&amp;delta=-1&amp;type=${carlos:forUriComponent(page.fieldType)}&amp;form=${carlos:forUriComponent(page.formName)}">
                    &nbsp;&nbsp;<img src="${pageContext.request.contextPath}/images/previous.gif" width="10" height="9"
                                     border="0" alt="View Last Month" vspace="2"> <fmt:message key="billing.billingCalendarPopup.btnLast"/>&nbsp;&nbsp;
                </a>
                <b><span class="title"><carlos:encode value="${page.year}"/>-<carlos:encode value="${page.month}"/></span></b>
                <a href="${pageContext.request.contextPath}/oscarReport/ViewOscarReportCalendarPopup?year=${carlos:forUriComponent(page.year)}&amp;month=${carlos:forUriComponent(page.month)}&amp;delta=1&amp;type=${carlos:forUriComponent(page.fieldType)}&amp;form=${carlos:forUriComponent(page.formName)}">
                    &nbsp;&nbsp;<fmt:message key="billing.billingCalendarPopup.btnNext"/>
                    <img src="${pageContext.request.contextPath}/images/next.gif" width="10" height="9" border="0"
                         alt="View Next Month" vspace="2">&nbsp;&nbsp;
                </a>
            </td>
        </tr>
    </table>
    <p>
    <table width="100%" border="1" cellspacing="0" cellpadding="2" bgcolor="silver">
        <tr bgcolor="#F0F0F0" align="center">
            <td width="12.5%"><font face="VERDANA,ARIAL,HELVETICA" size="2" color="red"><fmt:message key="billing.billingCalendarPopup.msgSun"/></font></td>
            <td width="12.5%"><font face="VERDANA,ARIAL,HELVETICA" size="2"><fmt:message key="billing.billingCalendarPopup.msgMon"/></font></td>
            <td width="12.5%"><font face="VERDANA,ARIAL,HELVETICA" size="2"><fmt:message key="billing.billingCalendarPopup.msgTue"/></font></td>
            <td width="12.5%"><font face="VERDANA,ARIAL,HELVETICA" size="2"><fmt:message key="billing.billingCalendarPopup.msgWed"/></font></td>
            <td width="12.5%"><font face="VERDANA,ARIAL,HELVETICA" size="2"><fmt:message key="billing.billingCalendarPopup.msgThu"/></font></td>
            <td width="12.5%"><font face="VERDANA,ARIAL,HELVETICA" size="2"><fmt:message key="billing.billingCalendarPopup.msgFri"/></font></td>
            <td width="12.5%"><font face="VERDANA,ARIAL,HELVETICA" size="2" color="green"><fmt:message key="billing.billingCalendarPopup.msgSat"/></font></td>
        </tr>
        <c:forEach var="week" items="${page.weeks}">
            <tr>
                <c:forEach var="day" items="${week}">
                    <c:choose>
                        <c:when test="${day == 0}">
                            <td></td>
                        </c:when>
                        <c:otherwise>
                            <td align="center" bgcolor="#FBECF3">
                                <a href="#"
                                   data-on-click="report.calendarPopup.pick"
                                   data-form="${carlos:forHtmlAttribute(page.formName)}"
                                   data-field="${carlos:forHtmlAttribute(page.fieldType)}"
                                   data-year="${carlos:forHtmlAttribute(page.year)}"
                                   data-month="${carlos:forHtmlAttribute(page.month)}"
                                   data-day="${carlos:forHtmlAttribute(day)}"><carlos:encode value="${day}"/></a>
                            </td>
                        </c:otherwise>
                    </c:choose>
                </c:forEach>
            </tr>
        </c:forEach>
    </table>
    <fmt:message key="billing.billingCalendarPopup.btnExit" var="btnExitLabel"/>
    <table width="100%" border="0" cellspacing="0" cellpadding="0">
        <tr>
            <td>&nbsp;</td>
        </tr>
        <tr>
            <td bgcolor="#FFD7C4">
                <div align="center">
                    <input type="button" name="Cancel"
                           value=" ${carlos:forHtmlAttribute(btnExitLabel)} "
                           data-on-click="close-window">
                </div>
            </td>
        </tr>
    </table>
    </body>
</html>
