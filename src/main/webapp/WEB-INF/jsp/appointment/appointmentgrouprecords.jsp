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
    View for AppointmentGroupController#show.
    Lists group providers for the selected appointment slot so bookings can be added, updated,
    cancelled, or deleted together.

    Model:
        group  (String)                    - logged-in provider's group number
        slot   (AppointmentGroupSlot)      - date, times, and provider rows for the slot
        stored (Boolean)                   - true when editing an existing appointment
        page   (AppointmentGroupViewModel) - submission guard token, version prefix, formatted name, forwarded fields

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
        <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
        <carlos:stylesheet href="/css/carlosPage.css"/>
        <carlos:stylesheet href="/css/appointment/appointmentgrouprecords.css"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/appointment/appointmentgrouprecords.js" defer="defer"/>
        <title><fmt:message key="appointment.appointmentgrouprecords.title"/></title>
    </head>

    <body>
    <div class="container-fluid p-3">

        <div class="page-header-bar">
            <h4 class="page-header-title">
                <svg xmlns="http://www.w3.org/2000/svg" width="18" height="18" fill="currentColor" viewBox="0 0 16 16" class="page-header-icon">
                    <path d="M7 14s-1 0-1-1 1-4 5-4 5 3 5 4-1 1-1 1zm4-6a3 3 0 1 0 0-6 3 3 0 0 0 0 6m-5.784 6A2.24 2.24 0 0 1 5 13c0-1.355.68-2.75 1.936-3.72A6.3 6.3 0 0 0 5 9c-4 0-5 3-5 4s1 1 1 1zM4.5 8a2.5 2.5 0 1 0 0-5 2.5 2.5 0 0 0 0 5"/>
                </svg>
                &nbsp;<fmt:message key="appointment.appointmentgrouprecords.msgLabel"/>
            </h4>
        </div>

    <%-- The Enter key in a check box would press the first button: nothing is booked, changed or removed that way. --%>
    <form name="groupappt" method="POST"
          data-on-keydown="appointmentGroup.blockEnter"
          action="${pageContext.request.contextPath}/appointment/appointmentgrouprecordsAdd">
        <%-- One save per rendering (FormSubmissionGuard): a repeat of a saved group action ends as that save did. --%>
        <input type="hidden" name="${carlos:forHtmlAttribute(page.submissionParameter)}"
               value="${carlos:forHtmlAttribute(page.submissionToken)}">

        <c:forEach var="field" items="${page.forwardedFields}">
            <input type="hidden" name="${carlos:forHtmlAttribute(field.name)}" value="${carlos:forHtmlAttribute(field.value)}">
        </c:forEach>

        <div class="d-flex justify-content-between align-items-center bg-light border rounded p-2 mb-2">
            <div class="d-flex align-items-center gap-2">
                <span class="badge bg-secondary"><carlos:encode value="${slot.date}"/></span>
                <span class="badge bg-info text-dark"><carlos:encode value="${slot.start}"/> - <carlos:encode value="${slot.end}"/></span>
                <span class="fw-bold"><carlos:encode value="${page.slotName}"/></span>
            </div>
            <span class="badge bg-primary"><fmt:message key="appointment.appointmentgrouprecords.legendGroup"/> <carlos:encode value="${group}"/></span>
        </div>

        <div class="d-flex gap-3 mb-2 small">
            <span><span class="d-inline-block border rounded px-2 me-1 provider-current">&nbsp;</span> <fmt:message key="appointment.appointmentgrouprecords.legendCurrentProvider"/></span>
            <span><span class="d-inline-block border rounded px-2 me-1 provider-available">&nbsp;</span> <fmt:message key="appointment.appointmentgrouprecords.legendAvailable"/></span>
            <span><span class="d-inline-block border rounded px-2 me-1 provider-unavailable">&nbsp;</span> <fmt:message key="appointment.appointmentgrouprecords.legendUnavailable"/></span>
        </div>

        <table class="table table-sm table-bordered mb-0">
            <thead class="table-light">
            <tr>
                <th style="width:30%"><fmt:message key="appointment.appointmentgrouprecords.msgProviderName"/></th>
                <th style="width:11%" class="text-center"><fmt:message key="appointment.appointmentgrouprecords.msgFirstAppointment"/></th>
                <th style="width:11%" class="text-center"><fmt:message key="appointment.appointmentgrouprecords.msgSecondAppointment"/></th>
                <th style="width:48%"><fmt:message key="appointment.appointmentgrouprecords.msgExistedAppointment"/></th>
            </tr>
            </thead>
            <tbody>
            <c:forEach var="line" items="${slot.lines}" varStatus="row">
            <c:set var="current" value="${line.provider.providerNo eq param.provider_no}"/>
            <c:set var="own" value="${line.own()}"/>
            <tr class="${current ? 'provider-current' : line.available ? 'provider-available' : 'provider-unavailable'}">
                <td class="text-end"><carlos:encode value="${line.provider.formattedName}"/></td>
                <td class="text-center">
                    <input type="checkbox" class="form-check-input" name="one${row.count}" value="${row.count}"
                           ${(stored ? line.bookedForThePatient() : current) ? 'checked' : ''}
                           data-on-click="appointmentGroup.toggleExclusive">
                    <input type="hidden" name="provider_no${row.count}" value="${carlos:forHtmlAttribute(line.provider.providerNo)}">
                    <input type="hidden" name="last_name${row.count}" value="${carlos:forHtmlAttribute(line.provider.lastName)}">
                    <input type="hidden" name="first_name${row.count}" value="${carlos:forHtmlAttribute(line.provider.firstName)}">
                    <c:if test="${not empty own}">
                    <input type="hidden" name="appointment_no${row.count}" value="${carlos:forHtmlAttribute(own.appointmentNo)}">
                    <%-- The version this row was listed at; a group edit refuses a row changed since. --%>
                    <input type="hidden" name="${carlos:forHtmlAttribute(page.versionParameterPrefix)}${row.count}"
                           value="${carlos:forHtmlAttribute(own.version)}">
                    </c:if>
                </td>
                <td class="text-center">
                    <input type="checkbox" class="form-check-input" name="two${row.count}" value="${row.count}"
                           ${line.bookedWithoutPatient() ? 'checked' : ''}
                           data-on-click="appointmentGroup.toggleExclusive">
                </td>
                <td>
                    <%-- A dot before the name marks a booking without the record of a patient. --%>
                    <c:forEach var="booking" items="${line.bookings}" varStatus="position">
                        <c:if test="${not position.first}"><br></c:if>
                        <c:set var="text" value="${booking.start}-${booking.end}|${booking.withPatient ? '' : '.'}${booking.name}"/>
                        <c:choose>
                            <c:when test="${booking.own}"><b><carlos:encode value="${text}"/></b>|</c:when>
                            <c:otherwise><carlos:encode value="${text}"/>|</c:otherwise>
                        </c:choose>
                    </c:forEach>
                </td>
            </tr>
            </c:forEach>
            </tbody>
            <tfoot>
            <tr class="table-light">
                <td class="text-end" colspan="2">
                    <button type="button" class="link-button" data-on-click="appointmentGroup.checkAll" data-col="one" data-checked="true" data-opposite="two"><fmt:message key="appointment.appointmentgrouprecords.btnCheckAll"/></button>
                    | <button type="button" class="link-button" data-on-click="appointmentGroup.checkAll" data-col="one" data-checked="false" data-opposite="two"><fmt:message key="appointment.appointmentgrouprecords.btnClearAll"/></button>
                </td>
                <td colspan="2">
                    <button type="button" class="link-button" data-on-click="appointmentGroup.checkAll" data-col="two" data-checked="true" data-opposite="one"><fmt:message key="appointment.appointmentgrouprecords.btnCheckAll"/></button>
                    | <button type="button" class="link-button" data-on-click="appointmentGroup.checkAll" data-col="two" data-checked="false" data-opposite="one"><fmt:message key="appointment.appointmentgrouprecords.btnClearAll"/></button>
                </td>
            </tr>
            </tfoot>
        </table>

        <div class="d-flex justify-content-between align-items-center mt-3">
            <div>
                <c:choose>
                <c:when test="${stored}">
                <fmt:message key="appointment.appointmentgrouprecords.btnGroupUpdate" var="btnGroupUpdate"/>
                <fmt:message key="appointment.appointmentgrouprecords.btnGroupCancel" var="btnGroupCancel"/>
                <fmt:message key="appointment.appointmentgrouprecords.msgDeleteConfirmation" var="msgDeleteConfirmation"/>
                <fmt:message key="appointment.appointmentgrouprecords.btnGroupDelete" var="btnGroupDelete"/>
                <input type="submit" class="btn btn-primary btn-sm"
                       formaction="${pageContext.request.contextPath}/appointment/appointmentgrouprecordsUpdate"
                       value="${carlos:forHtmlAttribute(btnGroupUpdate)}">
                <input type="submit" class="btn btn-secondary btn-sm"
                       formaction="${pageContext.request.contextPath}/appointment/appointmentgrouprecordsCancel"
                       value="${carlos:forHtmlAttribute(btnGroupCancel)}">
                <input type="submit" class="btn btn-danger btn-sm"
                       formaction="${pageContext.request.contextPath}/appointment/appointmentgrouprecordsDelete"
                       data-on-click="appointmentGroup.confirmDelete"
                       data-confirm-text="${carlos:forHtmlAttribute(msgDeleteConfirmation)}"
                       value="${carlos:forHtmlAttribute(btnGroupDelete)}">
                </c:when>
                <c:otherwise>
                <fmt:message key="appointment.appointmentgrouprecords.btnAddGroupAppt" var="btnAddGroupAppt"/>
                <input type="submit" class="btn btn-primary btn-sm"
                       value="${carlos:forHtmlAttribute(btnAddGroupAppt)}">
                </c:otherwise>
                </c:choose>
                <fmt:message key="global.btnBack" var="btnBack"/>
                <input type="button" class="btn btn-secondary btn-sm"
                       value="${carlos:forHtmlAttribute(btnBack)}"
                       data-on-click="go-back">
            </div>
        </div>

    </form>
    </div>
    </body>
</html>
