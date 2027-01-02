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
    Printable appointment day sheet rendered from DaySheetPageViewModel prepared by ReportDaySheetController.
    @since 2027-01-01
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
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
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/report/reportDaySheet.js" defer="defer"/>
        <title><fmt:message key="report.reportdaysheet.title"/></title>
        <style type="text/css" media="print">
            .searchBox { display: none; }
        </style>
    </head>
    <body>
    <fmt:message key="report.reportdaysheet.btnPrint" var="btnPrintLabel"/>
    <fmt:message key="global.btnExit" var="btnExitLabel"/>
    <div class="container">
    <div class="searchBox">
        <div style="background:#f5f5f5; padding:8px 15px; border-bottom:1px solid #ddd; margin-bottom:10px;">
            <h4 style="margin:0; font-size:18px; display:inline-block;">
                <svg xmlns="http://www.w3.org/2000/svg" width="18" height="18" fill="currentColor" viewBox="0 0 16 16" style="vertical-align:text-bottom">
                    <path d="M1 2.5A1.5 1.5 0 0 1 2.5 1h3A1.5 1.5 0 0 1 7 2.5v3A1.5 1.5 0 0 1 5.5 7h-3A1.5 1.5 0 0 1 1 5.5zM2.5 2a.5.5 0 0 0-.5.5v3a.5.5 0 0 0 .5.5h3a.5.5 0 0 0 .5-.5v-3a.5.5 0 0 0-.5-.5zm6.5.5A1.5 1.5 0 0 1 10.5 1h3A1.5 1.5 0 0 1 15 2.5v3A1.5 1.5 0 0 1 13.5 7h-3A1.5 1.5 0 0 1 9 5.5zm1.5-.5a.5.5 0 0 0-.5.5v3a.5.5 0 0 0 .5.5h3a.5.5 0 0 0 .5-.5v-3a.5.5 0 0 0-.5-.5zM1 10.5A1.5 1.5 0 0 1 2.5 9h3A1.5 1.5 0 0 1 7 10.5v3A1.5 1.5 0 0 1 5.5 15h-3A1.5 1.5 0 0 1 1 13.5zm1.5-.5a.5.5 0 0 0-.5.5v3a.5.5 0 0 0 .5.5h3a.5.5 0 0 0 .5-.5v-3a.5.5 0 0 0-.5-.5zm6.5.5A1.5 1.5 0 0 1 10.5 9h3a1.5 1.5 0 0 1 1.5 1.5v3a1.5 1.5 0 0 1-1.5 1.5h-3A1.5 1.5 0 0 1 9 13.5zm1.5-.5a.5.5 0 0 0-.5.5v3a.5.5 0 0 0 .5.5h3a.5.5 0 0 0 .5-.5v-3a.5.5 0 0 0-.5-.5z"/>
                </svg>
                &nbsp;<fmt:message key="report.reportdaysheet.msgMainLabel"/>
            </h4>
            <span style="margin-left:15px;">
                <input type="checkbox" id="onlySelfBooked" data-on-click="report.daySheet.toggleSource"/>
                <fmt:message key="report.reportdaysheet.msgSelfBookedCheck"/>
            </span>
            <span style="float:right;">
                <span style="margin-right:10px; font-size:12px; color:#888;"><carlos:encode value="${page.printedAt}"/></span>
                <input type="button" class="btn btn-sm btn-secondary" value="${carlos:forHtmlAttribute(btnPrintLabel)}" data-on-click="print-page">
                <input type="button" class="btn btn-sm btn-secondary" value="${carlos:forHtmlAttribute(btnExitLabel)}" data-on-click="close-window">
            </span>
        </div>
    </div>

    <c:if test="${page.acknowledged}">
    <div role="status" class="alert alert-info searchBox">
        <fmt:message key="report.reportdaysheet.msgAcknowledged">
            <fmt:param><carlos:encode value="${page.acknowledgedCount}"/></fmt:param>
            <fmt:param><carlos:encode value="${page.skipped}"/></fmt:param>
        </fmt:message>
    </div>
    </c:if>

    <c:if test="${page.offersAcknowledgement}">
    <form method="post" action="${pageContext.request.contextPath}/report/ReportDaySheetAcknowledge" class="searchBox">
        <input type="hidden" name="provider_no" value="${carlos:forHtmlAttribute(page.provider)}"/>
        <input type="hidden" name="sdate" value="${carlos:forHtmlAttribute(page.startDate)}"/>
        <input type="hidden" name="edate" value="${carlos:forHtmlAttribute(page.endDate)}"/>
        <input type="hidden" name="orderby" value="${carlos:forHtmlAttribute(page.orderby)}"/>
        <input type="hidden" name="rosteredStatus" value="${carlos:forHtmlAttribute(page.nonRosteredOnly)}"/>
        <c:if test="${not empty page.fromHour}">
            <input type="hidden" name="sTime" value="${carlos:forHtmlAttribute(page.fromHour)}"/>
        </c:if>
        <c:if test="${not empty page.untilHour}">
            <input type="hidden" name="eTime" value="${carlos:forHtmlAttribute(page.untilHour)}"/>
        </c:if>
        <input type="hidden" name="displayedAppointmentCount" value="${carlos:forHtmlAttribute(page.acknowledgedCount)}"/>
        <c:forEach var="token" items="${page.displayedAppointments}">
            <input type="hidden" name="displayedAppointment" value="${carlos:forHtmlAttribute(token)}"/>
        </c:forEach>
        <button type="submit" class="btn btn-sm btn-primary"><fmt:message key="report.reportdaysheet.btnAcknowledge"/></button>
    </form>
    </c:if>

    <c:forEach var="section" items="${page.sections}">
        <div class="section-header" style="font-weight:bold; font-size:14px; padding:6px 10px; background:#eee; border-bottom:1px solid #ddd; margin:15px 0 0 0;">
            <carlos:encode value="${section.heading}"/>
        </div>
        <table class="table table-sm table-bordered table-striped" style="font-size:13px; margin-bottom:0;">
            <thead>
            <tr>
                <th style="width:6%"><a href="${carlos:forHtmlAttribute(page.sortBaseUrl)}&amp;orderby=start_time${carlos:forHtmlAttribute(page.dsmodeQuery)}"><fmt:message key="report.reportdaysheet.msgAppointmentTime"/></a></th>
                <th style="width:15%"><a href="${carlos:forHtmlAttribute(page.sortBaseUrl)}&amp;orderby=name${carlos:forHtmlAttribute(page.dsmodeQuery)}"><fmt:message key="report.reportdaysheet.msgPatientLastName"/></a></th>
                <th style="width:10%"><a href="${carlos:forHtmlAttribute(page.sortBaseUrl)}&amp;orderby=phone${carlos:forHtmlAttribute(page.dsmodeQuery)}"><fmt:message key="report.reportdaysheet.msgPhone"/></a></th>
                <th style="width:3%"><a href="${carlos:forHtmlAttribute(page.sortBaseUrl)}&amp;orderby=sex${carlos:forHtmlAttribute(page.dsmodeQuery)}"><fmt:message key="report.reportdaysheet.msgGender"/></a></th>
                <th style="width:9%"><a href="${carlos:forHtmlAttribute(page.sortBaseUrl)}&amp;orderby=hin${carlos:forHtmlAttribute(page.dsmodeQuery)}"><fmt:message key="report.reportdaysheet.msgHealthCard"/></a></th>
                <th style="width:5%"><a href="${carlos:forHtmlAttribute(page.sortBaseUrl)}&amp;orderby=ver${carlos:forHtmlAttribute(page.dsmodeQuery)}"><fmt:message key="report.reportdaysheet.msgVersion"/></a></th>
                <th style="width:6%"><a href="${carlos:forHtmlAttribute(page.sortBaseUrl)}&amp;orderby=chart_no${carlos:forHtmlAttribute(page.dsmodeQuery)}"><fmt:message key="report.reportdaysheet.msgChartNo"/></a></th>
                <c:choose>
                    <c:when test="${not page.withBirthDate}">
                        <th style="width:6%"><a href="${carlos:forHtmlAttribute(page.sortBaseUrl)}&amp;orderby=roster_status${carlos:forHtmlAttribute(page.dsmodeQuery)}"><fmt:message key="report.reportdaysheet.msgRosterStatus"/></a></th>
                    </c:when>
                    <c:otherwise>
                        <th style="width:10%"><fmt:message key="report.reportdaysheet.msgDob"/></th>
                    </c:otherwise>
                </c:choose>
                <th><fmt:message key="report.reportdaysheet.msgBookingStatus"/></th>
                <th style="width:30%"><fmt:message key="report.reportdaysheet.msgComments"/></th>
            </tr>
            </thead>
            <tbody>
            <c:forEach var="entry" items="${section.rows}">
                <tr class="${carlos:forHtmlAttribute(entry.rowClass)}" id="r${carlos:forHtmlAttribute(entry.rowNumber)}">
                    <td title="${carlos:forHtmlAttribute(entry.endTimeTitle)}"><carlos:encode value="${entry.startTimeShort}"/></td>
                    <td><carlos:encode value="${entry.patientNamePrefix}"/><carlos:encode value="${entry.patientDisplayName}"/></td>
                    <td><carlos:encode value="${entry.phone}"/></td>
                    <td><carlos:encode value="${entry.sex}"/></td>
                    <td><carlos:encode value="${entry.hin}"/></td>
                    <td><carlos:encode value="${entry.version}"/></td>
                    <td><carlos:encode value="${entry.chartNo}"/></td>
                    <c:choose>
                        <c:when test="${not page.withBirthDate}">
                            <td><carlos:encode value="${entry.rosterStatus}"/></td>
                        </c:when>
                        <c:otherwise>
                            <td><carlos:encode value="${entry.dob}"/></td>
                        </c:otherwise>
                    </c:choose>
                    <td>
                        <c:choose>
                            <c:when test="${entry.selfBooked}">
                                <fmt:message key="report.reportdaysheet.msgSelfBooked"/>
                            </c:when>
                            <c:otherwise>&nbsp;</c:otherwise>
                        </c:choose>
                    </td>
                    <td>
                        <c:if test="${not empty entry.doctorTag}">
                            [<carlos:encode value="${entry.doctorTag}"/>]&nbsp;
                        </c:if>
                        <c:if test="${page.withBirthDate}">
                            [<carlos:encode value="${entry.referringDoctorTag}"/>]&nbsp;
                        </c:if>
                        <carlos:encode value="${entry.reason}"/>&nbsp;
                    </td>
                </tr>
            </c:forEach>
            </tbody>
        </table>
    </c:forEach>

    </div>
    </body>
</html>
