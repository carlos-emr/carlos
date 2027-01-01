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
Use returnForm and returnItem request params and this page will fill in that input item on that page
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<c:set var="pickMode" value="${calendar.mode()}"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">

<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
    <title>CALENDAR</title>
    <carlos:script src="/js/global.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/billing/CA/BC/billingCalendarPopup.js" defer="defer"/>
</head>
<body bgcolor="ivory" data-start="billing.bc.calendarPopup">
<table BORDER="0" CELLPADDING="0" CELLSPACING="0" WIDTH="100%">
    <tr>
        <td BGCOLOR="#FFD7C4" width="50%" align="center"><a
                href="${pageContext.request.contextPath}/billing/CA/BC/ViewBillingCalendarPopup?year=${carlos:forUriComponent(calendar.year)}&amp;month=${carlos:forUriComponent(calendar.month)}&amp;delta=-1&amp;type=${carlos:forUriComponent(calendar.type)}&amp;returnForm=${carlos:forUriComponent(calendar.returnForm)}&amp;returnItem=${carlos:forUriComponent(calendar.returnItem)}">
            &nbsp;&nbsp;<img src="${pageContext.request.contextPath}/images/previous.gif" WIDTH="10"
                             HEIGHT="9" BORDER="0" ALT="View Last Month" vspace="2"> last
            month&nbsp;&nbsp; </a> <b><span class="title"><carlos:encode value="${calendar.year}"/>-<carlos:encode value="${calendar.month}"/></span></b>
            <a
                    href="${pageContext.request.contextPath}/billing/CA/BC/ViewBillingCalendarPopup?year=${carlos:forUriComponent(calendar.year)}&amp;month=${carlos:forUriComponent(calendar.month)}&amp;delta=1&amp;type=${carlos:forUriComponent(calendar.type)}&amp;returnForm=${carlos:forUriComponent(calendar.returnForm)}&amp;returnItem=${carlos:forUriComponent(calendar.returnItem)}">
                &nbsp;&nbsp;next month <img src="${pageContext.request.contextPath}/images/next.gif" WIDTH="10"
                                            HEIGHT="9" BORDER="0" ALT="View Next Month" vspace="2">&nbsp;&nbsp;</a></td>
    </tr>
</table>
<p>
<table width="100%" border="1" cellspacing="0" cellpadding="2"
       bgcolor="silver">
    <tr bgcolor="#FOFOFO" align="center">
        <td width="12.5%"><font FACE="VERDANA,ARIAL,HELVETICA" SIZE="2"
                                color="red">Sun</font></td>
        <td width="12.5%"><font FACE="VERDANA,ARIAL,HELVETICA" SIZE="2">Mon</font></td>
        <td width="12.5%"><font FACE="VERDANA,ARIAL,HELVETICA" SIZE="2">Tue</font></td>
        <td width="12.5%"><font FACE="VERDANA,ARIAL,HELVETICA" SIZE="2">Wed</font></td>
        <td width="12.5%"><font FACE="VERDANA,ARIAL,HELVETICA" SIZE="2">Thu</font></td>
        <td width="12.5%"><font FACE="VERDANA,ARIAL,HELVETICA" SIZE="2">Fri</font></td>
        <td width="12.5%"><font FACE="VERDANA,ARIAL,HELVETICA" SIZE="2"
                                color="green">Sat</font></td>
    </tr>

    <c:forEach var="week" items="${calendar.weeks}">
        <tr>
            <c:forEach var="day" items="${week}">
                <c:choose>
                    <c:when test="${day == 0}">
                        <td></td>
                    </c:when>
                    <c:otherwise>
                        <td align="center" bgcolor="#FBECF3"><a href="#"
                                                                data-on-click="billing.bc.calendarPopup.pick"
                                                                data-mode="${carlos:forHtmlAttribute(pickMode)}"
                                                                data-year="${carlos:forHtmlAttribute(calendar.year)}"
                                                                data-month="${carlos:forHtmlAttribute(calendar.month)}"
                                                                data-day="${carlos:forHtmlAttribute(day)}"
                                                                data-return-form="${carlos:forHtmlAttribute(calendar.returnForm)}"
                                                                data-return-item="${carlos:forHtmlAttribute(calendar.returnItem)}"><carlos:encode value="${day}"/></a></td>
                    </c:otherwise>
                </c:choose>
            </c:forEach>
        </tr>
    </c:forEach>

</table>
<table width="100%" border="0" cellspacing="0" cellpadding="0">
    <tr>
        <td>&nbsp;</td>
    </tr>
    <tr>
        <td bgcolor="#FFD7C4">
            <div align="center"><input type="button" name="Cancel"
                                       value=" Exit " data-on-click="close-window"></div>
        </td>
    </tr>
</table>

</body>
</html>
