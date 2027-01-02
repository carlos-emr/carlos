<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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

    CARLOS EMR Project
    https://github.com/carlos-emr/carlos
--%>
<%--
    Edits an existing appointment, including scheduling details, status, notes,
    recurring/group actions, and receipt generation.

    Model:
        page (EditAppointmentViewModel) - prepared by EditAppointmentViewModelAssembler

    @since 2026-07-30
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="source" tagdir="/WEB-INF/tags" %>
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
<fmt:message key="appointment.editappointment.btnSearch" var="btnSearchMsg"/>
<fmt:message key="billing.billingCorrection.msgSelectVisitType" var="selectVisitTypeMsg"/>
<fmt:message key="appointment.editappointment.btnUpdateAppointment" var="btnUpdateMsg"/>
<fmt:message key="appointment.editappointment.btnGroupAction" var="btnGroupMsg"/>
<fmt:message key="appointment.editappointment.btnPrintReceipt" var="btnPrintReceiptMsg"/>
<fmt:message key="appointment.editappointment.btnDeleteAppointment" var="btnDeleteMsg"/>
<fmt:message key="appointment.editappointment.btnCancelAppointment" var="btnCancelMsg"/>
<fmt:message key="appointment.editappointment.btnNoShow" var="btnNoShowMsg"/>
<fmt:message key="appointment.addappointment.btnRepeat" var="btnRepeatMsg"/>
<fmt:message key="global.btnExit" var="btnExitMsg"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="appointment.editappointment.title"/></title>
        <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
        <carlos:stylesheet href="/css/carlosPage.css"/>
        <carlos:stylesheet href="/css/appointment/editAppointment.css"/>
        <carlos:script src="/share/javascript/carlosCsrfForm.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/library/jquery/jquery-ui-1.14.2.min.js" defer="defer"/>
        <carlos:script src="/js/checkDate.js" defer="defer"/>
        <carlos:script src="/share/javascript/carlosPhoneInput.js" defer="defer"/>
        <carlos:script src="/share/javascript/dobSearchKeyword.js" defer="defer"/>
        <carlos:script src="/js/appointmentPatientLink.js" defer="defer"/>
        <carlos:script src="/js/appointmentTextBounds.js" defer="defer"/>
        <carlos:script src="/js/appointment/editAppointment.js" defer="defer"/>
    </head>
    <body>
    <div><source:cdsSourceFields demographicNo="${page.cdsDemographicNo}" category="Appointments"/></div>

<div id="editAppointment" data-start="appointment.edit" data-settings="${carlos:forJsonAttribute(page.settings)}">
    <div class="container">
<c:choose>
<c:when test="${page.appointmentMissing}">
    <div class="page-header-bar time" id="header">
        <h4 class="page-header-title">
            <fmt:message key="appointment.editappointment.msgMainLabel"/>
        </h4>
    </div>
    <div class="alert alert-danger" role="alert">
        <fmt:message key="appointment.editappointment.msgNoSuchAppointment"/>
    </div>
