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

    Modifications by CARLOS Contributors, 2026.
    SPDX-License-Identifier: GPL-3.0-or-later

--%>
<%--
    Displays patient search results for appointment selection and contact pickers.
    Features: search/pagination, recent patients, appointment return, and the
    caisi=true callback that fills the opener's patient name and identifier.
    DEF-056: limit1, limit2, and orderby are rendered once in the search form.
    @since 2026.08 (contact workflow corrections and contract documentation)
--%>
<!DOCTYPE html>
<%@ taglib uri="https://owasp.org/www-project-csrfguard/Owasp.CsrfGuard.tld" prefix="csrf" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setLocale value="${pageContext.request.locale}"/>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="demographic.zdemographicfulltitlesearch.msgDobFormat" var="dobFormatMessage"/>
<fmt:message key="demographic.zdemographicfulltitlesearch.msgSearch" var="searchPlaceholder"/>
<fmt:message key="global.search" var="searchButtonLabel"/>
<fmt:message key="demographic.zdemographicfulltitlesearch.tooltips.searchActive" var="searchActiveTitle"/>
<fmt:message key="demographic.zdemographicfulltitlesearch.tooltips.searchInactive" var="searchInactiveTitle"/>
<fmt:message key="demographic.search.Inactive" var="searchInactiveLabel"/>
<fmt:message key="demographic.zdemographicfulltitlesearch.tooltips.searchAll" var="searchAllTitle"/>
<fmt:message key="demographic.search.All" var="searchAllLabel"/>
<fmt:message key="demographic.search.msgSearchPatient" var="searchHeading"/>
<fmt:message key="demographic.search.btnSearch" var="toggleSearchLabel"/>

<html lang="${pageContext.request.locale.language}">
<head>
    <carlos:scriptPolicy/>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="demographic.demographicsearch2apptresults.title"/></title>
    <carlos:stylesheet href="/css/carlosPage.css"/>
    <c:choose>
        <c:when test="${picker.mobileOptimized}">
            <meta name="viewport"
                  content="initial-scale=1.0, maximum-scale=1.0, minimum-scale=1.0, user-scalable=no, width=device-width"/>
            <carlos:stylesheet href="/mobile/searchdemographicstyle.css"/>
        </c:when>
        <c:otherwise>
            <carlos:stylesheet href="/share/css/searchBox.css"/>
            <carlos:stylesheet href="/demographic/searchdemographicstyle.css"/>
        </c:otherwise>
    </c:choose>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:stylesheet href="/share/css/global.css"/>
    <carlos:stylesheet href="/css/demographic/demographicsearch2apptresults.css"/>
    <carlos:script src="/js/global.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery-compat.js" defer="defer"/>
    <carlos:script src="/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js" defer="defer"/>
    <carlos:script src="/share/javascript/Oscar.js" defer="defer"/>
    <carlos:script src="/share/javascript/dobSearchKeyword.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/demographic/demographicsearch2apptresults.js" defer="defer"/>
