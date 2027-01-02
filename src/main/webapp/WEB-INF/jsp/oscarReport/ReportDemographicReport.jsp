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

    SPDX-License-Identifier: GPL-3.0-or-later

--%>
<%--
    ReportDemographicReport.jsp
    Purpose: Demographic report builder for selecting output columns, filter conditions,
             saved queries, patient sets, and displaying tabular query results.
    Data (from DemographicReportController):
    - viewModel (DemographicReportViewModel): prepared options, checkbox/select state, and values
    - savedQueries: saved query list
    - titles, rows: query results when a report has been executed
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="jakarta.tags.functions" prefix="fn" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="global.btnBack" var="backLabel"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <meta charset="UTF-8"/>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
        <title>Demographic Report Tool</title>
        <carlos:stylesheet href="/share/calendar/calendar.css" media="all" title="win2k-cold-1"/>
        <c:if test="${viewModel.showScheduleNav}">
            <carlos:stylesheet href="/css/topnav.css"/>
        </c:if>
        <carlos:stylesheet href="/css/report/demographicReport.css"/>
        <carlos:script src="/share/calendar/calendar.js" defer="defer"/>
        <c:choose>
            <c:when test="${viewModel.calendarLanguageFile eq 'calendar-es.js'}">
                <carlos:script src="/share/calendar/lang/calendar-es.js" defer="defer"/>
            </c:when>
            <c:when test="${viewModel.calendarLanguageFile eq 'calendar-fr.js'}">
                <carlos:script src="/share/calendar/lang/calendar-fr.js" defer="defer"/>
            </c:when>
            <c:when test="${viewModel.calendarLanguageFile eq 'calendar-pl.js'}">
                <carlos:script src="/share/calendar/lang/calendar-pl.js" defer="defer"/>
            </c:when>
            <c:when test="${viewModel.calendarLanguageFile eq 'calendar-pt.js'}">
                <carlos:script src="/share/calendar/lang/calendar-pt.js" defer="defer"/>
            </c:when>
            <c:otherwise>
                <carlos:script src="/share/calendar/lang/calendar-en.js" defer="defer"/>
            </c:otherwise>
        </c:choose>
        <carlos:script src="/share/calendar/calendar-setup.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/report/demographicReport.js" defer="defer"/>
    </head>

    <body>
    <c:if test="${viewModel.showScheduleNav}">
        <jsp:include page="/WEB-INF/jsp/provider/mainMenu.jsp"/>
    </c:if>
    <div class="container" data-start="report.demographicReport">
    <div class="searchBox">

        <div style="background:#f5f5f5; padding:8px 15px; border-bottom:1px solid #ddd; margin-bottom:10px; display:flex; align-items:center; justify-content:space-between;">
            <h4 style="margin:0; font-size:18px;">
                <svg xmlns="http://www.w3.org/2000/svg" width="18" height="18" fill="currentColor" viewBox="0 0 16 16" style="vertical-align:text-bottom">
                    <path d="M1 2.5A1.5 1.5 0 0 1 2.5 1h3A1.5 1.5 0 0 1 7 2.5v3A1.5 1.5 0 0 1 5.5 7h-3A1.5 1.5 0 0 1 1 5.5zM2.5 2a.5.5 0 0 0-.5.5v3a.5.5 0 0 0 .5.5h3a.5.5 0 0 0 .5-.5v-3a.5.5 0 0 0-.5-.5zm6.5.5A1.5 1.5 0 0 1 10.5 1h3A1.5 1.5 0 0 1 15 2.5v3A1.5 1.5 0 0 1 13.5 7h-3A1.5 1.5 0 0 1 9 5.5zm1.5-.5a.5.5 0 0 0-.5.5v3a.5.5 0 0 0 .5.5h3a.5.5 0 0 0 .5-.5v-3a.5.5 0 0 0-.5-.5zM1 10.5A1.5 1.5 0 0 1 2.5 9h3A1.5 1.5 0 0 1 7 10.5v3A1.5 1.5 0 0 1 5.5 15h-3A1.5 1.5 0 0 1 1 13.5zm1.5-.5a.5.5 0 0 0-.5.5v3a.5.5 0 0 0 .5.5h3a.5.5 0 0 0 .5-.5v-3a.5.5 0 0 0-.5-.5zm6.5.5A1.5 1.5 0 0 1 10.5 9h3a1.5 1.5 0 0 1 1.5 1.5v3a1.5 1.5 0 0 1-1.5 1.5h-3A1.5 1.5 0 0 1 9 13.5zm1.5-.5a.5.5 0 0 0-.5.5v3a.5.5 0 0 0 .5.5h3a.5.5 0 0 0 .5-.5v-3a.5.5 0 0 0-.5-.5z"/>
                </svg>
                &nbsp;Demographic Report Tool
            </h4>
            <c:if test="${not viewModel.showScheduleNav}">
                <input type="button" name="button" id="demographicReportBackButton"
                       class="btn btn-sm btn-secondary"
                       value="${carlos:forHtmlAttribute(backLabel)}"
                       data-on-click="report.demographicReport.back"
                       data-report-index-url="${pageContext.request.contextPath}/report/ViewReportindex"/>
            </c:if>
        </div>

        <%-- A form of its own: a saved query brings its columns, so none has to be ticked to load it. --%>
        <form action="${pageContext.request.contextPath}/report/DemographicReportLoadQuery" method="get">
            <c:if test="${viewModel.showScheduleNav}">
                <input type="hidden" name="scheduleNav" value="1">
            </c:if>
            <div style="margin-bottom:10px; padding:5px 10px; background:#fafafa; border:1px solid #eee; border-radius:3px;">
                <select name="savedQuery" id="savedQuery" class="form-select form-select-sm" style="width:auto;display:inline-block">
                    <c:forEach var="savedQuery" items="${savedQueries}">
                        <option value="${carlos:forHtmlAttribute(savedQuery.id)}">${carlos:forHtmlContent(savedQuery.name)}</option>
                    </c:forEach>
                </select>
                <input type="submit" value="Load Query" class="btn btn-sm btn-secondary"/>
                <a href="${pageContext.request.contextPath}/oscarReport/ViewManageDemographicQueryFavourites">manage</a>
            </div>
        </form>

        <form action="${pageContext.request.contextPath}/report/DemographicReportRun" method="post"
              data-on-submit="report.demographicReport.validate">
            <c:if test="${viewModel.showScheduleNav}">
                <%-- Query submits rebuild the page; keep scheduleNav so the included top bar does not vanish. --%>
                <input type="hidden" name="scheduleNav" value="1">
            </c:if>

            <div class="row">
                <div class="col-md-4">
                    <div class="section-header">Search For</div>
                    <table class="table table-sm table-striped" style="font-size:13px;">
                        <c:forEach var="col" items="${viewModel.selectColumns}">
                            <tr>
                                <td>
                                    <input type="checkbox" name="select"
                                           id="${carlos:forHtmlAttribute(col.domId)}"
                                           value="${carlos:forHtmlAttribute(col.value)}"
                                           <c:if test="${col.domId eq 'select_demographic_no'}">data-on-change="report.demographicReport.toggleSetBox"</c:if>
                                           <c:if test="${col.checked}">checked</c:if>/>
                                </td>
                                <td>${carlos:forHtmlContent(col.label)}</td>
                            </tr>
                        </c:forEach>
                    </table>

                    <div style="padding:5px 0;">
                        <input type="text" name="queryName" id="queryName" class="form-control form-control-sm"
                               style="margin-bottom:5px;" placeholder="Query Name"
                               value="${carlos:forHtmlAttribute(viewModel.queryName)}"/>
                        <%-- The first button of the form is also the one for the Enter key. --%>
                        <input type="submit" value="Run Query" class="btn btn-sm btn-primary"/>
                        <input type="submit" value="Save Query" class="btn btn-sm btn-secondary"
                               formaction="${pageContext.request.contextPath}/report/DemographicReportSaveQuery"/>
                    </div>
                    <span id="submitPatientSet" style="display:block; margin-top:5px;">
                        <input type="submit" value="Run Query And Save to Patient Set" class="btn btn-sm btn-secondary"
                               formaction="${pageContext.request.contextPath}/report/DemographicReportSavePatientSet"/>
                        <input type="text" name="setName" class="form-control form-control-sm"
                               style="width:auto;display:inline-block;margin-top:3px;" placeholder="Set Name"
                               value="${carlos:forHtmlAttribute(viewModel.setName)}"/>
                    </span>
                </div>

                <div class="col-md-8">
                    <div class="section-header">Where</div>
                    <table class="table table-sm table-striped" style="font-size:13px;">
                        <tr>
                            <td style="width:120px;">AGE</td>
                            <td>
                                <select name="age" id="age" class="form-select form-select-sm" style="width:auto;display:inline-block">
                                    <c:forEach var="option" items="${viewModel.ageOptions}">
                                        <option value="${carlos:forHtmlAttribute(option.value)}"
                                                <c:if test="${option.selected}">selected</c:if>>${carlos:forHtmlContent(option.label)}</option>
                                    </c:forEach>
                                </select>
                                <input type="text" name="startYear" size="4" class="form-control form-control-sm"
                                       style="width:60px;display:inline-block"
                                       value="${carlos:forHtmlAttribute(viewModel.startYear)}"/>
                                <input type="text" name="endYear" size="4" class="form-control form-control-sm"
                                       style="width:60px;display:inline-block"
                                       value="${carlos:forHtmlAttribute(viewModel.endYear)}"/>
                            </td>
                        </tr>
                        <tr>
                            <td>Age Style</td>
                            <td>
                                Exact: <input type="radio" name="ageStyle" value="1"
                                              <c:if test="${viewModel.exactAgeChecked}">checked</c:if>/>
                                &nbsp; In the year: <input type="radio" name="ageStyle" value="2"
                                                           <c:if test="${viewModel.yearAgeChecked}">checked</c:if>/>
                                &nbsp; As of: <input type="text" name="asofDate" size="9" id="asofDate"
                                                     class="form-control form-control-sm" style="width:auto;display:inline-block"
                                                     value="${carlos:forHtmlAttribute(viewModel.asofDate)}"/>
                                <a id="date"><img title="Calendar" src="${pageContext.request.contextPath}/images/cal.gif" alt="Calendar" border="0"/></a>
                            </td>
                        </tr>
                        <tr>
                            <td>First Name</td>
                            <td>
                                <input type="text" name="firstName" id="firstName" class="form-control form-control-sm"
                                       style="width:auto;display:inline-block"
                                       value="${carlos:forHtmlAttribute(viewModel.firstName)}"/>
                                &nbsp; Last Name:
                                <input type="text" name="lastName" id="lastName" class="form-control form-control-sm"
                                       style="width:auto;display:inline-block"
                                       value="${carlos:forHtmlAttribute(viewModel.lastName)}"/>
                            </td>
                        </tr>
                        <tr>
                            <td>Roster Status</td>
                            <td>
                                <c:forEach var="option" items="${viewModel.rosterStatusOptions}">
                                    <label style="display:inline-block; margin-right:8px; font-weight:normal; font-size:12px;">
                                        <input type="checkbox" name="rosterStatus"
                                               value="${carlos:forHtmlAttribute(option.value)}"
                                               <c:if test="${option.checked}">checked</c:if>/> ${carlos:forHtmlContent(option.label)}
                                    </label>
                                </c:forEach>
                            </td>
                        </tr>
                        <tr>
                            <td>Sex</td>
                            <td>
                                <select name="sex" id="sex" class="form-select form-select-sm" style="width:auto;display:inline-block">
                                    <c:forEach var="option" items="${viewModel.sexOptions}">
                                        <option value="${carlos:forHtmlAttribute(option.value)}"
                                                <c:if test="${option.selected}">selected</c:if>>${carlos:forHtmlContent(option.label)}</option>
                                    </c:forEach>
                                </select>
                            </td>
                        </tr>
                        <tr>
                            <td>Provider No</td>
                            <td>
                                <ul id="provider">
                                    <c:forEach var="option" items="${viewModel.providerOptions}">
                                        <li>${carlos:forHtmlContent(option.label)}
                                            <input type="checkbox" name="providerNo"
                                                   value="${carlos:forHtmlAttribute(option.value)}"
                                                   <c:if test="${option.checked}">checked</c:if>/>
                                        </li>
                                    </c:forEach>
                                </ul>
                            </td>
                        </tr>
                        <tr>
                            <td>Patient Status</td>
                            <td>
                                <c:forEach var="option" items="${viewModel.patientStatusOptions}">
                                    <label style="display:inline-block; margin-right:8px; font-weight:normal; font-size:12px;">
                                        <input type="checkbox" name="patientStatus"
                                               value="${carlos:forHtmlAttribute(option.value)}"
                                               <c:if test="${option.checked}">checked</c:if>/> ${carlos:forHtmlContent(option.label)}
                                    </label>
                                </c:forEach>
                            </td>
                        </tr>
                        <tr>
                            <td>Demographic ID(s)</td>
                            <td>
                                <textarea name="demoIds" class="form-control form-control-sm" rows="3"
                                          style="width:100%;">${carlos:forHtmlContent(viewModel.demoIds)}</textarea>
                            </td>
                        </tr>
                        <tr>
                            <td>Order By</td>
                            <td>
                                <select name="orderBy" id="orderBy" class="form-select form-select-sm" style="width:auto;display:inline-block">
                                    <c:forEach var="option" items="${viewModel.orderByOptions}">
                                        <option value="${carlos:forHtmlAttribute(option.value)}"
                                                <c:if test="${option.selected}">selected</c:if>>${carlos:forHtmlContent(option.label)}</option>
                                    </c:forEach>
                                </select>
                            </td>
                        </tr>
                        <tr>
                            <td>Limit Results to</td>
                            <td>
                                <select name="resultNum" id="resultNum" class="form-select form-select-sm" style="width:auto;display:inline-block">
                                    <c:forEach var="option" items="${viewModel.resultLimitOptions}">
                                        <option value="${carlos:forHtmlAttribute(option.value)}"
                                                <c:if test="${option.selected}">selected</c:if>>${carlos:forHtmlContent(option.label)}</option>
                                    </c:forEach>
                                </select>
                            </td>
                        </tr>
                    </table>
                </div>
            </div>
        </form>

        <c:if test="${rows != null}">
            <div style="margin-top:15px;">
                <div class="section-header">Search Returned: ${fn:length(rows)} Results</div>
                <table class="table table-sm table-striped table-bordered" style="font-size:13px;">
                    <tr>
                        <c:forEach var="title" items="${titles}">
                            <th>${carlos:forHtmlContent(title)}</th>
                        </c:forEach>
                    </tr>
                    <c:forEach var="row" items="${rows}">
                        <tr>
                            <c:forEach var="str" items="${row}">
                                <td>
                                    <c:choose>
                                        <c:when test="${empty str}">&nbsp;</c:when>
                                        <c:otherwise>${carlos:forHtmlContent(str)}</c:otherwise>
                                    </c:choose>
                                </td>
                            </c:forEach>
                        </tr>
                    </c:forEach>
                </table>
            </div>
        </c:if>

    </div>
    </div>
    </body>
</html>
