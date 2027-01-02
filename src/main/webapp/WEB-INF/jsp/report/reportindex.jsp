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
    reportindex.jsp - Report Index Page

    Purpose: Main entry point for CARLOS EMR reporting features.
             Renders ReportIndexViewModel prepared by ReportIndexViewModelAssembler.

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
        <c:if test="${page.showScheduleNav}">
            <carlos:stylesheet href="/css/topnav.css"/>
        </c:if>
        <title><fmt:message key="report.reportindex.title"/></title>
        <carlos:stylesheet href="/library/flatpickr/flatpickr.min.css"/>
        <carlos:script src="/library/flatpickr/flatpickr.min.js" defer="defer"/>
        <c:choose>
            <c:when test="${page.flatpickrLang eq 'fr'}">
                <carlos:script src="/library/flatpickr/l10n/fr.js" defer="defer"/>
            </c:when>
            <c:when test="${page.flatpickrLang eq 'es'}">
                <carlos:script src="/library/flatpickr/l10n/es.js" defer="defer"/>
            </c:when>
            <c:when test="${page.flatpickrLang eq 'pl'}">
                <carlos:script src="/library/flatpickr/l10n/pl.js" defer="defer"/>
            </c:when>
            <c:when test="${page.flatpickrLang eq 'pt'}">
                <carlos:script src="/library/flatpickr/l10n/pt.js" defer="defer"/>
            </c:when>
        </c:choose>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/report/reportIndex.js" defer="defer"/>
        <style>
          .date-inline-group {
            display: flex;
            align-items: center;
            gap: 0.75rem;
          }
          .date-inline-group .form-control {
            width: 140px;
          }
          .date-inline-group .input-group {
            flex-wrap: nowrap;
          }
        </style>
    </head>
    <body>
    <c:if test="${page.showScheduleNav}">
        <jsp:include page="/WEB-INF/jsp/provider/mainMenu.jsp"/>
    </c:if>
    <div class="container-fluid carlos-content-shell">
    <div class="searchBox">
    <div class="page-header-bar">
        <h4 class="page-header-title">
            <svg xmlns="http://www.w3.org/2000/svg" width="18" height="18" fill="currentColor" viewBox="0 0 16 16" class="page-header-icon">
                <path d="M1 2.5A1.5 1.5 0 0 1 2.5 1h3A1.5 1.5 0 0 1 7 2.5v3A1.5 1.5 0 0 1 5.5 7h-3A1.5 1.5 0 0 1 1 5.5zM2.5 2a.5.5 0 0 0-.5.5v3a.5.5 0 0 0 .5.5h3a.5.5 0 0 0 .5-.5v-3a.5.5 0 0 0-.5-.5zm6.5.5A1.5 1.5 0 0 1 10.5 1h3A1.5 1.5 0 0 1 15 2.5v3A1.5 1.5 0 0 1 13.5 7h-3A1.5 1.5 0 0 1 9 5.5zm1.5-.5a.5.5 0 0 0-.5.5v3a.5.5 0 0 0 .5.5h3a.5.5 0 0 0 .5-.5v-3a.5.5 0 0 0-.5-.5zM1 10.5A1.5 1.5 0 0 1 2.5 9h3A1.5 1.5 0 0 1 7 10.5v3A1.5 1.5 0 0 1 5.5 15h-3A1.5 1.5 0 0 1 1 13.5zm1.5-.5a.5.5 0 0 0-.5.5v3a.5.5 0 0 0 .5.5h3a.5.5 0 0 0 .5-.5v-3a.5.5 0 0 0-.5-.5zm6.5.5A1.5 1.5 0 0 1 10.5 9h3a1.5 1.5 0 0 1 1.5 1.5v3a1.5 1.5 0 0 1-1.5 1.5h-3A1.5 1.5 0 0 1 9 13.5zm1.5-.5a.5.5 0 0 0-.5.5v3a.5.5 0 0 0 .5.5h3a.5.5 0 0 0 .5-.5v-3a.5.5 0 0 0-.5-.5z"/>
            </svg>
            &nbsp;<fmt:message key="report.reportindex.msgTitle"/>
        </h4>
    </div>
    <form name="report"
          data-start="report.index"
          data-ctx="${carlos:forHtmlAttribute(pageContext.request.contextPath)}"
          data-flatpickr-lang="${carlos:forHtmlAttribute(page.flatpickrLang)}">
        <table class="table table-sm table-striped" id="reportsTbl" style="width:100%">
            <tr>
                <td style="width: 30px;">1</td>
                <td style="width: 10px;"></td>
                <td style="width: 300px;"><fmt:message key="report.reportindex.formDaySheet"/></td>
                <td><select name="provider_no" class="form-select form-select-sm" style="width:auto;display:inline-block">
                    <c:forEach var="group" items="${page.groups}">
                        <option value="${carlos:forHtmlAttribute(group.optionValue)}"<c:if test="${group.selected}"> selected</c:if>><fmt:message key="provider.appointmentprovideradminmonth.formGRP"/>:&nbsp;<carlos:encode value="${group.groupName}"/></option>
                    </c:forEach>
                    <c:forEach var="provider" items="${page.providers}">
                        <option value="${carlos:forHtmlAttribute(provider.providerNo)}"<c:if test="${provider.selected}"> selected</c:if>><carlos:encode value="${provider.displayName}"/></option>
                    </c:forEach>
                    <option value="*"><fmt:message key="report.reportindex.formAllProviders"/></option>
                </select></td>
                <td></td>
                <td></td>
                <td></td>
            </tr>
            <tr>
                <td style="width: 30px;"></td>
                <td style="width: 0px;">&nbsp;</td>
                <td style="width: 300px;">
                    <sup>*</sup><a href="#" data-on-click="report.index.openDaySheet" data-mode="all"><fmt:message key="report.reportindex.btnAllAppt"/></a><br>&nbsp;&nbsp; <fmt:message key="report.reportindex.chkRostered"/> <input type="checkbox" id="rosteredOnly" value="true">
                </td>
                <td colspan="2">
                  <div class="date-inline-group">
                    <label for="asdate" class="mb-0"><fmt:message key="report.reportindex.formFrom"/></label>
                    <div class="input-group input-group-sm" style="width: auto;">
                      <input type="text" id="asdate" name="asdate" class="form-control" value="${carlos:forHtmlAttribute(page.today)}">
                      <button class="btn btn-outline-secondary" type="button" id="btn-asdate">
                        <i class="fa-solid fa-calendar-day"></i>
                      </button>
                    </div>
                    <label for="aedate" class="mb-0"><fmt:message key="report.reportindex.formTo"/></label>
                    <div class="input-group input-group-sm" style="width: auto;">
                      <input type="text" id="aedate" name="aedate" class="form-control" value="${carlos:forHtmlAttribute(page.today)}">
                      <button class="btn btn-outline-secondary" type="button" id="btn-aedate">
                        <i class="fa-solid fa-calendar-day"></i>
                      </button>
                    </div>
                  </div>
                </td>
                <td>
                    <select name="sTime" class="form-select form-select-sm" style="width:auto;display:inline-block">
                        <c:forEach var="hour" items="${page.hours}">
                            <option value="${carlos:forHtmlAttribute(hour.hourValue)}"<c:if test="${hour.startSelected}"> selected</c:if>><carlos:encode value="${hour.label}"/></option>
                        </c:forEach>
                    </select> -
                    <select name="eTime" class="form-select form-select-sm" style="width:auto;display:inline-block">
                        <c:forEach var="hour" items="${page.hours}">
                            <option value="${carlos:forHtmlAttribute(hour.hourValue)}"<c:if test="${hour.endSelected}"> selected</c:if>><carlos:encode value="${hour.label}"/></option>
                        </c:forEach>
                    </select>
                </td>
                <td></td>
            </tr>
            <tr>
                <td style="width: 30px;">2</td>
                <td style="width: 10px;"></td>
                <td style="width: 300px;"><a href="${pageContext.request.contextPath}/oscarReport/ViewReportDemographicReport${carlos:forHtmlAttribute(page.scheduleNavQuerySuffix)}"><fmt:message key="report.reportindex.btnDemographicReportTool"/></a></td>
                <td></td>
                <td></td>
                <td></td>
                <td></td>
            </tr>
            <tr>
                <td style="width: 30px;">3</td>
                <td style="width: 10px;"></td>
                <td style="width: 300px;"><a href="${pageContext.request.contextPath}/prevention/PreventionReport" target="_blank" rel="noopener"><fmt:message key="report.reportindex.btnReport18n"/></a></td>
                <td></td>
                <td></td>
                <td></td>
                <td></td>
            </tr>
            <c:if test="${page.showWaitingList}">
            <tr>
                <td style="width: 30px;"><carlos:encode value="${page.waitingListRowNumber}"/></td>
                <td style="width: 10px;"></td>
                <td style="width: 300px;"><a id="waitingListReport"
                        href="${pageContext.request.contextPath}/waitinglist/SetupDisplayWaitingList"
                        data-on-click="open-window"
                        data-window="demographicprofile"
                        data-window-size="1000x600"><fmt:message key="report.reportindex.btnWaiting"/></a></td>
                <td></td>
                <td></td>
                <td></td>
                <td></td>
            </tr>
            </c:if>
            <c:if test="${page.showBillingReport}">
            <tr>
                <td style="width: 30px;"><carlos:encode value="${page.billingReportRowNumber}"/></td>
                <td style="width: 10px;"></td>
                <td style="width: 300px;">
                    <a href="${pageContext.request.contextPath}/billing/CA/${carlos:forUriComponent(page.billingRegion)}/ViewBillingReportCenter?displaymode=billreport&amp;providerview=${carlos:forUriComponent(page.billingProviderNo)}" target="_blank" rel="noopener"><fmt:message key="global.genBillReport"/></a>
                </td>
                <td></td>
                <td></td>
                <td></td>
                <td></td>
            </tr>
            </c:if>
            <c:if test="${page.showProgramReport}">
            <tr>
                <td style="width: 30px;"><carlos:encode value="${page.programReportRowNumber}"/></td>
                <td style="width: 10px;"></td>
                <td style="width: 300px;">
                    <a href="${pageContext.request.contextPath}/programs/ProgramReport"
                       data-on-click="open-window"
                       data-window="demographicprofile"
                       data-window-size="1000x700">Program Activity &amp; Waitlist Report</a>
                </td>
                <td></td>
                <td></td>
                <td></td>
                <td></td>
            </tr>
            </c:if>
        </table>
    </form>
    </div>
    </div>
    </body>
</html>
