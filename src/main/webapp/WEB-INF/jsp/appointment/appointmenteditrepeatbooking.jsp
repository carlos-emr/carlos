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
    - OWASP-encoded confirm dialogs for exit and delete actions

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
<%@ page errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="jakarta.tags.functions" prefix="fn" %>
<%@ taglib uri="carlos" prefix="carlos" %>

<fmt:setBundle basename="oscarResources"/>
<fmt:message var="exitConfirmMsg" key="appointment.appointmentgrouprecords.msgExitConfirmation"/>
<fmt:message var="deleteConfirmMsg" key="appointment.appointmentgrouprecords.msgDeleteConfirmation"/>
<c:set var="ctx" value="${pageContext.request.contextPath}"/>
<!DOCTYPE html>
<html lang="${pageContext.request.locale.language}">
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <meta charset="UTF-8">
        <title><fmt:message key="appointment.appointmentgrouprecords.title"/></title>
        <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>

        <!-- calendar stylesheet -->
        <link rel="stylesheet" type="text/css" media="all"
              href="${pageContext.request.contextPath}/share/calendar/calendar.css" title="win2k-cold-1"/>

        <!-- main calendar program -->
        <script type="text/javascript" src="${pageContext.request.contextPath}/share/calendar/calendar.js"></script>

        <!-- language for the calendar -->
        <script type="text/javascript"
                src="${pageContext.request.contextPath}/share/calendar/lang/<fmt:message key="global.javascript.calendar"/>"></script>

        <!-- the following script defines the Calendar.setup helper function, which makes
               adding a calendar a matter of 1 or 2 lines of code. -->
        <script type="text/javascript" src="${pageContext.request.contextPath}/share/calendar/calendar-setup.js"></script>

        <script type="text/javascript">
            function onCheck(a, b) {
                if (a.checked) {
                    document.getElementById("everyUnit").value = b;
                }
            }

            function onExit() {
                if (confirm("${carlos:forJavaScript(exitConfirmMsg)}")) {
                    window.close();
                }
            }
        </script>
    </head>

    <body>
    <div class="container">
        <c:if test="${not empty message}">
        <div id="recurrence-result" role="${applied ? 'status' : 'alert'}"
             class="alert ${applied ? 'alert-success' : 'alert-danger'}"><carlos:encode value="${message}"/></div>
        </c:if>
        <c:choose>
        <c:when test="${applied}">
        <button type="button" class="btn btn-primary" onclick="window.close()"><fmt:message key="global.btnClose"/></button>
        <script>
            if (window.opener && !window.opener.closed && typeof window.opener.refresh === 'function') {
                window.opener.refresh();
            }
        </script>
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
                    onclick="this.closest('.alert').style.display='none'"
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
              onkeydown="return event.key !== 'Enter' || event.target.tagName !== 'INPUT' || /^(submit|button|image|reset|file|color)$/.test(event.target.type);">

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
                            <option value="${number}" ${number == everyNum ? 'selected' : ''}>${number}</option>
                            </c:forEach>
                        </select>
                        <input type="hidden" name="everyUnit" id="everyUnit"
                               class="form-control form-control-sm" style="width: 8rem;"
                               value="${carlos:forHtmlAttribute(everyUnit)}" readonly>

                        </div>
                        <div class="form-check form-check-inline">
                            <input class="form-check-input" type="radio" name="dateUnit" id="dateUnitDay"
                                   value="day" ${everyUnit == 'day' ? 'checked' : ''} onclick='onCheck(this, "day")'>
                            <label class="form-check-label" for="dateUnitDay">
                                <fmt:message key="day"/>
                            </label>
                        </div>
                        <div class="form-check form-check-inline">
                            <input class="form-check-input" type="radio" name="dateUnit" id="dateUnitWeek"
                                   value="week" ${everyUnit == 'week' ? 'checked' : ''} onclick='onCheck(this, "week")'>
                            <label class="form-check-label" for="dateUnitWeek">
                                <fmt:message key="week"/>
                            </label>
                        </div>
                        <div class="form-check form-check-inline">
                            <input class="form-check-input" type="radio" name="dateUnit" id="dateUnitMonth"
                                   value="month" ${everyUnit == 'month' ? 'checked' : ''} onclick='onCheck(this, "month")'>
                            <label class="form-check-label" for="dateUnitMonth">
                                <fmt:message key="month"/>
                            </label>
                        </div>
                        <div class="form-check form-check-inline">
                            <input class="form-check-input" type="radio" name="dateUnit" id="dateUnitYear"
                                   value="year" ${everyUnit == 'year' ? 'checked' : ''} onclick='onCheck(this, "year")'>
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
                                onclick="setTimeout(() => { this.disabled = true; });">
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
                                onclick="return confirm('${carlos:forJavaScriptAttribute(deleteConfirmMsg)}');">
                            <fmt:message key="appointment.appointmentgrouprecords.btnGroupDelete"/>
                        </button>
                        </c:if>
                    </div>
                    <div class="d-flex gap-2">
                        <button type="button" class="btn btn-outline-secondary btn-sm"
                                onclick="window.history.go(-1); return false;">
                            <fmt:message key="global.btnBack"/>
                        </button>
                        <button type="button" class="btn btn-outline-secondary btn-sm"
                                onclick="onExit()">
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

    <script type="text/javascript">
        if (document.getElementById("endDate")) Calendar.setup({
            inputField: "endDate",      // id of the input field
            ifFormat: "%d/%m/%Y",       // format of the input field
            showsTime: false,            // will display a time selector
            button: "f_trigger_b",   // trigger for the calendar (button ID)
            singleClick: true,           // double-click mode
            step: 1                // show all years in drop-down boxes (instead of every other year as default)
        });
    </script>

    </body>
</html>
