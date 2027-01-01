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
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="global.javascript.calendar" var="calendarLang"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <meta charset="UTF-8"/>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
    <title><fmt:message key="oscarprevention.index.oscarpreventiontitre"/></title>
    <carlos:stylesheet href="/share/calendar/calendar.css" media="all" title="win2k-cold-1"/>
    <carlos:stylesheet href="/css/carlosPage.css"/>
    <carlos:stylesheet href="/css/prevention/preventionReporting.css"/>
    <carlos:script src="/share/calendar/calendar.js" defer="defer"/>
    <carlos:script src="/share/calendar/lang/${calendarLang}" defer="defer"/>
    <carlos:script src="/share/calendar/calendar-setup.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/prevention/preventionReporting.js" defer="defer"/>
</head>
<body>
<div class="container" data-start="prevention.reporting">
    <div class="searchBox">
        <div class="prevention-report-header">
            <h4 class="prevention-report-title">
                <svg xmlns="http://www.w3.org/2000/svg" width="18" height="18" fill="currentColor" viewBox="0 0 16 16" class="prevention-report-icon" aria-hidden="true">
                    <path d="M1 2.5A1.5 1.5 0 0 1 2.5 1h3A1.5 1.5 0 0 1 7 2.5v3A1.5 1.5 0 0 1 5.5 7h-3A1.5 1.5 0 0 1 1 5.5zM2.5 2a.5.5 0 0 0-.5.5v3a.5.5 0 0 0 .5.5h3a.5.5 0 0 0 .5-.5v-3a.5.5 0 0 0-.5-.5zm6.5.5A1.5 1.5 0 0 1 10.5 1h3A1.5 1.5 0 0 1 15 2.5v3A1.5 1.5 0 0 1 13.5 7h-3A1.5 1.5 0 0 1 9 5.5zm1.5-.5a.5.5 0 0 0-.5.5v3a.5.5 0 0 0 .5.5h3a.5.5 0 0 0 .5-.5v-3a.5.5 0 0 0-.5-.5zM1 10.5A1.5 1.5 0 0 1 2.5 9h3A1.5 1.5 0 0 1 7 10.5v3A1.5 1.5 0 0 1 5.5 15h-3A1.5 1.5 0 0 1 1 13.5zm1.5-.5a.5.5 0 0 0-.5.5v3a.5.5 0 0 0 .5.5h3a.5.5 0 0 0 .5-.5v-3a.5.5 0 0 0-.5-.5zm6.5.5A1.5 1.5 0 0 1 10.5 9h3a1.5 1.5 0 0 1 1.5 1.5v3a1.5 1.5 0 0 1-1.5 1.5h-3A1.5 1.5 0 0 1 9 13.5zm1.5-.5a.5.5 0 0 0-.5.5v3a.5.5 0 0 0 .5.5h3a.5.5 0 0 0 .5-.5v-3a.5.5 0 0 0-.5-.5z"/>
                </svg>
                &nbsp;<fmt:message key="prevention.reporting.title"/>
            </h4>
        </div>

        <form action="${pageContext.request.contextPath}/prevention/PreventionReport" method="get">
            <table class="table table-sm prevention-report-filters" role="presentation">
                <tr>
                    <td class="prevention-report-label-col"><label for="patientSet"><fmt:message key="prevention.reporting.patientDemographicQuery"/></label></td>
                    <td>
                        <select name="patientSet" id="patientSet" class="form-select form-select-sm prevention-report-inline-control">
                            <option value="-1" ${page.patientSet eq '-1' ? 'selected="selected"' : ''}><fmt:message key="prevention.reporting.selectQuery"/></option>
                            <c:forEach items="${page.queryTypes}" var="query">
                                <option value="${carlos:forHtmlAttribute(query.id)}" ${page.patientSet eq query.id ? 'selected="selected"' : ''}><carlos:encode value="${query.name}"/></option>
                            </c:forEach>
                        </select>
                    </td>
                </tr>
                <tr>
                    <td><label for="prevention"><fmt:message key="prevention.reporting.prevention"/></label></td>
                    <td>
                        <select name="prevention" id="prevention" class="form-select form-select-sm prevention-report-inline-control">
                            <option value="-1" ${page.prevention eq '-1' ? 'selected="selected"' : ''}><fmt:message key="prevention.reporting.selectPrevention"/></option>
                            <option value="Mammogram" ${page.prevention eq 'Mammogram' ? 'selected="selected"' : ''}><fmt:message key="prevention.reporting.breast"/></option>
                            <option value="PAP" ${page.prevention eq 'PAP' ? 'selected="selected"' : ''}><fmt:message key="prevention.reporting.cervical"/></option>
                            <option value="ChildImmunizations" ${page.prevention eq 'ChildImmunizations' ? 'selected="selected"' : ''}><fmt:message key="prevention.reporting.childImmunizations"/></option>
                            <option value="FOBT" ${page.prevention eq 'FOBT' ? 'selected="selected"' : ''}><fmt:message key="prevention.reporting.colorectal"/></option>
                            <option value="Flu" ${page.prevention eq 'Flu' ? 'selected="selected"' : ''}><fmt:message key="prevention.reporting.flu"/></option>
                        </select>
                    </td>
                </tr>
                <tr>
                    <td><label for="asofDate"><fmt:message key="prevention.reporting.asOf"/></label></td>
                    <td>
                        <input type="text" name="asofDate" size="9" id="asofDate" class="form-control form-control-sm prevention-report-inline-control" value="${carlos:forHtmlAttribute(page.asofDate)}"/>
                        <fmt:message key="prevention.reporting.calendar" var="calendarLabel"/>
                        <button type="button" id="date" class="plain-button" aria-label="${carlos:forHtmlAttribute(calendarLabel)}"><img title="${carlos:forHtmlAttribute(calendarLabel)}" src="${pageContext.request.contextPath}/images/cal.gif" alt="${carlos:forHtmlAttribute(calendarLabel)}"/></button>
                    </td>
                </tr>
            </table>
            <div class="prevention-report-submit-row">
                <fmt:message key="prevention.reporting.runReport" var="runReportLabel"/>
                <input type="submit" value="${carlos:forHtmlAttribute(runReportLabel)}" class="btn btn-sm btn-primary"/>
            </div>
        </form>
    </div>

    <c:if test="${page.preventionDateReview}">
        <div class="alert alert-warning" role="alert">Prevention timing requires review before this report can run.</div>
    </c:if>

    <c:if test="${page.hasReport}">
        <div class="prevention-report-results">
            <c:if test="${page.unreadablePatients gt 0}">
                <div class="alert alert-danger" role="alert" id="preventionReportIncomplete">
                    <fmt:message key="prevention.reporting.incomplete" var="incompleteMessage">
                        <fmt:param value="${page.unreadablePatients}"/>
                    </fmt:message>
                    <carlos:encode value="${incompleteMessage}"/>
                </div>
            </c:if>
            <c:if test="${page.eligibilityReview}">
                <div class="alert alert-warning" role="alert">
                    <fmt:message key="prevention.reporting.eligibilityReviewNotice"/>
                </div>
            </c:if>

            <form name="frmBatchBill" action="" method="get">
                <input type="hidden" name="clinic_view" value="${carlos:forHtmlAttribute(page.clinicView)}"/>

                <div class="prevention-report-summary">
                    <span class="prevention-report-summary-item"><fmt:message key="prevention.reporting.totalPatients"/>: <strong><carlos:encode value="${page.totalPatients}"/></strong></span>
                    <c:if test="${not page.eligibilityReview}">
                        <span class="prevention-report-summary-item"><fmt:message key="prevention.reporting.ineligible"/>: <strong><carlos:encode value="${page.ineligible}"/></strong></span>
                        <span class="prevention-report-summary-item"><fmt:message key="prevention.reporting.upToDate"/>: <strong><carlos:encode value="${page.up2date}"/> = <carlos:encode value="${page.percent}"/>%</strong></span>
                    </c:if>
                    <span class="prevention-report-summary-item"><carlos:encode value="${page.patientSet}"/></span>
                </div>

                <table id="preventionTable" class="sortable table table-sm table-bordered prevention-report-table">
                    <thead>
                    <tr>
                        <th scope="col" class="unsortable">#</th>
                        <th scope="col"><fmt:message key="prevention.reporting.demoNo"/></th>
                        <th scope="col"><fmt:message key="prevention.reporting.dob"/></th>
                        <th scope="col"><fmt:message key="prevention.reporting.ageAsOf"/><br/><carlos:encode value="${page.asDateDisplay}"/></th>
                        <th scope="col"><fmt:message key="prevention.reporting.sex"/></th>
                        <th scope="col"><fmt:message key="prevention.reporting.lastname"/></th>
                        <th scope="col"><fmt:message key="prevention.reporting.firstname"/></th>
                        <c:if test="${page.childImmunizations}">
                            <th scope="col"><fmt:message key="prevention.reporting.guardian"/></th>
                        </c:if>
                        <th scope="col"><fmt:message key="prevention.reporting.phone"/></th>
                        <th scope="col"><fmt:message key="prevention.reporting.email"/></th>
                        <th scope="col"><fmt:message key="prevention.reporting.address"/></th>
                        <th scope="col"><fmt:message key="prevention.reporting.nextAppt"/></th>
                        <th scope="col"><fmt:message key="prevention.reporting.status"/></th>
                        <c:if test="${page.childImmunizations}">
                            <th scope="col">Shot #</th>
                        </c:if>
                        <th scope="col">Months Since</th>
                        <th scope="col">Last Procedure</th>
                        <th scope="col">Roster Physician</th>
                    </tr>
                    </thead>
                    <tbody>
                    <c:forEach items="${page.rows}" var="row" varStatus="line">
                        <c:choose>
                            <c:when test="${row.unreadablePatient}">
                                <tr class="prevention-report-unreadable">
                                    <td>${line.count}</td>
                                    <td><carlos:encode value="${row.demographicNo}"/></td>
                                    <td></td>
                                    <td></td>
                                    <td></td>
                                    <td><fmt:message key="prevention.reporting.patientUnreadable"/></td>
                                    <td></td>
                                    <c:if test="${page.childImmunizations}">
                                        <td></td>
                                    </c:if>
                                    <td></td>
                                    <td></td>
                                    <td></td>
                                    <td></td>
                                    <td><span class="badge bg-dark"><fmt:message key="prevention.reporting.unreadable"/></span></td>
                                    <c:if test="${page.childImmunizations}">
                                        <td>------</td>
                                    </c:if>
                                    <td>------</td>
                                    <td>------</td>
                                    <td></td>
                                </tr>
                            </c:when>
                            <c:otherwise>
                                <tr>
                                    <td>${line.count}</td>
                                    <td>
                                        <a href="${pageContext.request.contextPath}${carlos:forHtmlAttribute(row.demographicUrl)}"
                                           data-on-click="open-window" data-window="MasterDemographic" data-window-size="724x964" rel="noopener"><carlos:encode value="${row.demographicNo}"/></a>
                                    </td>
                                    <td><carlos:encode value="${row.dob}"/></td>
                                    <td><carlos:encode value="${row.ageAsOf}"/></td>
                                    <td><carlos:encode value="${row.sex}"/></td>
                                    <td><carlos:encode value="${row.lastName}"/></td>
                                    <td><carlos:encode value="${row.firstName}"/></td>
                                    <c:choose>
                                        <c:when test="${page.childImmunizations}">
                                            <td><carlos:encode value="${row.sdmName}"/>&nbsp;</td>
                                            <td><carlos:encode value="${row.sdmPhone}"/>&nbsp;</td>
                                            <td><carlos:encode value="${row.sdmEmail}"/>&nbsp;</td>
                                            <td><carlos:encode value="${row.sdmAddress}"/>&nbsp;</td>
                                            <td><carlos:encode value="${row.nextAppt}"/></td>
                                            <td>
                                                <span class="badge ${carlos:forHtmlAttribute(row.badgeClass)}"><c:choose><c:when test="${row.unreadableState}"><fmt:message key="prevention.reporting.unreadable"/></c:when><c:when test="${row.eligibilityReviewState}"><fmt:message key="prevention.reporting.eligibilityReview"/></c:when><c:otherwise><carlos:encode value="${row.state}"/></c:otherwise></c:choose></span>
                                            </td>
                                            <td><carlos:encode value="${row.numShots}"/></td>
                                            <td><carlos:encode value="${row.numMonths}"/></td>
                                            <td><carlos:encode value="${row.lastDate}"/></td>
                                        </c:when>
                                        <c:otherwise>
                                            <td>
                                                <c:if test="${not empty row.phoneHome}">H: <carlos:encode value="${row.phoneHome}"/><c:if test="${not empty row.phoneHomeExt}"> x<carlos:encode value="${row.phoneHomeExt}"/></c:if></c:if>
                                                <c:if test="${not empty row.phoneWork}"><br/>W: <carlos:encode value="${row.phoneWork}"/><c:if test="${not empty row.phoneWorkExt}"> x<carlos:encode value="${row.phoneWorkExt}"/></c:if></c:if>
                                                <c:if test="${not empty row.phoneCell}"><br/>C: <carlos:encode value="${row.phoneCell}"/></c:if>
                                            </td>
                                            <td><carlos:encode value="${row.email}"/></td>
                                            <td><carlos:encode value="${row.address}"/></td>
                                            <td><carlos:encode value="${row.nextAppt}"/></td>
                                            <td>
                                                <span class="badge ${carlos:forHtmlAttribute(row.badgeClass)}"><c:choose><c:when test="${row.unreadableState}"><fmt:message key="prevention.reporting.unreadable"/></c:when><c:when test="${row.eligibilityReviewState}"><fmt:message key="prevention.reporting.eligibilityReview"/></c:when><c:otherwise><carlos:encode value="${row.state}"/></c:otherwise></c:choose></span>
                                                <c:if test="${row.papResultPending}">
                                                    <span class="badge bg-warning text-dark"><fmt:message key="prevention.reporting.papResultPending"/></span>
                                                </c:if>
                                            </td>
                                            <td><carlos:encode value="${row.numMonths}"/></td>
                                            <td><carlos:encode value="${row.lastDate}"/></td>
                                        </c:otherwise>
                                    </c:choose>
                                    <td><carlos:encode value="${row.rosterPhysician}"/></td>
                                </tr>
                            </c:otherwise>
                        </c:choose>
                    </c:forEach>
                    </tbody>
                </table>
                <div class="prevention-report-footer-spacer"></div>
            </form>
        </div>
    </c:if>
</div>
</body>
</html>
