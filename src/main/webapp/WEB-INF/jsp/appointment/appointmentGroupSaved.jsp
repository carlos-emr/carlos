<%--
    SPDX-License-Identifier: GPL-3.0-or-later
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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

    "groupSaved" result of appointment/appointmentgrouprecords (the Group
    Appointment page), answered by ViewAppointmentSelfPost2Action to a repeat of
    a rendering whose group action (Add Group Appointment, Group Update, Group
    Cancel or Group Delete) already saved: a double click, a re-click while a
    slow save was out, or a reload of the result. The page's one-time submission
    token (FormSubmissionGuard, see AppointmentGroupSubmission) was spent by the
    first press, so this request wrote nothing.

    The browser keeps whichever response arrives last, often this one, so this is
    the same page the first save ended on in appointmentgrouprecords.jsp: the
    success message, a refresh of the day sheet behind the popup, and the popup
    closing. It echoes no request data.

    @since 2026-11-13
--%><%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<h1><fmt:message key="appointment.appointmentgrouprecords.msgAddSuccess"/></h1>
<script LANGUAGE="JavaScript">
    <%@ include file="refreshScheduleAndClose.jspf" %>
</script>
