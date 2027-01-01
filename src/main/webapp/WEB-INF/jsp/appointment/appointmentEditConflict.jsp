<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
    This software is published under the GPL GNU General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU General Public License
    as published by the Free Software Foundation; either version 3
    of the License, or (at your option) any later version.

    What the addresses of the classic Edit Appointment form that write
    (appointment/UpdateRecord, DeleteRecord, CutRecord) and the group page
    (appointmentgrouprecords.jsp) answer to a stale form.

    The edit form carries the version of the appointment it was rendered from
    (AppointmentEditConflict.PARAMETER). When another user changed, cancelled or
    removed the appointment after the popup was opened, the write is refused
    before anything is archived or stored: the controller has already set HTTP 409
    and Cache-Control: no-store. This page says so, refreshes the day sheet
    behind the popup so it shows the current appointment, and offers to reopen
    the appointment as it is now.

    Request attributes (set by AppointmentEditConflict.refuse):
        appointmentConflictNo         (String, digits) - appointment to reopen; absent hides the button
        appointmentConflictProviderNo (String)         - provider of the popup, carried to the reopened form
    The page echoes nothing else the refused form posted.

    @since 2026-11-12
--%><%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/appointment/appointmentEditConflict.js" defer="defer"/>
    <title><fmt:message key="appointment.editConflict.title"/></title>
</head>
<body class="p-4">
<div class="alert alert-danger" role="alert" id="appointmentEditConflict" data-start="appointment.editConflict">
    <h5 class="alert-heading"><fmt:message key="appointment.editConflict.title"/></h5>
    <p><fmt:message key="appointment.editConflict.message"/></p>
    <p class="mb-0"><fmt:message key="appointment.editConflict.instructions"/></p>
</div>
<c:if test="${not empty appointmentConflictNo}">
    <%-- A link that carries only appointment_no is a supported way to open the edit form (#3729). --%>
    <c:set var="reopenUrl" value="${pageContext.request.contextPath}/appointment/editappointment?appointment_no=${carlos:forUriComponent(appointmentConflictNo)}"/>
    <c:if test="${not empty appointmentConflictProviderNo}">
        <c:set var="reopenUrl" value="${reopenUrl}&provider_no=${carlos:forUriComponent(appointmentConflictProviderNo)}"/>
    </c:if>
    <a class="btn btn-primary" id="appointmentEditConflictReopen" href="${carlos:forHtmlAttribute(reopenUrl)}">
        <fmt:message key="appointment.editConflict.btnReopen"/>
    </a>
</c:if>
<button type="button" class="btn btn-secondary" data-on-click="appointment.closeOrBack">
    <fmt:message key="global.btnClose"/>
</button>
</body>
</html>
