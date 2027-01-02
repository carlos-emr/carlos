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
    View for AppointmentBookingController.
    Renders the result of an appointment creation.

    Request attributes (set by the controller):
        success                  (Boolean) - true when appointment was persisted
        apptId                   (int) - newly created appointment ID
        printReceipt             (Boolean) - true when print receipt popup should open
        waitingListName          (String, optional) - name of the waiting list entry to prompt removal
        waitingListId            (Integer, optional) - waiting list entry ID
        waitingListDemographicNo (String, optional) - demographic no for waiting list removal

    @since 2026-04-05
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
    <c:set var="receiptUrl" value=""/>
    <c:if test="${success and printReceipt}">
        <c:set var="receiptUrl" value="${pageContext.request.contextPath}/appointment/printappointment?appointment_no=${carlos:forUriComponent(apptId)}"/>
    </c:if>
    <center data-start="appointment.addResult"
            data-success="${success ? 'true' : 'false'}"
            data-receipt-url="${carlos:forHtmlAttribute(receiptUrl)}">
        <table border="0" cellspacing="0" cellpadding="0" width="90%">
            <tr bgcolor="#486ebd">
                <th align="CENTER"><font face="Helvetica" color="#FFFFFF">
                    <fmt:message key="appointment.addappointment.msgMainLabel"/></font></th>
            </tr>
        </table>

        <%-- Waiting list removal prompt, only for a list the booked patient is on. Read from the
             request: the waiting-list page leaves the list it last showed in the session under
             the same name, which offered to remove this patient from a list they are not on
             (issue #4673). --%>
        <c:if test="${not empty requestScope.waitingListName}">
            <form name="updateWLFrm" method="post"
                  action="${pageContext.request.contextPath}/waitinglist/RemoveFromWaitingList"
                  data-waiting-list-prefix="Click OK to remove patient from the waiting list: "
                  data-waiting-list-name="${carlos:forHtmlAttribute(requestScope.waitingListName)}">
                <input type="hidden" name="listId" value="${carlos:forHtmlAttribute(requestScope.waitingListId)}"/>
                <input type="hidden" name="demographicNo" value="${carlos:forHtmlAttribute(requestScope.waitingListDemographicNo)}"/>
            </form>
        </c:if>

        <c:choose>
            <c:when test="${success}">
                <p>
                <h1><fmt:message key="appointment.addappointment.msgAddSuccess"/></h1>
            </c:when>
            <c:otherwise>
                <p>
                <h1><fmt:message key="appointment.addappointment.msgAddFailure"/></h1>
            </c:otherwise>
        </c:choose>

        <p></p>
        <hr width="90%"/>
        <form>
            <input type="button" value="<fmt:message key="global.btnClose"/>" data-on-click="appointment.refreshAndClose">
        </form>
    </center>
    </body>
</html>
