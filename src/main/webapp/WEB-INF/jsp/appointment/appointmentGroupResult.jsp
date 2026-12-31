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

    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
    This software is published under the GPL GNU General Public License.

    What an action on the Group Appointment page did (AppointmentGroupController). After a save, and again after a
    repeat of it, the day sheet behind the window is read again and the window closes. The browser keeps whichever
    answer arrives last, so both show the same page. It echoes nothing of the request.

    Model:
      stored - whether anything was stored

    @since 2026-12-31
--%><%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<c:choose>
    <c:when test="${stored}">
        <h1><fmt:message key="appointment.appointmentgrouprecords.msgAddSuccess"/></h1>
        <script>
            <%@ include file="refreshScheduleAndClose.jspf" %>
        </script>
    </c:when>
    <c:otherwise>
        <h1><fmt:message key="appointment.appointmentgrouprecords.msgAddFailure"/></h1>
    </c:otherwise>
</c:choose>