</head>
<body>
<div class="container"
     data-start="demographic.appt-picker"
     data-dob-format-message="${carlos:forHtmlAttribute(dobFormatMessage)}"
     data-original-page="${carlos:forHtmlAttribute(picker.originalPage)}"
     data-caisi="${picker.caisi ? 'true' : 'false'}"
     data-form-name="${carlos:forHtmlAttribute(picker.formName)}"
     data-element-name="${carlos:forHtmlAttribute(picker.elementName)}"
     data-element-id="${carlos:forHtmlAttribute(picker.elementId)}">
    <h2 class="picker-heading">
        <svg xmlns="http://www.w3.org/2000/svg" width="20" height="20" fill="currentColor" class="bi bi-search"
             viewBox="0 0 16 16" aria-hidden="true">
            <path d="M11.742 10.344a6.5 6.5 0 1 0-1.397 1.398h-.001q.044.06.098.115l3.85 3.85a1 1 0 0 0 1.415-1.414l-3.85-3.85a1 1 0 0 0-.115-.1zM12 6.5a5.5 5.5 0 1 1-11 0 5.5 5.5 0 0 1 11 0"/>
        </svg>
        <carlos:encode value="${searchHeading}"/>
    </h2>

    <form method="post" name="titlesearch" action="${pageContext.request.contextPath}/demographic/DemographicSearchChoosePatient"
          data-on-submit="picker.search-submit">
        <input type="hidden" name="<csrf:tokenname/>" value="<csrf:tokenvalue/>"/>
        <div id="demographicSearch" class="searchBox input-group select-group">
            <label class="visually-hidden" for="appointment-search-mode"><fmt:message key="demographic.zdemographicfulltitlesearch.msgBy"/></label>
            <select id="appointment-search-mode" class="wideInput form-select" name="search_mode"
                    data-on-change="picker.search-mode">
                <option value="search_name" ${picker.searchMode eq 'search_name' ? 'selected' : ''}>
                    <fmt:message key="demographic.demographicsearch2apptresults.optName"/>
                </option>
                <option value="search_phone" ${picker.searchMode eq 'search_phone' ? 'selected' : ''}>
                    <fmt:message key="demographic.demographicsearch2apptresults.optPhone"/>
                </option>
                <option value="search_dob" ${picker.searchMode eq 'search_dob' ? 'selected' : ''}>
                    <fmt:message key="demographic.demographicsearch2apptresults.optDOB"/>
                </option>
                <option value="search_address" ${picker.searchMode eq 'search_address' ? 'selected' : ''}>
                    <fmt:message key="demographic.demographicsearch2apptresults.optAddress"/>
                </option>
                <option value="search_hin" ${picker.searchMode eq 'search_hin' ? 'selected' : ''}>
                    <fmt:message key="demographic.demographicsearch2apptresults.optHIN"/>
                </option>
                <option value="search_chart_no" ${picker.searchMode eq 'search_chart_no' ? 'selected' : ''}>
                    <fmt:message key="demographic.demographicsearch2apptresults.optChart"/>
                </option>
                <option value="search_demographic_no" ${picker.searchMode eq 'search_demographic_no' ? 'selected' : ''}>
                    <fmt:message key="demographic.demographicsearch2apptresults.demographicId"/>
                </option>
            </select>

            <input type="text" class="wideInput form-control" name="keyword"
                   aria-label="${carlos:forHtmlAttribute(searchPlaceholder)}"
                   data-on-input="picker.keyword-input"
                   value="${carlos:forHtmlAttribute(picker.keyword)}" size="17" maxlength="100"/>

            <input type="hidden" name="orderby" value="last_name, first_name"/>
            <input type="hidden" name="limit1" value="0"/>
            <input type="hidden" name="limit2" value="5"/>
            <input type="hidden" name="ptstatus" value="active"/>
            <input type="hidden" name="originalpage" value="${carlos:forHtmlAttribute(picker.originalPage)}"/>

            <c:forEach items="${picker.searchHiddenFields}" var="field">
                <input type="hidden" name="${carlos:forHtmlAttribute(field.name)}" value="${carlos:forHtmlAttribute(field.value)}"/>
            </c:forEach>

            <div class="input-group">
                <button type="button" id="cancelButton" class="leftButton top btn btn-link"
                        data-on-click="picker.toggle-search" data-target="demographicSearch">
                    <fmt:message key="global.btnCancel"/>
                </button>
                <input type="submit" class="btn btn-primary"
                       value="${carlos:forHtmlAttribute(searchButtonLabel)}"
                       title="${carlos:forHtmlAttribute(searchActiveTitle)}"/>
                <input type="button" id="inactiveButton" class="btn btn-secondary"
                       data-on-click="picker.search-inactive"
                       title="${carlos:forHtmlAttribute(searchInactiveTitle)}"
                       value="${carlos:forHtmlAttribute(searchInactiveLabel)}"/>
                <input type="button" id="allButton" class="btn btn-secondary"
                       data-on-click="picker.search-all"
                       title="${carlos:forHtmlAttribute(searchAllTitle)}"
                       value="${carlos:forHtmlAttribute(searchAllLabel)}"/>
            </div>
        </div>
    </form>

    <c:if test="${picker.showTicklerReturn}">
        <form method="post" action="${pageContext.request.contextPath}/tickler/ViewAddTickler">
            <input type="hidden" name="<csrf:tokenname/>" value="<csrf:tokenvalue/>"/>
            <input type="hidden" name="demographic_no" value="${carlos:forHtmlAttribute(picker.ticklerOriginalPatient)}"/>
            <c:forEach items="${picker.ticklerDraftFields}" var="field">
                <input type="hidden" name="${carlos:forHtmlAttribute(field.name)}" value="${carlos:forHtmlAttribute(field.value)}"/>
            </c:forEach>
            <c:if test="${picker.hasTaskTo}">
                <input type="hidden" name="taskTo" value="${carlos:forHtmlAttribute(picker.taskTo)}"/>
            </c:if>
            <button type="submit" id="ticklerReturnDraft" class="btn btn-secondary"><fmt:message key="global.btnBack"/></button>
        </form>
    </c:if>

    <div id="searchResults">
        <div>
            <c:choose>
                <c:when test="${picker.showRecentPatients}">
                    <fmt:message key="demographic.demographicsearch2apptresults.msgMostRecentPatients"/>
                </c:when>
                <c:otherwise>
                    <fmt:message key="demographic.demographicsearch2apptresults.msgKeywords"/> <carlos:encode value="${picker.keyword}"/>
                </c:otherwise>
            </c:choose>
        </div>

        <form method="post" name="addform" action="${pageContext.request.contextPath}/appointment/addappointment">
            <input type="hidden" name="<csrf:tokenname/>" value="<csrf:tokenvalue/>"/>
            <input type="hidden" name="demographic_no" value=""/>
            <input type="hidden" name="chart_no" value=""/>
            <input type="hidden" name="name" value=""/>
            <input type="hidden" name="bFirstDisp" value=""/>
            <input type="hidden" name="messageID" value=""/>
            <input type="hidden" name="doctor_no" value=""/>

            <c:forEach items="${picker.addFormHiddenFields}" var="field">
                <input type="hidden" name="${carlos:forHtmlAttribute(field.name)}" value="${carlos:forHtmlAttribute(field.value)}"/>
            </c:forEach>

            <div class="table-responsive">
                <table class="table table-sm table-striped">
                    <thead>
                    <tr class="tableHeadings deep">
                        <th scope="col" class="demoIdSearch"><fmt:message key="demographic.demographicsearch2apptresults.demographicId"/></th>
                        <th scope="col" class="lastname"><fmt:message key="demographic.demographicsearch2apptresults.lastName"/></th>
                        <th scope="col" class="firstname"><fmt:message key="demographic.demographicsearch2apptresults.firstName"/></th>
                        <th scope="col" class="age"><fmt:message key="demographic.demographicsearch2apptresults.age"/></th>
                        <th scope="col" class="rosterStatus"><fmt:message key="demographic.demographicsearch2apptresults.rosterStatus"/></th>
                        <th scope="col" class="sex"><fmt:message key="demographic.demographicsearch2apptresults.sex"/></th>
                        <th scope="col" class="dob"><fmt:message key="demographic.demographicsearch2apptresults.DOB"/></th>
                        <th scope="col" class="doctor"><fmt:message key="demographic.demographicsearch2apptresults.doctor"/></th>
                    </tr>
                    </thead>
                    <tbody>
                    <c:forEach items="${picker.rows}" var="row">
                        <tr class="${row.alternateRow ? 'picker-row-alt' : 'picker-row'}"
                            data-on-click="picker.select-row"
                            data-demographic-no="${carlos:forHtmlAttribute(row.demographicNo)}"
                            data-last-name="${carlos:forHtmlAttribute(row.encodedLastName)}"
                            data-first-name="${carlos:forHtmlAttribute(row.encodedFirstName)}"
                            data-chart-no="${carlos:forHtmlAttribute(row.encodedChartNo)}"
                            data-message-id="${carlos:forHtmlAttribute(picker.messageId)}"
                            data-doctor-no="${carlos:forHtmlAttribute(row.providerNo)}">
                            <td class="demoId">
                                <input type="button" class="mbttn btn btn-secondary btn-sm" name="pick_demographic"
                                       value="${carlos:forHtmlAttribute(row.demographicNo)}"
                                       data-on-click="picker.select-button"/>
                            </td>
                            <td class="lastName"><carlos:encode value="${row.displayLastName}"/></td>
                            <td class="firstName"><carlos:encode value="${row.displayFirstMiddle}"/></td>
                            <td class="age"><carlos:encode value="${row.age}"/></td>
                            <td class="rosterStatus">
                                <c:choose>
                                    <c:when test="${empty row.rosterStatus}">&nbsp;</c:when>
                                    <c:otherwise><carlos:encode value="${row.rosterStatus}"/></c:otherwise>
                                </c:choose>
                            </td>
                            <td class="sex"><carlos:encode value="${row.sex}"/></td>
                            <td class="dob"><carlos:encode value="${row.dob}"/></td>
                            <td class="doctor"><carlos:encode value="${row.doctor}"/></td>
                        </tr>
                    </c:forEach>
                    </tbody>
                </table>
            </div>
        </form>

        <c:if test="${picker.showCreateNew}">
            <fmt:message key="demographic.search.noResultsWereFound"/>
            <div class="createNew">
                <form method="post" action="${pageContext.request.contextPath}/demographic/ViewDemographicAddARecordHtm">
                    <input type="hidden" name="<csrf:tokenname/>" value="<csrf:tokenvalue/>"/>
                    <c:forEach items="${picker.createNewFields}" var="field">
                        <input type="hidden" name="${carlos:forHtmlAttribute(field.name)}" value="${carlos:forHtmlAttribute(field.value)}"/>
                    </c:forEach>
                    <input type="hidden" name="fromAppt" value="1"/>
                    <input type="hidden" name="bFirstDisp" value="false"/>
                    <button type="submit" class="btn btn-link p-0"><fmt:message key="demographic.search.btnCreateNew"/></button>
                </form>
            </div>
        </c:if>

        <button type="button" id="searchPopUpButton" class="rightButton top link-button"
                data-on-click="picker.toggle-search" data-target="demographicSearch">
            <carlos:encode value="${toggleSearchLabel}"/>
        </button>

        <div class="bottomBar">
            <form method="post" name="nextform" action="${pageContext.request.contextPath}/demographic/DemographicSearchChoosePatient">
                <input type="hidden" name="<csrf:tokenname/>" value="<csrf:tokenvalue/>"/>
                <input type="hidden" name="limit2" value="${carlos:forHtmlAttribute(picker.limit)}"/>
                <c:if test="${picker.hasPrevPage}">
                    <button type="submit" class="btn btn-secondary" id="prevPageButton" name="limit1" value="${carlos:forHtmlAttribute(picker.prevOffset)}"><fmt:message key="demographic.demographicsearch2apptresults.btnPrevPage"/></button>
                </c:if>
                <c:if test="${picker.hasNextPage}">
                    <button type="submit" class="btn btn-secondary" id="nextPageButton" name="limit1" value="${carlos:forHtmlAttribute(picker.nextOffset)}"><fmt:message key="demographic.demographicsearch2apptresults.btnNextPage"/></button>
                </c:if>
                <c:forEach items="${picker.nextHiddenFields}" var="field">
                    <input type="hidden" name="${carlos:forHtmlAttribute(field.name)}" value="${carlos:forHtmlAttribute(field.value)}"/>
                </c:forEach>
            </form>
        </div>
    </div>
</div>
</body>
</html>
