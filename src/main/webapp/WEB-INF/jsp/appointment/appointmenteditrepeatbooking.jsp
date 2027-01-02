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
    appointmenteditrepeatbooking.jsp - Group/recurring appointment booking form

    Purpose: Provides the UI for creating, updating, cancelling, and deleting recurring
    appointments in CARLOS EMR. Supports repeat scheduling by day, week, month, or year
    with a configurable end date. RepeatBookingController answers with this page, also after
    an action.

    Features:
    - Create recurring appointments
    - Update, cancel (status "C") or delete all appointments of a series; delete asks first
    - Bootstrap 5 responsive layout with JSTL/EL i18n
    - Externalized script and scriptPolicy enforcement

    Parameters (request): the fields of the form that opened the page (AppointmentForm). The
    page carries them along to its own addresses.

    Model:
    - stored    — whether the series belongs to a stored appointment
    - everyNum  — the chosen interval, 1 to 11, or null
    - everyUnit — "day", "week", "month" or "year"
    - endDate   — the end of the series, dd/MM/yyyy
    - message   — what the action did, or why it was refused; null if there was none
    - applied   — true if the action was carried out

    @since CARLOS 1.0 (Bootstrap 5 / i18n conversion, April 2026)
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="jakarta.tags.functions" prefix="fn" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message var="exitConfirmMsg" key="appointment.appointmentgrouprecords.msgExitConfirmation"/>
<fmt:message var="deleteConfirmMsg" key="appointment.appointmentgrouprecords.msgDeleteConfirmation"/>
<fmt:message var="calendarLang" key="global.javascript.calendar"/>
<c:set var="ctx" value="${pageContext.request.contextPath}"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <meta charset="UTF-8">
        <title><fmt:message key="appointment.appointmentgrouprecords.title"/></title>
        <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
        <carlos:stylesheet href="/share/calendar/calendar.css" media="all" title="win2k-cold-1"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/share/calendar/calendar.js" defer="defer"/>
        <carlos:script src="/share/calendar/lang/${calendarLang}" defer="defer"/>
        <carlos:script src="/share/calendar/calendar-setup.js" defer="defer"/>
        <carlos:script src="/js/appointment/appointmenteditrepeatbooking.js" defer="defer"/>
    </head>

    <body>
    <div class="container">
        <c:if test="${not empty message}">
        <div id="recurrence-result" role="${applied ? 'status' : 'alert'}"
             class="alert ${applied ? 'alert-success' : 'alert-danger'}"><carlos:encode value="${message}"/></div>
        </c:if>
        <c:choose>
        <c:when test="${applied}">
        <button type="button" class="btn btn-primary" data-start="appointmentRepeat.applied" data-on-click="close-window"><fmt:message key="global.btnClose"/></button>
        </c:when>
        <c:otherwise>
        <p><c:choose>
            <c:when test="${stored}"><fmt:message key="appointment.recurrence.guidance"/></c:when>
            <c:otherwise><fmt:message key="appointment.recurrence.newGuidance"/></c:otherwise>
        </c:choose></p>

        <div id="jsAlertBanner"
             class="alert alert-danger alert-dismissible"
             style="display:none"
             role="alert">
            <span id="jsAlertText"></span>
            <button type="button"
                    class="btn-close"
                    data-on-click="appointmentRepeat.dismissAlert"
                    aria-label="Close"></button>
        </div>

        <div class="page-header-bar d-flex align-items-center py-2 mb-3 border-bottom" id="header">
            <div class="d-flex align-items-center gap-2">
                <i class="fa-regular fa-calendar" aria-hidden="true"></i>
                <span class="fw-semibold"><fmt:message key="appointment.appointmenteditrepeatbooking.title"/></span>
            </div>
        </div>

        <%-- The Enter key in a field would press the first button: nothing is booked, changed or removed that way. --%>
        <form name="groupappt" method="POST" action="${ctx}/appointment/appointmenteditrepeatbookingAdd"
              data-start="appointmentRepeat.form"
              data-on-keydown="appointmentRepeat.blockEnter">

            <div class="bg-light border rounded p-3">

                <!-- How often -->
                <div class="mb-3">
                    <div class="form-label form-label-sm fw-semibold mb-2">
                        <fmt:message key="appointment.appointmenteditrepeatbooking.howoften"/>
                    </div>

                        <div class="form-check form-check-inline">
                        <fmt:message key="appointment.appointmenteditrepeatbooking.every"/>
                        </div>
                        <div class="form-check form-check-inline">
                        <select name="everyNum" class="form-select form-select-sm" style="width: auto;">
                            <c:forEach var="number" begin="1" end="11">
                            <option value="${carlos:forHtmlAttribute(number)}" ${number == everyNum ? 'selected' : ''}><carlos:encode value="${number}"/></option>
                            </c:forEach>
                        </select>
                        <input type="hidden" name="everyUnit" id="everyUnit"
                               class="form-control form-control-sm" style="width: 8rem;"
                               value="${carlos:forHtmlAttribute(everyUnit)}" readonly>
                        </div>
                        <div class="form-check form-check-inline">
                            <input class="form-check-input" type="radio" name="dateUnit" id="dateUnitDay"
                                   value="day" ${everyUnit == 'day' ? 'checked' : ''}
                                   data-on-click="appointmentRepeat.selectUnit" data-unit="day">
                            <label class="form-check-label" for="dateUnitDay">
                                <fmt:message key="day"/>
                            </label>
                        </div>
                        <div class="form-check form-check-inline">
                            <input class="form-check-input" type="radio" name="dateUnit" id="dateUnitWeek"
                                   value="week" ${everyUnit == 'week' ? 'checked' : ''}
                                   data-on-click="appointmentRepeat.selectUnit" data-unit="week">
                            <label class="form-check-label" for="dateUnitWeek">
                                <fmt:message key="week"/>
                            </label>
                        </div>
                        <div class="form-check form-check-inline">
                            <input class="form-check-input" type="radio" name="dateUnit" id="dateUnitMonth"
                                   value="month" ${everyUnit == 'month' ? 'checked' : ''}
                                   data-on-click="appointmentRepeat.selectUnit" data-unit="month">
                            <label class="form-check-label" for="dateUnitMonth">
                                <fmt:message key="month"/>
                            </label>
                        </div>
                        <div class="form-check form-check-inline">
                            <input class="form-check-input" type="radio" name="dateUnit" id="dateUnitYear"
                                   value="year" ${everyUnit == 'year' ? 'checked' : ''}
                                   data-on-click="appointmentRepeat.selectUnit" data-unit="year">
                            <label class="form-check-label" for="dateUnitYear">
                                <fmt:message key="year"/>
                            </label>
                        </div>
                    </div>

                <!-- End date -->
                <div class="mb-4 w-50">
                    <label for="endDate" class="form-label form-label-sm fw-semibold">
                        <fmt:message key="appointment.appointmenteditrepeatbooking.endon"/>
                    </label>
                    <div class="input-group">
                        <input type="text" name="endDate" id="endDate"
                               class="form-control form-control-sm" style="width: 9rem;"
                               value="${carlos:forHtmlAttribute(endDate)}"
                               readonly>
                        <button type="button" id="f_trigger_b" class="btn btn-outline-secondary btn-sm"><i class="fa fa-calendar" aria-hidden="true"></i></button>
                    </div>
                    <div class="form-text"><fmt:message key="ddmmyyyy"/></div>
                </div>

                <!-- Action buttons -->
                <div class="d-flex justify-content-between align-items-center pt-2 border-top">
                    <div class="d-flex gap-2">
                        <%-- Off after the click: a second one would answer that all repeats exist already. --%>
                        <button type="submit" class="btn btn-primary btn-sm"
                                data-on-click="appointmentRepeat.disableAfterClick">
                            <fmt:message key="appointment.recurrence.create"/>
                        </button>
                        <c:if test="${stored}">
                        <button type="submit" class="btn btn-primary btn-sm"
                                formaction="${ctx}/appointment/appointmenteditrepeatbookingUpdate">
                            <fmt:message key="appointment.appointmentgrouprecords.btnGroupUpdate"/>
                        </button>
                        <button type="submit" class="btn btn-outline-secondary btn-sm"
                                formaction="${ctx}/appointment/appointmenteditrepeatbookingCancel">
                            <fmt:message key="appointment.appointmentgrouprecords.btnGroupCancel"/>
                        </button>
                        <button type="submit" class="btn btn-danger btn-sm"
                                formaction="${ctx}/appointment/appointmenteditrepeatbookingDelete"
                                data-on-click="appointmentRepeat.confirmDelete"
                                data-confirm-text="${carlos:forHtmlAttribute(deleteConfirmMsg)}">
                            <fmt:message key="appointment.appointmentgrouprecords.btnGroupDelete"/>
                        </button>
                        </c:if>
                    </div>
                    <div class="d-flex gap-2">
                        <button type="button" class="btn btn-outline-secondary btn-sm"
                                data-on-click="go-back">
                            <fmt:message key="global.btnBack"/>
                        </button>
                        <button type="button" class="btn btn-outline-secondary btn-sm"
                                data-on-click="appointmentRepeat.exit"
                                data-confirm-text="${carlos:forHtmlAttribute(exitConfirmMsg)}">
                            <fmt:message key="global.btnExit"/>
                        </button>
                    </div>
                </div>

            </div><%-- end .bg-light --%>

            <c:forEach var="field" items="${param}">
                <c:if test="${not fn:contains(',everyNum,everyUnit,dateUnit,endDate,search_mode,chart_no,', ','.concat(field.key).concat(','))}">
                <input type="hidden" name="${carlos:forHtmlAttribute(field.key)}" value="${carlos:forHtmlAttribute(field.value)}">
                </c:if>
            </c:forEach>
        </form>
        </c:otherwise>
        </c:choose>
    </div><%-- end .container --%>
    </body>
</html>
