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
    View for AppointmentCardController#addAndPrint.
    Displays the result of saving an appointment and triggers the day-sheet print preview popup.

    Model:
        page (AppointmentAddPrintViewModel) - saved flag, providerNo, and appointmentDate

    @since 2027-01-01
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
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/appointment/appointmentResult.js" defer="defer"/>
    </head>
    <body>
    <center>
        <table border="0" cellspacing="0" cellpadding="0" width="90%">
            <tr bgcolor="#486ebd">
                <th align="CENTER"><font face="Helvetica" color="#FFFFFF">
                    <fmt:message key="appointment.addappointment.msgMainLabel"/></font></th>
            </tr>
        </table>
        <c:choose>
            <c:when test="${page.saved}">
                <c:set var="daySheetUrl" value="${pageContext.request.contextPath}/report/ViewReportdaysheet?dsmode=new&provider_no=${carlos:forUriComponent(page.providerNo)}&sdate=${carlos:forUriComponent(page.appointmentDate)}"/>
                <p>
                <h1 data-start="appointment.addPrintResult"
                    data-day-sheet-url="${carlos:forHtmlAttribute(daySheetUrl)}"><fmt:message key="appointment.addappointment.msgAddSuccess"/></h1>
            </c:when>
            <c:otherwise>
                <p>
                <h1><fmt:message key="appointment.addappointment.msgAddFailure"/></h1>
            </c:otherwise>
        </c:choose>
        <p></p>
        <hr width="90%"/>
        <form>
            <input type="button" value="<fmt:message key="global.btnClose"/>" data-on-click="close-window">
        </form>
    </center>
    </body>
</html>
