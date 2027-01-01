<%--
    SPDX-License-Identifier: GPL-3.0-or-later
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

    Modifications by CARLOS Contributors, 2026.

--%>
<%--
    Displays the general patient search and recently viewed patient list.
    Features: search result navigation, pagination, and patient selection links.
    Parameters: keyword, search_mode, ptstatus, orderby, limit1 (offset), and
    limit2 (page size) preserve the current search context.
    @since 2026.08 (recent-patient corrections and contract documentation)
--%>
<!DOCTYPE html>
<%@ taglib uri="https://owasp.org/www-project-csrfguard/Owasp.CsrfGuard.tld" prefix="csrf" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="global.oscarRx" var="rxWindowName"/>
<fmt:message key="demographic.search.msgSearchPatient" var="searchHeading"/>
<fmt:message key="demographic.search.btnSearch" var="searchBtnLabel"/>
<fmt:message key="demographic.search.btnCreateNewTitle" var="createNewTitle"/>
<fmt:message key="global.prescriptions" var="prescriptionsLabel"/>
<fmt:message key="global.tickler" var="ticklerLabel"/>
<fmt:message key="demographic.demographiceditdemographic.btnConsultation" var="consultLabel"/>
<fmt:message key="encounter.Index.masterFile" var="masterFileLabel"/>
<fmt:message key="demographic.demographiceditdemographic.btnEChart" var="encounterLabel"/>

<html lang="${pageContext.request.locale.language}">
<head>
    <carlos:scriptPolicy/>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
    <title><fmt:message key="demographic.demographicsearchresults.title"/></title>
    <carlos:stylesheet href="/css/carlosPage.css"/>
    <carlos:stylesheet href="/demographic/searchdemographicstyle.css"/>
    <carlos:stylesheet href="/css/demographic/demographicsearchresults.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/demographic/demographicsearchresults.js" defer="defer"/>
