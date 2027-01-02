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
  Purpose: Render the provider visit-report controls and report navigation.
  Data (from OntarioReportController):
  - page (VisitReportViewModel): filters, provider options, print criteria,
    and optional Larry Kain or Visit Report summary data.
  @since 2026-09-17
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
    <meta charset="UTF-8"/>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title>Reports</title>
    <carlos:stylesheet href="/css/fontawesome-all.min.css"/>
    <carlos:stylesheet href="/library/flatpickr/flatpickr.min.css"/>
    <carlos:stylesheet href="/css/report-print.css"/>
    <carlos:stylesheet href="/css/report/visitControl.css"/>
    <carlos:script src="/library/flatpickr/flatpickr.min.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/report/visitControl.js" defer="defer"/>
</head>
<body>
<div data-start="report.visitControl">
    <div class="d-print-none report-print-hide visit-manage-link-wrap">
        <a class="visit-manage-link"
           href="${pageContext.request.contextPath}/oscarReport/ViewManageProvider?action=visitreport"
           data-on-click="open-window"
           data-window="manageProviders"
           data-window-size="720x700">Manage Visit Report Providers</a>
    </div>

    <div class="pb-2 mt-4 mb-3 border-bottom">
        <h3>
            <fmt:message key="oscarReport.oscarReportVisitControl.title"/>
            <div class="float-end">
                <button type="button" name="print" data-on-click="print-page"
                        class="btn d-print-none report-print-hide">
                    <i class="fa-solid fa-print"></i>
                    <fmt:message key="global.btnPrint"/>
                </button>
            </div>
        </h3>
    </div>

    <form action="${pageContext.request.contextPath}/oscarReport/ViewOscarReportVisitControl"
          class="card card-body bg-body-tertiary d-print-none report-print-hide" id="visitForm">
        <fieldset>
            <h4>
                <fmt:message key="oscarReport.oscarReportVisitControl.title"/>
                <br> <small>Please select the report type, provider and service begin and end dates.</small>
            </h4>
            <div class="mb-3">
                <label class="form-label">Select Report</label>
                <div>
                    <div class="form-check form-check-inline">
                        <input class="form-check-input" type="radio" id="reportActionLk"
                               name="reportAction" data-on-click="report.visitControl.toggleProvider" value="lk"
                               <c:if test="${page.larryKainSelected}">checked</c:if>>
                        <label class="form-check-label" for="reportActionLk"><fmt:message key="oscarReport.oscarReportVisitControl.msgLarryKainReport"/></label>
                    </div>
                    <div class="form-check form-check-inline">
                        <input class="form-check-input" type="radio" id="reportActionVr"
                               name="reportAction" data-on-click="report.visitControl.toggleProvider" value="vr"
                               <c:if test="${page.visitReportSelected}">checked</c:if>>
                        <label class="form-check-label" for="reportActionVr"><fmt:message key="oscarReport.oscarReportVisitControl.msgVisitReport"/></label>
                    </div>
                </div>
            </div>
            <div class="mb-3" id="providerDiv">
                <label class="form-label" for="providerview">Provider</label>
                <div>
                    <select id="providerview" name="providerview"
                            <c:if test="${page.larryKainSelected}">disabled</c:if>>
                        <option value="%">
                            <fmt:message key="oscarReport.oscarReportVisitControl.msgSelectProviderAll"/>
                        </option>
                        <c:forEach var="provider" items="${page.providers}">
                            <option value="${carlos:forHtmlAttribute(provider.providerNo)}">${carlos:forHtmlContent(provider.formattedName)}</option>
                        </c:forEach>
                    </select>
                </div>
            </div>

            <div class="mb-3">
                <label class="form-label" for="xml_vdate">Service Date Begin</label>
                <div>
                    <input type="text" id="xml_vdate" name="xml_vdate"
                           value="${carlos:forHtmlAttribute(page.xmlVdate)}">
                </div>
            </div>
            <div class="mb-3">
                <label class="form-label" for="xml_appointment_date">Service Date End</label>
                <div>
                    <input type="text" id="xml_appointment_date" name="xml_appointment_date"
                           value="${carlos:forHtmlAttribute(page.xmlAppointmentDate)}">
                </div>
            </div>
            <div class="mb-3">
                <div>
                    <button type="submit" class="btn btn-primary">
                        <fmt:message key="oscarReport.oscarReportVisitControl.btnCreateReport"/>
                    </button>
                </div>
            </div>
        </fieldset>
    </form>

    <c:choose>
        <c:when test="${not page.reportShown}">
            <p>&nbsp;</p>
        </c:when>
        <c:otherwise>
            <div class="report-print-only" id="visitReportPrintCriteria">
                <c:choose>
                    <c:when test="${page.larryKainSelected}">
                        <strong>Larry Kain Report</strong> &mdash;
                    </c:when>
                    <c:otherwise>
                        <strong>Provider:</strong> ${carlos:forHtmlContent(page.printProviderLabel)} &mdash;
                    </c:otherwise>
                </c:choose>
                <strong>Service dates:</strong>
                <c:choose>
                    <c:when test="${empty page.xmlVdate}">earliest</c:when>
                    <c:otherwise>${carlos:forHtmlContent(page.xmlVdate)}</c:otherwise>
                </c:choose>
                to
                <c:choose>
                    <c:when test="${empty page.xmlAppointmentDate}">today</c:when>
                    <c:otherwise>${carlos:forHtmlContent(page.xmlAppointmentDate)}</c:otherwise>
                </c:choose>
            </div>
            <c:if test="${not empty page.larryKain}">
                <%@ include file="oscarReportVisit_lk.jspf" %>
            </c:if>
            <c:if test="${not empty page.visitReport}">
                <%@ include file="oscarReportVisit_vr.jspf" %>
            </c:if>
        </c:otherwise>
    </c:choose>
</div>
</body>
</html>