</c:when>
<c:otherwise>
<form name="EDITAPPT" method="post" action="${pageContext.request.contextPath}/appointment/UpdateRecord"
              data-on-submit="appointmentEdit.submit"
              data-appointment-too-long="${carlos:forHtmlAttribute(appointmentTextTooLong)}"
              data-appointment-invalid="${carlos:forHtmlAttribute(appointmentTextInvalidUnicode)}"
              data-appointment-name="${carlos:forHtmlAttribute(appointmentTextName)}"
              data-appointment-reason="${carlos:forHtmlAttribute(appointmentTextReason)}"
              data-appointment-notes="${carlos:forHtmlAttribute(appointmentTextNotes)}"
              data-appointment-resources="${carlos:forHtmlAttribute(appointmentTextResources)}">
    <%-- jsAlertBanner is always rendered unconditionally so showJSAlert() can always find it in the DOM --%>
    <div id="jsAlertBanner" class="alert alert-danger alert-dismissible" style="${page.appointmentTextRetry ? '' : 'display:none'}" role="alert">
        <span id="jsAlertText"><c:if test="${page.appointmentTextRetry}">
                <fmt:message key="${page.appointmentTextLabelKey}" var="appointmentTextLabel"/>
                <fmt:message key="${page.appointmentTextMessageKey}" var="appointmentTextMessage">
                    <fmt:param value="${appointmentTextLabel}"/>
                    <fmt:param value="${page.appointmentTextMaximum}"/>
                </fmt:message>
                <carlos:encode value="${appointmentTextMessage}"/>
            </c:if></span>
        <button type="button" class="btn-close" data-on-click="appointmentEdit.dismissAlert" aria-label="Close"></button>
    </div>
    <%-- patientStatusBanner is always rendered so JavaScript can show/hide it when patient changes via autocomplete --%>
    <div id="patientStatusBanner" class="alert alert-info alert-dismissible"
         data-roster-label="${carlos:forHtmlAttribute(rosterStatusLabel)}"
         style="${page.showStatusBanner ? '' : 'display:none'}" role="alert">
        <span id="patientStatusText"><carlos:encode value="${page.statusBannerText}"/></span>
        <button type="button" class="btn-close" data-on-click="appointmentEdit.dismissAlert" aria-label="Close"></button>
    </div>
    <%-- patientAlertBanner is always rendered so JavaScript can show/hide it when patient changes via autocomplete --%>
    <div id="patientAlertBanner" class="alert alert-warning alert-dismissible" style="${page.showAlertBanner ? '' : 'display:none'}" role="alert">
        <span id="patientAlertText"><carlos:encode value="${page.alertText}"/></span>
        <button type="button" class="btn-close" data-on-click="appointmentEdit.dismissAlert" aria-label="Close"></button>
    </div>
    <div class="page-header-bar time" id="header">
        <h4 class="page-header-title">
            <fmt:message key="appointment.editappointment.msgMainLabel"/>
            <carlos:encode value="${page.providerNameHeader}"/>
        </h4>
    </div>

    <c:if test="${not page.allowMultipleSameDayGroupAppt}">
        <div id="tooManySameDayGroupApptWarning" style="${page.multipleSameDayGroupAppt ? 'display:block' : 'display:none'}">
            <div class="alert alert-danger alert-dismissible" role="alert">
                <h4><fmt:message key="appointment.addappointment.titleMultipleGroupDayBooking"/></h4>
                <fmt:message key="appointment.addappointment.MultipleGroupDayBooking"/>
                <button type="button" class="btn-close" data-on-click="appointmentEdit.dismissGroupWarning" aria-label="Close"></button>
            </div>
        </div>
    </c:if>

    <div class="bg-light border rounded p-2">
        <div class="form-wrapper">
    <div class="table-responsive">
    <table class="table table-sm">
                <tr>
                    <td>
                        <label for="date"><fmt:message key="Appointment.formDate"/>:</label>
                    </td>
                    <td>
                        <input type="date" class="form-control" name="appointment_date" id="date"
                               value="${carlos:forHtmlAttribute(page.appointmentDate)}">
                    </td>
                </tr>
                <tr>
                    <td>
                        <label for="start_time"><fmt:message key="Appointment.formStartTime"/>:</label>
                    </td>
                    <td>
                        <input type="time" name="start_time" id="start_time" class="form-control"
                               value="${carlos:forHtmlAttribute(page.startTime)}"
                               data-on-change="appointmentEdit.startTimeChanged">
                    </td>
                </tr>
                <tr>
                    <td>
                        <label for="duration"><fmt:message key="Appointment.formDuration"/>:</label>
                    </td>
                    <td>
                        <input type="hidden" name="end_time" value="${carlos:forHtmlAttribute(page.endTime)}">
                        <input type="number" name="duration" id="duration" class="form-control"
                               value="${carlos:forHtmlAttribute(page.duration)}"
                               data-on-blur="appointmentEdit.recalculateEndTime">
                    </td>
                </tr>
                <tr>
                    <td>
                        <input type="hidden" name="orderby" value="last_name, first_name">
                        <input type="hidden" name="search_mode" id="search_mode" value="${carlos:forHtmlAttribute(page.searchMode)}">
                        <input type="hidden" name="originalpage" value="${pageContext.request.contextPath}/appointment/editappointment">
                        <input type="hidden" name="limit1" value="0">
                        <input type="hidden" name="limit2" value="5">
                        <input type="hidden" name="ptstatus" value="active">
                        <input type="submit" name="searchBtn" id="searchBtn" class="btn btn-primary" style="margin-bottom:10px;"
                               formaction="${pageContext.request.contextPath}/demographic/DemographicSearchChoosePatient"
                               data-on-click="appointmentEdit.parseSearch"
                               value="${carlos:forHtmlAttribute(btnSearchMsg)}">
                    </td>
                    <td>
                        <label for="keyword" class="visually-hidden"><fmt:message key="Appointment.formName"/></label>
                        <input type="text" name="keyword"
                               data-appointment-original="${carlos:forHtmlAttribute(page.originalKeyword)}"
                               id="keyword" class="form-control"
                               value="${carlos:forHtmlAttribute(page.keyword)}"
                               placeholder="${carlos:forHtmlAttribute(appointmentTextName)}">
                    </td>
                </tr>
                <tr>
                    <td>
                        <label for="reason"><fmt:message key="Appointment.formReason"/>:</label>
                    </td>
                    <td>
                        <label for="reasonCode" class="visually-hidden"><fmt:message key="Appointment.formReason"/></label>
                        <select name="reasonCode" id="reasonCode" class="form-select">
                            <c:choose>
                                <c:when test="${not empty page.reasonCodes}">
                                    <c:forEach items="${page.reasonCodes}" var="reasonOpt">
                                        <option value="${carlos:forHtmlAttribute(reasonOpt.id)}"
                                                id="${carlos:forHtmlAttribute(reasonOpt.value)}"
                                                ${reasonOpt.selected ? 'selected="selected"' : ''}><carlos:encode value="${reasonOpt.label}"/></option>
                                    </c:forEach>
                                </c:when>
                                <c:otherwise>
                                    <option value="-1">Other</option>
                                </c:otherwise>
                            </c:choose>
                        </select>
                    </td>
                </tr>
                <tr>
                    <td></td>
                    <td>
                        <label for="reason" class="visually-hidden"><fmt:message key="Appointment.formReason"/></label>
                        <textarea id="reason" class="form-control" name="reason"
                                  data-appointment-original="${carlos:forHtmlAttribute(page.originalReason)}"
                                  maxlength="80" rows="2" style="resize:none;"><carlos:encode value="${page.reason}"/></textarea>
                    </td>
                </tr>
                <tr>
                    <td>
                        <span><fmt:message key="Appointment.formLocation"/>:</span>
                    </td>
                    <td>
                        <c:choose>
                            <c:when test="${page.multisites}">
                                <label for="location" class="visually-hidden"><fmt:message key="Appointment.formLocation"/></label>
                                <select name="location" id="location" class="form-select"
                                        style="background-color: ${carlos:forHtmlAttribute(page.locationColor)}"
                                        data-on-change="appointmentEdit.selectColorChanged">
                                    <c:choose>
                                        <c:when test="${page.siteSelected}">
                                            <c:forEach var="site" items="${page.sites}">
                                                <option value="${carlos:forHtmlAttribute(site.name)}"
                                                        class="${carlos:forHtmlAttribute(site.shortName)}"
                                                        style="background-color: ${carlos:forHtmlAttribute(site.bgColor)}"
                                                        ${site.selected ? 'selected' : ''}><carlos:encode value="${site.name}"/></option>
                                            </c:forEach>
                                        </c:when>
                                        <c:otherwise>
                                            <option value="${carlos:forHtmlAttribute(page.location)}"><carlos:encode value="${page.location}"/></option>
                                        </c:otherwise>
                                    </c:choose>
                                </select>
                            </c:when>
                            <c:otherwise>
                                <label for="locationText" class="visually-hidden"><fmt:message key="Appointment.formLocation"/></label>
                                <input type="text" class="form-control" name="location" id="locationText"
                                       value="${carlos:forHtmlAttribute(page.location)}">
                            </c:otherwise>
                        </c:choose>
                    </td>
                </tr>
                <tr>
                    <td>
                        <label for="user_id"><fmt:message key="Appointment.formCreator"/>:</label>
                    </td>
                    <td>
                        <input type="text" class="form-control" name="user_id" id="user_id"
                               value="${carlos:forHtmlAttribute(page.userId)}" readonly>
                    </td>
                </tr>
                <tr>
                    <td>
                        <label><fmt:message key="Appointment.CreateDate"/>:</label>
                    </td>
                    <td>
                        <div class="card">
                            <div class="card-body">
                                <input type="hidden" class="form-control" name="createDate" value="${carlos:forHtmlAttribute(page.createDateRaw)}">
                                <carlos:encode value="${page.createDateDisplay}"/>
                            </div>
                        </div>
                    </td>
                </tr>
                <c:if test="${page.mcNumberEnabled}">
                    <tr>
                        <td>
                            <label for="appt_mc_number"><fmt:message key="Appointment.formMC"/>:</label>
                        </td>
                        <td>
                            <input type="text" class="form-control" name="appt_mc_number" id="appt_mc_number"
                                   value="${carlos:forHtmlAttribute(page.mcNumber)}"/>
                        </td>
                    </tr>
                </c:if>
            </table>
    </div>

    <div class="table-responsive">
    <table class="table table-sm">
                <tr>
                    <td>
                        <label id="apptStatusLabel" for="apptStatusSelect"><fmt:message key="Appointment.formStatus"/>:</label>
                    </td>
                    <td>
                        <c:choose>
                            <c:when test="${page.statusEditable}">
                                <%-- Keep a deactivated status as the selected first option so saving does not silently change it. --%>
                                <select name="status" id="apptStatusSelect" class="form-select"
                                        style="background-color:${carlos:forHtmlAttribute(page.selectedStatusColor)}"
                                        data-on-change="appointmentEdit.selectColorChanged">
                                    <c:if test="${page.showUnlistedStatus}">
                                        <option value="${carlos:forHtmlAttribute(page.status)}${carlos:forHtmlAttribute(page.signOrVerify)}" selected><carlos:encode value="${page.status}${page.signOrVerify}"/></option>
                                    </c:if>
                                    <c:forEach var="statusOpt" items="${page.statuses}">
                                        <option class="${carlos:forHtmlAttribute(statusOpt.status)}"
                                                style="background-color:${carlos:forHtmlAttribute(statusOpt.color)}"
                                                value="${carlos:forHtmlAttribute(statusOpt.value)}"
                                                ${statusOpt.selected ? 'selected' : ''}><carlos:encode value="${statusOpt.description}"/></option>
                                    </c:forEach>
                                </select>
                            </c:when>
                            <c:otherwise>
                                <input type="text" class="form-control" name="status" aria-labelledby="apptStatusLabel"
                                       value="${carlos:forHtmlAttribute(page.status)}">
                                <c:if test="${not empty page.importedStatus}">
                                    <input type="text" class="form-control" title="Imported Status"
                                           value="${carlos:forHtmlAttribute(page.importedStatus)}" readonly>
                                </c:if>
                            </c:otherwise>
                        </c:choose>
                    </td>
                </tr>
                <tr>
                    <td>
                        <label for="type"><fmt:message key="Appointment.formType"/>:</label>
                    </td>
                    <td>
                        <select name="type" class="form-select" id="type"
                                title="${carlos:forHtmlAttribute(selectVisitTypeMsg)}">
                            <option data-dur="" data-reason=""></option><!-- important leave a blank top entry -->
                            <c:if test="${page.currentTypeUnlisted}">
                                <option selected data-dur="" data-reason="" value="${carlos:forHtmlAttribute(page.currentType)}"><carlos:encode value="${page.currentType}"/></option>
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
                    </td>
                </tr>
                <tr>
                    <td>
                        <label for="mrp"><fmt:message key="Appointment.formDoctor"/>:</label>
                    </td>
                    <td>
                        <input type="text" readonly name="doctorNo" id="mrp" class="form-control"
                               value="${carlos:forHtmlAttribute(page.doctorDisplay)}">
                    </td>
                </tr>
                <tr>
                    <td>
                        <label><button type="button" class="btn btn-link link-button" data-on-click="appointmentEdit.openDemographic"
                                       style="padding-left:0px;"><fmt:message key="global.master"/></button></label>
                    </td>
                    <td>
                        <input type="text" name="demographic_no" id="demographic_no" class="form-control"
                               data-on-focus="appointmentEdit.blockField" readonly
                               value="${carlos:forHtmlAttribute(page.demographicNo)}">
                    </td>
                </tr>
                <tr>
                    <td>
                        <label for="chart_no"><fmt:message key="Appointment.formChartNo"/>:</label>
                    </td>
                    <td>
                        <input type="text" name="chart_no" id="chart_no" class="form-control"
                               readonly value="${carlos:forHtmlAttribute(page.chartNo)}">
                    </td>
                </tr>
                <tr>
                    <td>
                        <label for="notes"><fmt:message key="Appointment.formNotes"/>:</label>
                    </td>
                    <td>
                        <textarea id="notes" name="notes"
                                  data-appointment-original="${carlos:forHtmlAttribute(page.originalNotes)}"
                                  class="form-control" maxlength="65536" data-max-codepoints="32768" rows="2" style="resize:none;"><carlos:encode value="${page.notes}"/></textarea>
                    </td>
                </tr>
                <tr>
                    <td>
                        <label for="resources"><fmt:message key="Appointment.formResources"/>:</label>
                    </td>
                    <td>
                        <input type="text" id="resources" name="resources"
                               data-appointment-original="${carlos:forHtmlAttribute(page.originalResources)}"
                               class="form-control"
                               value="${carlos:forHtmlAttribute(page.resources)}">
                    </td>
                </tr>
                <tr>
                    <td>
                        <label><fmt:message key="Appointment.formLastCreator"/>:</label>
                    </td>
                    <td>
                        <input type="text" readonly class="form-control" value="${carlos:forHtmlAttribute(page.lastCreatorDisplay)}">
                    </td>
                </tr>
                <tr>
                    <td>
                        <label><fmt:message key="Appointment.formLastTime"/>:</label>
                    </td>
                    <td>
                        <div class="card">
                            <div class="card-body">
                                <input type="hidden" name="lastcreatedatetime" value="${carlos:forHtmlAttribute(page.lastDateTimeRaw)}">
                                <carlos:encode value="${page.lastDateTimeDisplay}"/>
                                <input type="hidden" name="createdatetime" value="${carlos:forHtmlAttribute(page.createdDateTimeRaw)}">
                                <input type="hidden" name="provider_no" value="${carlos:forHtmlAttribute(page.providerNo)}">
                                <input type="hidden" name="creator" value="${carlos:forHtmlAttribute(page.creatorHidden)}">
                                <input type="hidden" name="remarks" value="${carlos:forHtmlAttribute(page.remarks)}">
                                <input type="hidden" name="appointment_no" value="${carlos:forHtmlAttribute(page.appointmentNo)}">
                                <%-- The version of the appointment this form was rendered from (AppointmentEditConflict). --%>
                                <input type="hidden" name="${carlos:forHtmlAttribute(page.versionParameter)}"
                                       value="${carlos:forHtmlAttribute(page.appointmentVersion)}">
                            </div>
                        </div>
                    </td>
                </tr>
                <tr>
                    <td>
                        <label for="urgency"><fmt:message key="Appointment.formCritical"/> <i
                                class="fa-solid fa-triangle-exclamation"></i>:</label>
                    </td>
                    <td>
                        <input type="checkbox" class="form-check-input" name="urgency" id="urgency" value="critical"
                               ${page.urgencyChecked ? 'checked="checked"' : ''}>
                    </td>
                </tr>
            </table>
    </div>
        </div>
        <c:if test="${page.siteSelected}">
            <table class="buttonBar deep">
                <tr>
                    <c:if test="${not page.multipleSameDayGroupAppt}">
                        <td style="text-align: left;">
                            <input type="submit" class="btn btn-primary" id="updateButton"
                                   formaction="${pageContext.request.contextPath}/appointment/UpdateRecord"
                                   data-on-click="appointmentEdit.prepareUpdate"
                                   value="${carlos:forHtmlAttribute(btnUpdateMsg)}">
                            <c:if test="${page.allowMultipleSameDayGroupAppt}">
                                <input type="submit" id="groupButton" class="btn btn-secondary"
                                       formaction="${pageContext.request.contextPath}/appointment/appointmentgrouprecords"
                                       data-on-click="appointmentEdit.prepareUpdate"
                                       value="${carlos:forHtmlAttribute(btnGroupMsg)}">
                            </c:if>
                            <input type="submit" id="printReceiptButton" class="btn btn-secondary"
                                   formaction="${pageContext.request.contextPath}/appointment/UpdateRecord"
                                   data-on-click="appointmentEdit.prepareUpdate"
                                   data-print-receipt="1"
                                   value="${carlos:forHtmlAttribute(btnPrintReceiptMsg)}">
                            <input type="hidden" name="printReceipt" value="">
                            <input type="submit" class="btn btn-danger" id="deleteButton"
                                   formaction="${pageContext.request.contextPath}/appointment/DeleteRecord"
                                   data-on-click="appointmentEdit.prepareDelete"
                                   value="${carlos:forHtmlAttribute(btnDeleteMsg)}">
                            <input type="button" id="cancelButton" class="btn btn-dark"
                                   value="${carlos:forHtmlAttribute(btnCancelMsg)}"
                                   data-on-click="appointmentEdit.cancel">
                            <input type="button" name="noShowButton" id="noShowButton" class="btn btn-secondary"
                                   value="${carlos:forHtmlAttribute(btnNoShowMsg)}"
                                   data-on-click="appointmentEdit.noShow">
                            <br>
                            <a class="btn" role="button"
                               href="${pageContext.request.contextPath}/appointment/appointmentviewrecordcard?appointment_no=${carlos:forUriComponent(page.appointmentNo)}"
                               data-on-click="appointmentEdit.printCard">
                                <i class="fa-solid fa-print"></i>&nbsp;<fmt:message key="appointment.editappointment.btnPrintCard"/></a>
                            <a class="btn" role="button"
                               href="${pageContext.request.contextPath}/demographic/ViewDemographicLabelPrintSetting?demographic_no=${carlos:forUriComponent(page.demographicNo)}"
                               data-on-click="appointmentEdit.labelPrint">
                                <i class="fa-solid fa-print"></i>&nbsp;<fmt:message key="appointment.editappointment.btnLabelPrint"/></a>
                            <button type="button" class="btn" data-on-click="appointmentEdit.cut"
                                    data-route="/appointment/CutRecord">
                                <i class="fa-solid fa-scissors"></i>&nbsp;<fmt:message key="appointment.appointmentedit.cut"/></button>
                            <button type="button" class="btn" data-on-click="appointmentEdit.copy"
                                    data-route="/appointment/appointmentcopyrecord">
                                <i class="fa-solid fa-copy"></i>&nbsp;<fmt:message key="appointment.appointmentedit.copy"/></button>
                            <c:if test="${page.allowMultipleSameDayGroupAppt}">
                                <input type="button" id="repeatButton" class="btn"
                                       value="${carlos:forHtmlAttribute(btnRepeatMsg)}"
                                       data-on-click="appointmentEdit.repeat">
                            </c:if>
                            <input type="button" name="Button" class="btn btn-link"
                                   value="${carlos:forHtmlAttribute(btnExitMsg)}"
                                   data-on-click="appointmentEdit.exit">
                        </td>
                    </c:if>
                </tr>
            </table>
        </c:if>
    </div>

    <div id="bottomInfo">
        <table style="width:95%;">
            <tr>
                <td style="padding-left:10px;">
                    <strong><fmt:message key="Appointment.msgTelephone"/>:</strong> <span id="appointmentPatientPhone"><carlos:encode value="${page.patientPhone}"/></span>
                    <br>
                    <strong><fmt:message key="Appointment.msgRosterStatus"/>:</strong> <span id="appointmentPatientRoster"><carlos:encode value="${page.patientRosterStatus}"/></span>
                </td>
            </tr>
        </table>

        <c:if test="${page.siteSelected}">
            <table style="width:95%; padding:3px;" id="belowTbl">
                <tr>
                    <td colspan="4">
                        <c:if test="${page.showPasteLink}">
                            <button type="button" class="link-button"
                                    data-on-click="appointmentEdit.paste"
                                    data-multiple-same-day-group-appt="${page.pasteRestricted ? 'true' : 'false'}">Paste</button>
                        </c:if>
                    </td>
                </tr>
                <c:if test="${not empty page.outstandingInvoices}">
                    <tr>
                        <th style="color:red;">Outstanding 3rd Invoices</th>
                        <th style="color:red;">Invoice Date</th>
                        <th style="color:red;">Amount</th>
                        <th style="color:red;">Balance</th>
                    </tr>
                    <c:forEach var="invoice" items="${page.outstandingInvoices}">
                        <tr>
                            <td style="text-align: center; color:red;">
                                <button type="button" class="link-button" style="color:red;"
                                        data-on-click="appointmentEdit.openInvoice"
                                        data-billing-no="${carlos:forHtmlAttribute(invoice.billingNo)}">Inv #<carlos:encode value="${invoice.billingNo}"/></button>
                            </td>
                            <td style="text-align: center; color:red;"><carlos:encode value="${invoice.timestampDisplay}"/></td>
                            <td style="text-align: center; color:red;">$<carlos:encode value="${invoice.total}"/></td>
                            <td style="text-align: center; color:red;">$<carlos:encode value="${invoice.balance}"/></td>
                        </tr>
                    </c:forEach>
                </c:if>
            </table>
        </c:if>
    </div>

    <c:if test="${not empty page.formCompletions}">
        <table style="background-color: #e8e8e8; margin-left:auto; vertical-align: top; padding:3px">
            <tr style="background-color:#f3f6f9">
                <th colspan="2">
                    <fmt:message key="appointment.addappointment.msgFormsSaved"/>
                </th>
            </tr>
            <c:forEach var="formRow" items="${page.formCompletions}">
                <tr style="background-color:#c0c0c0; text-align:left">
                    <th style="padding-right: 20px"><carlos:encode value="${formRow.formName}"/>:</th>
                    <td><fmt:message key="${formRow.completionKey}"/></td>
                </tr>
            </c:forEach>
        </table>
    </c:if>
</form>
</c:otherwise>
</c:choose>
    </div>
</div>
    </body>
</html>
