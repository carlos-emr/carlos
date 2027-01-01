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

<!--
    Search Next Appointment
    ================================
    Purpose: Search feature to find open appointment slots

    Features:
    - HTML5 compliant
    - Bootstrap 5 responsive grid (flex-based, auto-reformat by screen size)
    - Alert banner area for JS-driven error/warning messages
    - Form controls using Bootstrap form-control / form-control-sm classes

    @since 2020
-->



<%@ page contentType="text/html; charset=UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1.0">
    <title><fmt:message key="appointment.searchnext.title"/></title>

    <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>

 <!--   The global-head.jspf fragment provides:
        - Viewport meta tag for responsive design
        - global.js (legacy focus/refresh helpers)
        - jQuery 3.7.1
        - Bootstrap 5.3.3 (JS bundle + CSS)
        - jQuery UI 1.14.2 CSS (JS must be included page-specifically where dialogs/widgets are needed)
        - Font Awesome 6.7.2 (icon library)
        - searchBox.css (shared search/form styles)
        - global.css (CARLOS design tokens and common classes)
    -->

    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/appointment/appointmentsearch.js" defer="defer"/>
</head>
<body>

<!-- ================================================================
     CONTAINER — outermost wrapper; constrains max-width and centers
     content on large screens while staying full-width on mobile.
     ================================================================ -->
