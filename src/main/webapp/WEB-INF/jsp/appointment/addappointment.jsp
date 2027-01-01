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
    addappointment.jsp - Add/Create Appointment Form

    Purpose:
        Renders the appointment creation form with patient selection,
        scheduling details, and appointment metadata entry.

    Model:
        page (AddAppointmentViewModel) - prepared by AddAppointmentViewModelAssembler

    @since CARLOS 2026.03
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="Appointment.textTooLong" var="appointmentTextTooLong"/>
<fmt:message key="Appointment.textInvalidUnicode" var="appointmentTextInvalidUnicode"/>
<fmt:message key="Appointment.formName" var="appointmentTextName"/>
<fmt:message key="Appointment.formReason" var="appointmentTextReason"/>
<fmt:message key="Appointment.formNotes" var="appointmentTextNotes"/>
<fmt:message key="Appointment.formResources" var="appointmentTextResources"/>
<fmt:message key="Appointment.msgRosterStatus" var="rosterStatusLabel"/>
<fmt:message key="Appointment.doNotBook" var="doNotBookMsg"/>
<fmt:message key="Appointment.formNamePlaceholder" var="formNamePlaceholderMsg"/>
<fmt:message key="appointment.addappointment.btnSearch" var="btnSearchMsg"/>
<fmt:message key="Appointment.formReason" var="formReasonMsg"/>
<fmt:message key="Appointment.formNotes" var="formNotesMsg"/>
<fmt:message key="billing.billingCorrection.msgSelectVisitType" var="selectVisitTypeMsg"/>
<fmt:message key="appointment.addappointment.btnAddAppointment" var="btnAddApptMsg"/>
<fmt:message key="appointment.addappointment.btnAddAppointmentMobile" var="btnAddApptMobileMsg"/>
<fmt:message key="appointment.addappointment.btnGroupAppt" var="btnGroupApptMsg"/>
<fmt:message key="appointment.addappointment.btnRepeat" var="btnRepeatMsg"/>
<fmt:message key="global.btnBack" var="btnBackMsg"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
        <carlos:stylesheet href="/css/appointment/addAppointment.css"/>
        <carlos:script src="/share/javascript/carlosCsrfForm.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/library/jquery/jquery-ui-1.14.2.min.js" defer="defer"/>
        <carlos:script src="/js/checkDate.js" defer="defer"/>
        <carlos:script src="/js/appointmentTypeReason.js" defer="defer"/>
        <carlos:script src="/share/javascript/carlosPhoneInput.js" defer="defer"/>
        <carlos:script src="/share/javascript/dobSearchKeyword.js" defer="defer"/>
        <carlos:script src="/js/appointmentPatientLink.js" defer="defer"/>
        <carlos:script src="/js/appointmentTextBounds.js" defer="defer"/>
        <carlos:script src="/js/appointment/addAppointment.js" defer="defer"/>
        <title><fmt:message key="appointment.addappointment.title"/></title>
    </head>
    <body>
    <div class="container" data-start="appointment.add" data-settings="${carlos:forJsonAttribute(page.settings)}">
        <c:if test="${page.timeoutEnabled}">
            <div id="lock_notification">
                <span title="">Viewers: N/A</span>
            </div>
        </c:if>

        <div id="jsAlertBanner" class="alert alert-danger alert-dismissible" style="${page.appointmentTextRetry ? '' : 'display:none'}" role="alert">
            <span id="jsAlertText"><c:if test="${page.appointmentTextRetry}">
                <fmt:message key="${page.appointmentTextLabelKey}" var="appointmentTextLabel"/>
                <fmt:message key="${page.appointmentTextMessageKey}" var="appointmentTextMessage">
                    <fmt:param value="${appointmentTextLabel}"/>
                    <fmt:param value="${page.appointmentTextMaximum}"/>
                </fmt:message>
                <carlos:encode value="${appointmentTextMessage}"/>
            </c:if></span>
            <button type="button" class="btn-close" data-on-click="appointment.dismissAlert" aria-label="Close"></button>
        </div>

        <div id="tooManySameDayGroupApptWarning" style="${page.multipleSameDayGroupAppt ? 'display:block' : 'display:none'}">
            <div class="alert alert-danger alert-dismissible" role="alert">
                <h4><fmt:message key="appointment.addappointment.titleMultipleGroupDayBooking"/></h4>
                <fmt:message key="appointment.addappointment.MultipleGroupDayBooking"/>
                <button type="button" class="btn-close" data-on-click="appointment.dismissGroupWarning" aria-label="Close"></button>
            </div>
        </div>

        <%-- Patient status banner: always rendered so JavaScript can show/hide when patient is selected via autocomplete --%>
        <div id="patientStatusBanner" class="alert alert-info alert-dismissible"
             title="${carlos:forHtmlAttribute(page.statusExp)}"
             data-roster-label="${carlos:forHtmlAttribute(rosterStatusLabel)}"
             style="${page.showStatusBanner ? '' : 'display:none'}" role="alert">
            <span id="patientStatusText"><carlos:encode value="${page.patientStatus}"/>&nbsp;<fmt:message key="Appointment.msgRosterStatus"/>:&nbsp;<carlos:encode value="${page.rosterStatus}"/></span>
            <button type="button" class="btn-close" data-on-click="appointment.dismissAlert" aria-label="Close"></button>
        </div>

        <%-- Patient alert banner: always rendered so JavaScript can show/hide it when patient is selected via autocomplete --%>
        <div id="patientAlertBanner" class="alert alert-warning alert-dismissible" style="${page.showAlertBanner ? '' : 'display:none'}" role="alert">
            <span id="patientAlertText"><carlos:encode value="${page.alert}"/></span>
            <button type="button" class="btn-close" data-on-click="appointment.dismissAlert" aria-label="Close"></button>
        </div>

        <c:if test="${page.doubleBooking}">
            <div class="alert alert-danger alert-dismissible" role="alert">
                <h4><fmt:message key="appointment.addappointment.msgDoubleBooking"/></h4>
                <c:if test="${page.doNotBook}"><br/>You CANNOT book an appointment on this time slot.</c:if>
                <button type="button" class="btn-close" data-on-click="appointment.dismissAlert" aria-label="Close"></button>
            </div>
        </c:if>

        <c:if test="${not empty page.billingRecommendations}">
            <table width="100%" class="alert alert-info">
                <c:forEach var="recommendation" items="${page.billingRecommendations}">
                    <tr>
                        <td><carlos:encode value="${recommendation}"/></td>
                    </tr>
                </c:forEach>
            </table>
        </c:if>

        <form name="ADDAPPT" id="addappt" method="post"
              action="${pageContext.request.contextPath}/appointment/AddRecord"
              data-on-submit="appointment.onAdd"
              data-appointment-too-long="${carlos:forHtmlAttribute(appointmentTextTooLong)}"
              data-appointment-invalid="${carlos:forHtmlAttribute(appointmentTextInvalidUnicode)}"
              data-appointment-name="${carlos:forHtmlAttribute(appointmentTextName)}"
              data-appointment-reason="${carlos:forHtmlAttribute(appointmentTextReason)}"
              data-appointment-notes="${carlos:forHtmlAttribute(appointmentTextNotes)}"
              data-appointment-resources="${carlos:forHtmlAttribute(appointmentTextResources)}">
            <input type="hidden" name="year" value="${carlos:forHtmlAttribute(page.year)}">
            <input type="hidden" name="month" value="${carlos:forHtmlAttribute(page.month)}">
            <input type="hidden" name="day" value="${carlos:forHtmlAttribute(page.day)}">
            <input type="hidden" name="fromAppt" value="1">
            <%-- One booking per rendering (issue #4225): a repeat of this form ends as its first save did. --%>
            <input type="hidden" name="${carlos:forHtmlAttribute(page.submissionParameter)}"
                   value="${carlos:forHtmlAttribute(page.submissionToken)}">

            <div class="page-header-bar time" id="header">
                <h4 class="page-header-title">
                    &nbsp;<c:choose>
                        <c:when test="${page.mobileOptimized}"><fmt:message key="appointment.addappointment.msgMainLabelMobile"/></c:when>
                        <c:otherwise><fmt:message key="appointment.addappointment.msgMainLabel"/> <carlos:encode value="${page.providerHeaderSuffix}"/></c:otherwise>
                    </c:choose>
                </h4>
            </div>
            <div class="bg-light border rounded p-2">
                <div class="row">
                    <%-- Left column: Date, Time, Duration, Patient, Reason, Location, Creator --%>
                    <div class="col-md-6">
                        <div class="mb-2 row">
                            <label class="col-sm-4 col-form-label" for="appointment_date"><fmt:message key="Appointment.formDate"/>&nbsp;<span style="color:brown;">(<carlos:encode value="${page.dayOfWeekLabel}"/>)</span>:</label>
                            <div class="col-sm-8">
                                <input type="date" class="form-control form-control-sm" name="appointment_date" id="appointment_date"
                                       value="${carlos:forHtmlAttribute(page.appointmentDate)}"
                                       data-on-change="appointment.dateChanged">
                            </div>
                        </div>
                        <div class="mb-2 row">
                            <label class="col-sm-4 col-form-label" for="start_time"><fmt:message key="Appointment.formStartTime"/>:</label>
                            <div class="col-sm-8">
                                <input type="time" name="start_time" id="start_time" class="form-control form-control-sm"
                                       value="${carlos:forHtmlAttribute(page.startTime)}"
                                       data-on-change="appointment.startTimeChanged">
                            </div>
                        </div>
                        <div class="mb-2 row">
                            <label class="col-sm-4 col-form-label" for="duration"><fmt:message key="Appointment.formDuration"/>:</label>
                            <div class="col-sm-8">
                                <input type="number" name="duration" id="duration" class="form-control form-control-sm"
                                       value="${carlos:forHtmlAttribute(page.duration)}"
                                       data-on-change="appointment.durationChanged"
                                       data-on-blur="appointment.recalculateEndTime">
                                <input type="hidden" name="end_time"
                                       value="${carlos:forHtmlAttribute(page.endTime)}"
                                       data-on-change="appointment.endTimeChanged">
                            </div>
                        </div>
                        <div class="mb-2 row">
                            <label class="col-sm-4 col-form-label" for="keyword">
                                Patient:
                                <input type="button" value="(${carlos:forHtmlAttribute(doNotBookMsg)})"
                                       class="btn btn-link btn-sm p-0" data-on-click="appointment.doNotBook">
                            </label>
                            <div class="col-sm-8">
                                <div class="input-group input-group-sm">
                                    <input type="hidden" name="demographic_no" id="demographic_no"
                                           value="${carlos:forHtmlAttribute(page.demographicNo)}">
                                    <input type="text" name="keyword" id="keyword" class="form-control form-control-sm"
                                           value="${carlos:forHtmlAttribute(page.keyword)}"
                                           placeholder="${carlos:forHtmlAttribute(formNamePlaceholderMsg)}">
                                    <button type="submit" name="searchBtn" id="searchBtn" class="btn btn-secondary btn-sm"
                                            formaction="${pageContext.request.contextPath}/demographic/DemographicSearchChoosePatient"
                                            data-on-click="appointment.parseSearch"
                                            title="${carlos:forHtmlAttribute(btnSearchMsg)}"><i class="fa-solid fa-magnifying-glass"></i></button>
                                </div>
                            </div>
                        </div>
                        <div class="mb-2 row">
                            <label class="col-sm-4 col-form-label" for="reasonCode" id="apptReasonLabel"><fmt:message key="Appointment.formReason"/>:</label>
                            <div class="col-sm-8">
                                <select name="reasonCode" id="reasonCode" class="form-select form-select-sm">
                                    <c:choose>
                                        <c:when test="${not empty page.reasonCodes}">
                                            <c:forEach items="${page.reasonCodes}" var="reasonOpt">
                                                <option value="${carlos:forHtmlAttribute(reasonOpt.id)}" id="${carlos:forHtmlAttribute(reasonOpt.value)}">
                                                    <carlos:encode value="${reasonOpt.label}"/>
                                                </option>
                                            </c:forEach>
                                        </c:when>
                                        <c:otherwise>
                                            <option value="-1">Other</option>
                                        </c:otherwise>
                                    </c:choose>
                                </select>
                                <textarea id="reason" name="reason" aria-labelledby="apptReasonLabel" class="form-control form-control-sm mt-1" rows="2"
                                          style="resize:none;"
                                          placeholder="${carlos:forHtmlAttribute(formReasonMsg)}"
                                          maxlength="80"><carlos:encode value="${page.reason}"/></textarea>
                            </div>
                        </div>
                        <div class="mb-2 row">
                            <label class="col-sm-4 col-form-label" for="${page.multisites ? 'location' : 'locationText'}" id="apptLocationLabel"><fmt:message key="Appointment.formLocation"/>:</label>
                            <div class="col-sm-8">
                                <c:choose>
                                    <c:when test="${page.multisites}">
                                        <select id="location" class="form-select form-select-sm" name="location"
                                                style="background-color: ${carlos:forHtmlAttribute(page.locationColor)}"
                                                data-on-change="appointment.locationChanged">
                                            <c:forEach var="site" items="${page.sites}">
                                                <option value="${carlos:forHtmlAttribute(site.name)}"
                                                        class="${carlos:forHtmlAttribute(site.shortName)}"
                                                        style="background-color: ${carlos:forHtmlAttribute(site.bgColor)}"
                                                        ${site.selected ? 'selected' : ''}><carlos:encode value="${site.name}"/></option>
                                            </c:forEach>
                                        </select>
                                    </c:when>
                                    <c:otherwise>
                                        <input type="text" id="locationText" aria-labelledby="apptLocationLabel" name="location"
                                               value="${carlos:forHtmlAttribute(page.location)}" class="form-control form-control-sm">
                                    </c:otherwise>
                                </c:choose>
                            </div>
                        </div>
                        <div class="mb-2 row">
                            <label class="col-sm-4 col-form-label" for="user_id"><fmt:message key="Appointment.formCreator"/>:</label>
                            <div class="col-sm-8">
                                <input type="text" id="user_id" name="user_id" class="form-control form-control-sm"
                                       value="${carlos:forHtmlAttribute(page.userIdDisplay)}"
                                       readonly="readonly">
                            </div>
                        </div>
                        <c:if test="${page.mcNumberEnabled}">
                            <div class="mb-2 row">
                                <label class="col-sm-4 col-form-label" for="appt_mc_number"><fmt:message key="Appointment.formMC"/>:</label>
                                <div class="col-sm-8">
                                    <input type="text" id="appt_mc_number" name="appt_mc_number" class="form-control form-control-sm"/>
                                </div>
                            </div>
                        </c:if>
                    </div>

                    <%-- Right column: Status, Type, Doctor, Notes, Resources, DateTime, Critical --%>
                    <div class="col-md-6">
                        <div class="mb-2 row">
                            <label class="col-sm-4 col-form-label" for="${page.statusEditable ? 'status' : 'statusText'}" id="apptStatusLabel"><fmt:message key="Appointment.formStatus"/>:</label>
                            <div class="col-sm-8">
                                <c:choose>
                                    <c:when test="${page.statusEditable}">
                                        <select id="status" class="form-select form-select-sm" name="status"
                                                style="background-color:${carlos:forHtmlAttribute(page.defaultStatusColor)}"
                                                data-on-change="appointment.statusChanged">
                                            <c:forEach var="statusOpt" items="${page.statuses}">
                                                <option class="${carlos:forHtmlAttribute(statusOpt.status)}"
                                                        style="background-color:${carlos:forHtmlAttribute(statusOpt.color)}"
                                                        value="${carlos:forHtmlAttribute(statusOpt.status)}"
                                                        ${statusOpt.selected ? 'selected' : ''}><carlos:encode value="${statusOpt.description}"/></option>
                                            </c:forEach>
                                        </select>
                                    </c:when>
                                    <c:otherwise>
                                        <input type="text" id="statusText" aria-labelledby="apptStatusLabel" name="status" class="form-control form-control-sm"
                                               value="${carlos:forHtmlAttribute(page.status)}">
                                    </c:otherwise>
                                </c:choose>
                            </div>
                        </div>
                        <div class="mb-2 row">
                            <label class="col-sm-4 col-form-label" for="type"><fmt:message key="Appointment.formType"/>:</label>
                            <div class="col-sm-8">
                                <select class="form-select form-select-sm" name="type" id="type"
                                        title="${carlos:forHtmlAttribute(selectVisitTypeMsg)}">
                                    <option data-dur="" data-reason=""></option>
                                    <c:if test="${page.postedTypeUnlisted}">
                                        <option selected data-dur="" data-reason="" value="${carlos:forHtmlAttribute(page.postedType)}"><carlos:encode value="${page.postedType}"/></option>
                                    </c:if>
                                    <c:forEach var="typeOpt" items="${page.types}">
                                        <option data-dur="${carlos:forHtmlAttribute(typeOpt.duration)}"
                                                data-reason="${carlos:forHtmlAttribute(typeOpt.reason)}"
                                                data-loc="${carlos:forHtmlAttribute(typeOpt.location)}"
                                                data-notes="${carlos:forHtmlAttribute(typeOpt.notes)}"
                                                data-resources="${carlos:forHtmlAttribute(typeOpt.resources)}"
                                                ${typeOpt.selected ? 'selected' : ''}><carlos:encode value="${typeOpt.name}"/></option>
                                    </c:forEach>
                                </select>
                            </div>
                        </div>
                        <div class="mb-2 row">
                            <label class="col-sm-4 col-form-label" for="mrp"><fmt:message key="Appointment.formDoctor"/>:</label>
                            <div class="col-sm-8">
                                <input type="text" id="mrp" class="form-control form-control-sm"
                                       value="${carlos:forHtmlAttribute(page.doctorDisplay)}" readonly="readonly">
                            </div>
                        </div>
                        <div class="mb-2 row">
                            <label class="col-sm-4 col-form-label" for="notes"><fmt:message key="Appointment.formNotes"/>:</label>
                            <div class="col-sm-8">
                                <textarea id="notes" class="form-control form-control-sm" name="notes" rows="2" style="resize:none;"
                                          placeholder="${carlos:forHtmlAttribute(formNotesMsg)}"
                                          maxlength="65536" data-max-codepoints="32768"><carlos:encode value="${page.notes}"/></textarea>
                            </div>
                        </div>
                        <div class="mb-2 row">
                            <label class="col-sm-4 col-form-label" for="resources"><fmt:message key="Appointment.formResources"/>:</label>
                            <div class="col-sm-8">
                                <input type="text" id="resources" name="resources" class="form-control form-control-sm"
                                       value="${carlos:forHtmlAttribute(page.resources)}">
                            </div>
                        </div>
                        <div class="mb-2 row">
                            <span class="col-sm-4 col-form-label"><fmt:message key="Appointment.formDateTime"/>:</span>
                            <div class="col-sm-8">
                                <input type="hidden" name="createdatetime" value="${carlos:forHtmlAttribute(page.createDateTimeRaw)}">
                                <span class="form-control-plaintext form-control-sm"><carlos:encode value="${page.createDateTimeDisplay}"/></span>
                                <input type="hidden" name="provider_no" value="${carlos:forHtmlAttribute(page.providerNo)}">
                                <input type="hidden" name="creator" value="${carlos:forHtmlAttribute(page.creatorHidden)}">
                                <input type="hidden" name="remarks" value="">
                            </div>
                        </div>
                        <div class="mb-2 row">
                            <label class="col-sm-4 col-form-label" for="urgency">
                                <fmt:message key="Appointment.formCritical"/>
                                <svg xmlns="http://www.w3.org/2000/svg" width="12" height="12" fill="currentColor" class="bi bi-shield-exclamation" viewBox="0 0 16 16">
                                    <path d="M5.338 1.59a61 61 0 0 0-2.837.856.48.48 0 0 0-.328.39c-.554 4.157.726 7.19 2.253 9.188a10.7 10.7 0 0 0 2.287 2.233c.346.244.652.42.893.533q.18.085.293.118a1 1 0 0 0 .101.025 1 1 0 0 0 .1-.025q.114-.034.294-.118c.24-.113.547-.29.893-.533a10.7 10.7 0 0 0 2.287-2.233c1.527-1.997 2.807-5.031 2.253-9.188a.48.48 0 0 0-.328-.39c-.651-.213-1.75-.56-2.837-.855C9.552 1.29 8.531 1.067 8 1.067c-.53 0-1.552.223-2.662.524zM5.072.56C6.157.265 7.31 0 8 0s1.843.265 2.928.56c1.11.3 2.229.655 2.887.87a1.54 1.54 0 0 1 1.044 1.262c.596 4.477-.787 7.795-2.465 9.99a11.8 11.8 0 0 1-2.517 2.453 7 7 0 0 1-1.048.625c-.28.132-.581.24-.829.24s-.548-.108-.829-.24a7 7 0 0 1-1.048-.625 11.8 11.8 0 0 1-2.517-2.453C1.928 10.487.545 7.169 1.141 2.692A1.54 1.54 0 0 1 2.185 1.43 63 63 0 0 1 5.072.56"></path>
                                    <path d="M7.001 11a1 1 0 1 1 2 0 1 1 0 0 1-2 0M7.1 4.995a.905.905 0 1 1 1.8 0l-.35 3.507a.553.553 0 0 1-1.1 0z"></path>
                                </svg>:
                            </label>
                            <div class="col-sm-8">
                                <div class="form-check mt-1">
                                    <input type="checkbox" class="form-check-input" id="urgency" name="urgency" value="critical">
                                </div>
                            </div>
                        </div>
                    </div>
                </div>
                <input type="hidden" name="orderby" value="last_name, first_name">
                <input type="hidden" name="search_mode" id="search_mode" value="${carlos:forHtmlAttribute(page.searchMode)}">
                <input type="hidden" name="originalpage" value="${pageContext.request.contextPath}/appointment/addappointment">
                <input type="hidden" name="limit1" value="0">
                <input type="hidden" name="limit2" value="5">
                <input type="hidden" name="ptstatus" value="active">
                <input type="hidden" name="outofdomain" value="${carlos:forHtmlAttribute(page.outOfDomain)}">

                <div>
                    <c:if test="${page.showBookingButtons}">
                        <input type="submit" id="addButton" class="btn btn-primary"
                               formaction="${pageContext.request.contextPath}/appointment/AddRecord"
                               value="${carlos:forHtmlAttribute(page.mobileOptimized ? btnAddApptMobileMsg : btnAddApptMsg)}"
                               ${page.bookingDisabled ? 'disabled="disabled"' : ''}>
                        <input type="submit" id="groupButton" class="btn btn-primary"
                               formaction="${pageContext.request.contextPath}/appointment/appointmentgrouprecords"
                               value="${carlos:forHtmlAttribute(btnGroupApptMsg)}"
                               ${page.bookingDisabled ? 'disabled="disabled"' : ''}>
                    </c:if>

                    <c:if test="${page.showPasteButton}">
                        <input type="button" id="pasteButton" value="Paste" class="btn btn-secondary"
                               data-on-click="appointment.paste"
                               data-multiple-same-day-group-appt="${page.pasteRestricted ? 'true' : 'false'}">
                    </c:if>

                    <c:if test="${page.showBookingButtons}">
                        <input type="button" id="apptRepeatButton" class="btn btn-primary"
                               value="${carlos:forHtmlAttribute(btnRepeatMsg)}"
                               data-on-click="appointment.repeat"
                               ${page.bookingDisabled ? 'disabled="disabled"' : ''}>
                    </c:if>
                    <input type="button" id="backButton" class="btn btn-secondary"
                           value="${carlos:forHtmlAttribute(btnBackMsg)}"
                           data-on-click="appointment.back">
                </div>
            </div>
        </form>

        <div class="row mt-3 g-3">
            <c:if test="${page.showDemographicsCard}">
                <div class="col-md-4">
                    <div class="card">
                        <div class="card-header">
                            <fmt:message key="appointment.addappointment.msgDemgraphics"/>
                            <a title="Master File"
                               href="${pageContext.request.contextPath}/demographic/DemographicEdit?demographic_no=${carlos:forUriComponent(page.demographicNo)}"
                               data-on-click="open-window" data-window="master" data-window-size="1000x700" rel="noopener"><fmt:message key="appointment.addappointment.btnEdit"/></a>
                            &nbsp;<fmt:message key="appointment.addappointment.msgSex"/>: <carlos:encode value="${page.sex}"/>
                            &nbsp;<fmt:message key="appointment.addappointment.msgDOB"/>: <carlos:encode value="${page.dob}"/>
                        </div>
                        <ul class="list-group list-group-flush">
                            <li class="list-group-item"><strong><fmt:message key="appointment.addappointment.msgHin"/>:</strong> <carlos:encode value="${page.hin}"/></li>
                            <li class="list-group-item"><strong><fmt:message key="appointment.addappointment.msgAddress"/>:</strong> <carlos:encode value="${page.address}"/>, <carlos:encode value="${page.city}"/>, <carlos:encode value="${page.province}"/>, <carlos:encode value="${page.postal}"/></li>
                            <li class="list-group-item"><strong><fmt:message key="appointment.addappointment.msgPhone"/>:</strong> <b><fmt:message key="appointment.addappointment.msgH"/></b>: <carlos:encode value="${page.phone}"/> <b><fmt:message key="appointment.addappointment.msgW"/></b>: <carlos:encode value="${page.phone2}"/></li>
                            <li class="list-group-item"><strong><fmt:message key="appointment.addappointment.msgEmail"/>:</strong> <carlos:encode value="${page.email}"/></li>
                        </ul>
                    </div>
                </div>
            </c:if>

            <c:if test="${not empty page.formCompletions}">
                <div class="col-md-4">
                    <div class="card">
                        <div class="card-header"><fmt:message key="appointment.addappointment.msgFormsSaved"/></div>
                        <ul class="list-group list-group-flush">
                            <c:forEach var="formRow" items="${page.formCompletions}">
                                <li class="list-group-item"><strong><carlos:encode value="${formRow.formName}"/>:</strong>
                                    <fmt:message key="${formRow.completionKey}"/>
                                </li>
                            </c:forEach>
                        </ul>
                    </div>
                </div>
            </c:if>

            <div class="${page.showDemographicsCard ? 'col-md-4' : 'col-md-12'}">
                <div class="card">
                    <div class="card-header"><fmt:message key="appointment.addappointment.msgOverview"/></div>
                    <div class="card-body p-0">
                        <table class="table table-sm table-striped mb-0">
                            <thead>
                                <tr>
                                    <th><fmt:message key="Appointment.formDate"/></th>
                                    <th><fmt:message key="Appointment.formStartTime"/></th>
                                    <th><fmt:message key="appointment.addappointment.msgProvider"/></th>
                                    <th><fmt:message key="appointment.addappointment.msgComments"/></th>
                                </tr>
                            </thead>
                            <tbody>
                                <c:forEach var="row" items="${page.overviewRows}">
                                    <tr>
                                        <td><carlos:encode value="${row.date}"/></td>
                                        <td><carlos:encode value="${row.startTime}"/></td>
                                        <td><carlos:encode value="${row.providerName}"/></td>
                                        <td>
                                            <c:choose>
                                                <c:when test="${row.statusKind == 'NO_SHOW'}"><fmt:message key="appointment.addappointment.statusNoShow"/></c:when>
                                                <c:when test="${row.statusKind == 'CANCELLED'}"><fmt:message key="appointment.addappointment.statusCancelled"/></c:when>
                                            </c:choose>
                                        </td>
                                    </tr>
                                </c:forEach>
                            </tbody>
                        </table>
                    </div>
                </div>
            </div>
        </div>
    </div>
    </body>
</html>