</head>
<body>
<div class="container"
     data-start="demographic.search-results"
     data-open-encounter-in-tab="${results.openEncounterInTab ? 'true' : 'false'}"
     data-rx-window-name="${carlos:forHtmlAttribute(rxWindowName)}">
    <div id="demographicSearch">
        <h2 class="search-results-heading">
            <svg xmlns="http://www.w3.org/2000/svg" width="20" height="20" fill="currentColor" class="bi bi-search"
                 viewBox="0 0 16 16" aria-hidden="true">
                <path d="M11.742 10.344a6.5 6.5 0 1 0-1.397 1.398h-.001q.044.06.098.115l3.85 3.85a1 1 0 0 0 1.415-1.414l-3.85-3.85a1 1 0 0 0-.115-.1zM12 6.5a5.5 5.5 0 1 1-11 0 5.5 5.5 0 0 1 11 0"></path>
            </svg>
            <carlos:encode value="${searchHeading}"/>
        </h2>
        <button type="button" id="cancelButton" class="leftButton top link-button"
                data-on-click="demographic.toggle-search" data-target="demographicSearch">
            <fmt:message key="global.btnCancel"/>
        </button>
        <%@ include file="zdemographicfulltitlesearch.jsp" %>
    </div>

    <form id="search-sort" method="post" action="${pageContext.request.contextPath}/demographic/DemographicSearch">
        <input type="hidden" name="<csrf:tokenname/>" value="<csrf:tokenvalue/>"/>
        <input type="hidden" name="keyword" value="${carlos:forHtmlAttribute(results.keyword)}"/>
        <input type="hidden" name="search_mode" value="${carlos:forHtmlAttribute(results.searchMode)}"/>
        <input type="hidden" name="fromMessenger" value="${results.fromMessenger ? 'true' : 'false'}"/>
        <input type="hidden" name="outofdomain" value="${carlos:forHtmlAttribute(results.outOfDomain)}"/>
        <input type="hidden" name="limit2" value="${carlos:forHtmlAttribute(results.limit)}"/>
        <input type="hidden" name="ptstatus" value="${carlos:forHtmlAttribute(results.ptStatus)}"/>
        <input type="hidden" name="limit1" value="0"/>
    </form>
    <form id="search-page" method="post" action="${pageContext.request.contextPath}/demographic/DemographicSearch">
        <input type="hidden" name="<csrf:tokenname/>" value="<csrf:tokenvalue/>"/>
        <input type="hidden" name="keyword" value="${carlos:forHtmlAttribute(results.keyword)}"/>
        <input type="hidden" name="search_mode" value="${carlos:forHtmlAttribute(results.searchMode)}"/>
        <input type="hidden" name="fromMessenger" value="${results.fromMessenger ? 'true' : 'false'}"/>
        <input type="hidden" name="outofdomain" value="${carlos:forHtmlAttribute(results.outOfDomain)}"/>
        <input type="hidden" name="limit2" value="${carlos:forHtmlAttribute(results.limit)}"/>
        <input type="hidden" name="ptstatus" value="${carlos:forHtmlAttribute(results.ptStatus)}"/>
        <input type="hidden" name="orderby" value="${carlos:forHtmlAttribute(results.orderBy)}"/>
    </form>

    <div id="searchResults">
        <button type="button" id="searchPopUpButton" class="rightButton top link-button"
                data-on-click="demographic.toggle-search" data-target="demographicSearch">
            <carlos:encode value="${searchBtnLabel}"/>
        </button>

        <em><fmt:message key="demographic.demographicsearchresults.msgSearchKeys"/></em> : <carlos:encode value="${results.keyword}"/>

        <div class="table-responsive">
            <table id="patientResults" class="table table-sm table-striped">
                <thead>
                <tr class="tableHeadings deep">
                    <c:choose>
                        <c:when test="${results.fromMessenger}">
                            <th scope="col" class="demoIdSearch">
                                <button type="submit" class="btn btn-link p-0" form="search-sort" name="orderby" value="demographic_no"><fmt:message key="demographic.demographicsearchresults.btnDemoNo"/></button>
                            </th>
                        </c:when>
                        <c:otherwise>
                            <th scope="col" class="demoIdSearch">
                                <button type="submit" class="btn btn-link p-0" form="search-sort" name="orderby" value="demographic_no"><fmt:message key="demographic.demographicsearchresults.btnDemoNo"/></button>
                            </th>
                            <th scope="col" class="links"><fmt:message key="demographic.demographicsearchresults.module"/></th>
                        </c:otherwise>
                    </c:choose>
                    <th scope="col" class="name"><button type="submit" class="btn btn-link p-0" form="search-sort" name="orderby" value="last_name"><fmt:message key="demographic.demographicsearchresults.btnDemoName"/></button></th>
                    <th scope="col" class="chartNo"><button type="submit" class="btn btn-link p-0" form="search-sort" name="orderby" value="chart_no"><fmt:message key="demographic.demographicsearchresults.btnChart"/></button></th>
                    <th scope="col" class="sex"><button type="submit" class="btn btn-link p-0" form="search-sort" name="orderby" value="sex"><fmt:message key="demographic.demographicsearchresults.btnSex"/></button></th>
                    <th scope="col" class="dob"><button type="submit" class="btn btn-link p-0" form="search-sort" name="orderby" value="dob"><fmt:message key="demographic.demographicsearchresults.btnDOB"/> <span class="dateFormat"><fmt:message key="demographic.demographicsearchresults.btnDOBFormat"/></span></button></th>
                    <th scope="col" class="doctor"><button type="submit" class="btn btn-link p-0" form="search-sort" name="orderby" value="provider_no"><fmt:message key="demographic.demographicsearchresults.btnDoctor"/></button></th>
                    <th scope="col" class="rosterStatus"><button type="submit" class="btn btn-link p-0" form="search-sort" name="orderby" value="roster_status"><fmt:message key="demographic.demographicsearchresults.btnRosSta"/></button></th>
                    <th scope="col" class="patientStatus"><button type="submit" class="btn btn-link p-0" form="search-sort" name="orderby" value="patient_status"><fmt:message key="demographic.demographicsearchresults.btnPatSta"/></button></th>
                    <th scope="col" class="phone"><button type="submit" class="btn btn-link p-0" form="search-sort" name="orderby" value="phone"><fmt:message key="demographic.demographicsearchresults.btnPhone"/></button></th>
                </tr>
                </thead>
                <tbody>
                <c:if test="${results.hasNoResults}">
                    <tr>
                        <td colspan="${results.fromMessenger ? 9 : 10}"><fmt:message key="demographic.search.noResultsWereFound"/></td>
                    </tr>
                </c:if>
                <c:forEach items="${results.rows}" var="row">
                    <tr class="${row.odd ? 'odd' : 'even'}">
                        <td class="demoIdSearch">
                            <c:choose>
                                <c:when test="${results.fromMessenger}">
                                    <button type="button" class="link-button"
                                            data-on-click="demographic.select-messenger"
                                            data-patient-name="${carlos:forHtmlAttribute(row.messengerPatientName)}"
                                            data-demographic-no="${carlos:forHtmlAttribute(row.demographicNo)}"><carlos:encode value="${row.demographicNo}"/></button>
                                </c:when>
                                <c:otherwise>
                                    <button type="button" class="link-button"
                                            title="${carlos:forHtmlAttribute(masterFileLabel)}"
                                            data-on-click="demographic.open-popup"
                                            data-height="800" data-width="1200"
                                            data-url="${carlos:forHtmlAttribute(row.editUrl)}"><carlos:encode value="${row.demographicNo}"/></button>
                                </c:otherwise>
                            </c:choose>
                        </td>
                        <c:if test="${not results.fromMessenger}">
                            <td class="links">
                                <c:if test="${results.canReadEChart}">
                                    <button type="button" class="encounterBtn plain-button"
                                            title="${carlos:forHtmlAttribute(encounterLabel)}"
                                            data-on-click="demographic.open-echart"
                                            data-height="800" data-width="1200"
                                            data-url="${carlos:forHtmlAttribute(row.encounterUrl)}">E</button>
                                </c:if>
                                <c:if test="${results.canReadRx}">
                                    <button type="button" class="rxBtn"
                                            title="${carlos:forHtmlAttribute(prescriptionsLabel)}"
                                            data-on-click="demographic.open-popup"
                                            data-height="800" data-width="1200"
                                            data-url="${carlos:forHtmlAttribute(row.rxUrl)}">Rx</button>
                                </c:if>
                                <c:if test="${results.canReadTickler}">
                                    <button type="button" class="ticklerBtn plain-button"
                                            title="${carlos:forHtmlAttribute(ticklerLabel)}"
                                            data-on-click="demographic.open-popup"
                                            data-height="800" data-width="1200"
                                            data-url="${carlos:forHtmlAttribute(row.ticklerUrl)}">T</button>
                                </c:if>
                                <c:if test="${results.canReadConsult}">
                                    <button type="button" class="consultBtn plain-button"
                                            title="${carlos:forHtmlAttribute(consultLabel)}"
                                            data-on-click="demographic.open-popup"
                                            data-height="800" data-width="1200"
                                            data-url="${carlos:forHtmlAttribute(row.consultUrl)}">C</button>
                                </c:if>
                            </td>
                        </c:if>
                        <td class="name"><carlos:encode value="${row.fullName}"/></td>
                        <td class="chartNo"><carlos:encode value="${row.chartNo}"/></td>
                        <td class="sex"><carlos:encode value="${row.sex}"/></td>
                        <td class="dob"><carlos:encode value="${row.formattedDob}"/></td>
                        <td class="doctor"><carlos:encode value="${row.doctorShortName}"/></td>
                        <td class="rosterStatus"><carlos:encode value="${row.rosterStatus}"/></td>
                        <td class="patientStatus"><carlos:encode value="${row.patientStatus}"/></td>
                        <td class="phone"><carlos:encode value="${row.phone}"/></td>
                    </tr>
                </c:forEach>
                </tbody>
            </table>
        </div>

        <c:if test="${results.hasPrevPage}">
            <button type="submit" class="btn btn-link p-0" form="search-page" name="limit1" value="${carlos:forHtmlAttribute(results.prevOffset)}">
                <fmt:message key="demographic.demographicsearchresults.btnLastPage"/>
            </button>
        </c:if>
        <c:if test="${results.hasNextPage}">
            <c:if test="${results.hasPrevPage}"> | </c:if>
            <button type="submit" class="btn btn-link p-0" form="search-page" name="limit1" value="${carlos:forHtmlAttribute(results.nextOffset)}">
                <fmt:message key="demographic.demographicsearchresults.btnNextPage"/>
            </button>
        </c:if>
        <br/>
        <div class="createNew">
            <form method="post" action="${pageContext.request.contextPath}/demographic/ViewDemographicAddARecordHtm">
                <input type="hidden" name="<csrf:tokenname/>" value="<csrf:tokenvalue/>"/>
                <input type="hidden" name="search_mode" value="${carlos:forHtmlAttribute(results.searchMode)}"/>
                <input type="hidden" name="keyword" value="${carlos:forHtmlAttribute(results.keyword)}"/>
                <button type="submit" class="btn btn-link p-0" title="${carlos:forHtmlAttribute(createNewTitle)}"><fmt:message key="demographic.search.btnCreateNew"/></button>
            </form>
        </div>
    </div>
</div>
</body>
</html>