<div class="container">
<form name="searchForm" action="${pageContext.request.contextPath}/appointment/appointmentsearchResults" method="get"
      data-on-submit="appointmentsearch.validate"
      data-invalid-time-text="Start time must be less than end time.">
    <!-- ============================================================
         ALERT BANNER — hidden by default; shown via JavaScript when
         a server-side or client-side error needs to be surfaced.
         Usage: document.getElementById('jsAlertText').textContent = msg;
                document.getElementById('jsAlertBanner').style.display = '';
         ============================================================ -->
    <div id="jsAlertBanner"
         class="alert alert-danger alert-dismissible"
         style="display:none"
         role="alert">
        <span id="jsAlertText"></span>
        <button type="button"
                class="btn-close"
                data-on-click="appointmentsearch.dismissAlert"
                aria-label="Close"></button>
    </div>

    <!-- ============================================================
         PAGE HEADER BAR — short title + long title (icon optional).
         Mirrors the OSCAR MainTableTopRow / TopStatusBar pattern.
         Structure:
           [icon?] [Short Title]   [Long Title .....................]
         ============================================================ -->
    <div class="page-header-bar d-flex align-items-center justify-content-between
                py-2 mb-3 border-bottom" id="header">
        <div class="d-flex align-items-center gap-2">
            <!--
                Optional Fontawesome Icon — replace "bi-file-earmark-text"
                with any icon from https://icons.getbootstrap.com/
                or remove the <i> tag entirely if no icon is needed.
            -->
            <i class="fa-solid fa-magnifying-glass"></i>
            <span class="fw-semibold"><fmt:message key="appointment.searchnext.2ndtitle"/></span>
        </div>
        <div class="text-muted small"></div>
    </div>

    <!-- ============================================================
         MAIN CONTENT WRAPPER — light background card to separate
         page content from the body background.
         ============================================================ -->
    <div class="bg-light border rounded p-2">

            <!-- ==================================================
                 CONTENT ROW — two-column layout:
                   col-12 col-md-2 : left sidebar  (OSCAR left col)
                   col-12 col-md-10: right content (OSCAR right col)
                 On small screens both columns stack vertically.
                 ================================================== -->
            <div class="row g-2">

                <!-- LEFT SIDEBAR COLUMN
                     Mirrors: MainTableLeftColumn
                     Contains navigation links / contextual actions. -->
                <div class="col-12 col-md-2">
                    <nav class="d-flex flex-column gap-1" aria-label="Sidebar navigation">
                    </nav>
                </div>

                <!-- RIGHT CONTENT COLUMN
                     Mirrors: MainTableRightColumn
                     Contains the primary form and data entry area. -->
                <div class="col-12 col-md-10">

                    <div class="row mb-3">
                        <label for="provider_no" class="col-sm-4 col-form-label">
                            <fmt:message key="appointment.searchnext.provider"/>:
                        </label>
                        <select name="provider_no" id="provider_no" class="form-control form-select w-50">
                            <option value=""><fmt:message key="provider.appointmentprovideradminmonth.formAllProviders"/></option>
                            <c:forEach var="provider" items="${providers}">
                            <option value="${carlos:forHtmlAttribute(provider.providerNo)}" <c:if test="${provider.providerNo eq form.provider_no}">selected="selected"</c:if>><carlos:encode value="${provider.formattedName}"/></option>
                            </c:forEach>
                        </select>
                    </div>

                    <div class="row mb-3">
                         <label for="dayOfWeek" class="col-sm-4 col-form-label">
                            <fmt:message key="appointment.searchnext.day_of_week"/>:
                        </label>
                        <select name="dayOfWeek" id="dayOfWeek" class="form-select w-50">
                            <option value="daily" <c:if test="${form.dayOfWeek eq 'daily'}">selected="selected"</c:if>><fmt:message key="admin.jobs.everyWeekday"/></option>
                            <option value="2" <c:if test="${form.dayOfWeek eq '2'}">selected="selected"</c:if>><fmt:message key="admin.jobs.monday"/></option>
                            <option value="3" <c:if test="${form.dayOfWeek eq '3'}">selected="selected"</c:if>><fmt:message key="admin.jobs.tuesday"/></option>
                            <option value="4" <c:if test="${form.dayOfWeek eq '4'}">selected="selected"</c:if>><fmt:message key="admin.jobs.wednesday"/></option>
                            <option value="5" <c:if test="${form.dayOfWeek eq '5'}">selected="selected"</c:if>><fmt:message key="admin.jobs.thursday"/></option>
                            <option value="6" <c:if test="${form.dayOfWeek eq '6'}">selected="selected"</c:if>><fmt:message key="admin.jobs.friday"/></option>
                            <option value="7" <c:if test="${form.dayOfWeek eq '7'}">selected="selected"</c:if>><fmt:message key="admin.jobs.saturday"/></option>
                            <option value="1" <c:if test="${form.dayOfWeek eq '1'}">selected="selected"</c:if>><fmt:message key="admin.jobs.sunday"/></option>
                        </select>
                    </div>

                    <div class="row mb-3">
                         <label for="startTime" class="col-sm-4 col-form-label">
                            <fmt:message key="appointment.searchnext.time_of_day"/>:
                        </label>

                        <select name="startTime" id="startTime" class="form-select w-25">
                            <c:forEach var="hour" begin="0" end="23">
                            <option value="${carlos:forHtmlAttribute(hour)}" <c:if test="${hour eq form.startTime}">selected="selected"</c:if>>${hour lt 10 ? '0' : ''}<carlos:encode value="${hour}"/>:00</option>
                            </c:forEach>
                        </select>
                        &nbsp;<fmt:message key="appointment.searchnext.to"/>&nbsp;
                        <select name="endTime" id="endTime"  class="form-select w-25">
                            <c:forEach var="hour" begin="1" end="24">
                            <option value="${carlos:forHtmlAttribute(hour)}" <c:if test="${hour eq form.endTime}">selected="selected"</c:if>>${hour lt 10 ? '0' : ''}<carlos:encode value="${hour}"/>:00</option>
                            </c:forEach>
                        </select>
                    </div>

                    <div class="row mb-3">
                         <label for="code" class="col-sm-4 col-form-label">
                            <fmt:message key="appointment.searchnext.appt_type"/>:
                        </label>
                        <select name="code" id="code" class="form-select w-50">
                            <option value=""><fmt:message key="SearchDrug.searchParam.any"/></option>
                            <c:forEach var="code" items="${codes}">
                            <c:set var="letter" value="${code.code}"/>
                            <option value="${carlos:forHtmlAttribute(letter)}" <c:if test="${letter.toString() eq form.code}">selected="selected"</c:if>><carlos:encode value="${letter} - ${code.description}"/></option>
                            </c:forEach>
                        </select>
                    </div>
                    
                    <div class="row mb-3">
                         <label for="numberOfResults" class="col-sm-4 col-form-label">
                            <fmt:message key="appointment.searchnext.num_results"/>:
                        </label>
                        <select name="numberOfResults" id="numberOfResults" class="form-select w-50">
                            <c:forEach var="number" begin="1" end="10">
                            <option value="${carlos:forHtmlAttribute(number)}" <c:if test="${number eq form.numberOfResults}">selected="selected"</c:if>><carlos:encode value="${number}"/></option>
                            </c:forEach>
                        </select>
                    </div>

                    <!-- Primary action -->
                    <div class="mb-2">
                        <button type="submit" class="btn btn-primary btn-sm">
                            <fmt:message key="global.btnSubmit"/>
                        </button>
                        &nbsp;&nbsp;
                        <button type="button" class="btn btn-secondary btn-sm" data-on-click="appointmentsearch.back">
                            <fmt:message key="global.btnBack"/>
                        </button>
                    </div>
                    
                    <c:if test="${results ne null}">
                    <br>
                    <table style="width:100%" class="table table-hover"
                           data-add-url="${pageContext.request.contextPath}/appointment/addappointment">
                        <tr>
                            <th style="width:20%"><fmt:message key="appointment.searchnext.date"/></th>
                            <th style="width:20%"><fmt:message key="appointment.searchnext.time"/></th>
                            <th style="width:60%"><fmt:message key="appointment.searchnext.provider"/></th>
                        </tr>
                        <c:forEach var="result" items="${results}">
                        <tr class="appointment-search-result"
                            data-on-click="appointmentsearch.selectSlot"
                            data-provider-no="${carlos:forHtmlAttribute(result.providerNo)}"
                            data-year="${carlos:forHtmlAttribute(result.year)}"
                            data-month="${carlos:forHtmlAttribute(result.month)}"
                            data-day="${carlos:forHtmlAttribute(result.day)}"
                            data-start-time="${carlos:forHtmlAttribute(result.startTime)}"
                            data-end-time="${carlos:forHtmlAttribute(result.endTime)}"
                            data-duration="${carlos:forHtmlAttribute(result.duration)}">
                            <td><carlos:encode value="${result.year}"/>-<carlos:encode value="${result.month}"/>-<carlos:encode value="${result.day}"/></td>
                            <td><carlos:encode value="${result.startTime}"/></td>
                            <td><carlos:encode value="${result.provider.formattedName}"/></td>
                        </tr>
                        </c:forEach>
                    </table>
                    </c:if>
                    <br>
                </div><!-- end right column -->
            </div><!-- end .row -->

        </form>

    </div><!-- end .bg-light -->

</div><!-- end .container -->

</body>
</html>
