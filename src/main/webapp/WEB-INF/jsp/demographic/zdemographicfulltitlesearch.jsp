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
    Patient Search Interface with Barcode Scanner Support

    Purpose:
    This JSP fragment provides a comprehensive patient search interface with support for multiple
    search modes (name, phone, DOB, address, HIN, chart number, demographic number) and Ontario
    health card barcode scanning capabilities.

    @since 2006-01-01 (original OSCAR implementation)
    @since 2026-02-09 (CARLOS enhancement: barcode scanner support)
    @since 2026-09-26 (CARLOS enhancement: partial and wildcard DOB search, issue #3956)
--%>

<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="https://owasp.org/www-project-csrfguard/Owasp.CsrfGuard.tld" prefix="csrf" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setLocale value="${pageContext.request.locale}"/>
<fmt:setBundle basename="oscarResources"/>

<c:if test="${not requestScope.carlosLinkedScripts}">
    <script defer src="${pageContext.request.contextPath}/js/demographic/record-actions.js" integrity="sha384-1PjNi9Fp673muqjrDUUkFFqMiw0BHqMDK/wivwL31c8L6bMJNlN3O5OwDW1agUCv"></script>
</c:if>
<script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/share/javascript/dobSearchKeyword.js" integrity="sha384-e69J63H+lTdsPVKM+EiILwge+uz7TEJBbdiAKA40WUw3FN38nQPsnfU002l8TuJ6"></script>
<fmt:message key="demographic.zdemographicfulltitlesearch.msgDobFormat" var="dobFormatMessage"/>
<script src="${pageContext.request.contextPath}/js/demographic/record-search.js" integrity="sha384-U8qwhv/bZ1sQtDS1/TjTRgHN0F/4LgHqk3z6ZSnRsrFwp5TunYh4P2iy2n6WGIc2"
                data-dob-format-message="${carlos:forHtmlAttribute(dobFormatMessage)}"></script>

<fmt:message key="demographic.zdemographicfulltitlesearch.msgSearch" var="searchLabel"/>
<fmt:message key="demographic.zdemographicfulltitlesearch.tooltips.searchActive" var="searchActiveTitle"/>
<fmt:message key="demographic.zdemographicfulltitlesearch.tooltips.searchInactive" var="searchInactiveTitle"/>
<fmt:message key="demographic.search.Inactive" var="searchInactiveLabel"/>
<fmt:message key="demographic.zdemographicfulltitlesearch.tooltips.searchAll" var="searchAllTitle"/>
<fmt:message key="demographic.search.All" var="searchAllLabel"/>
<fmt:message key="global.btnBack" var="btnBackLabel"/>
<fmt:message key="demographic.demographicsearchresults.msgMostRecentPatients" var="mostRecentLabel"/>
<fmt:message key="demographic.zdemographicfulltitlesearch.tooltips.searchOutOfDomain" var="outOfDomainTitle"/>
<fmt:message key="demographic.search.OutOfDomain" var="outOfDomainLabel"/>

<div class="searchBox">
    <!-- Styled Header with Search Icon -->
    <div class="RowTop header search-header">
        <div class="title">
            <h2 class="search-header-title">
                <svg xmlns="http://www.w3.org/2000/svg" width="18" height="18" fill="currentColor" viewBox="0 0 16 16" class="search-header-icon" aria-hidden="true">
                    <path d="M11.742 10.344a6.5 6.5 0 1 0-1.397 1.398h-.001q.044.06.098.115l3.85 3.85a1 1 0 0 0 1.415-1.414l-3.85-3.85a1 1 0 0 0-.115-.1zM12 6.5a5.5 5.5 0 1 1-11 0 5.5 5.5 0 0 1 11 0"/>
                </svg>
                &nbsp;<fmt:message key="demographic.search.msgSearchPatient"/>
            </h2>
        </div>
    </div>
    <form method="post" name="titlesearch" action="${pageContext.request.contextPath}/demographic/DemographicSearch"
          data-record-submit="check-type-in">
        <input type="hidden" name="<csrf:tokenname/>" value="<csrf:tokenvalue/>"/>

        <div class="input-group select-group">
            <label class="visually-hidden" for="search_mode"><fmt:message key="admin.search.formSearchCriteria"/></label>
            <select class="form-select" name="search_mode" id="search_mode" data-record-change="search-mode">
                <option value="search_name" ${searchBar.searchMode eq 'search_name' ? 'selected' : ''}>
                    <fmt:message key="demographic.zdemographicfulltitlesearch.formName"/>
                </option>
                <option value="search_phone" ${searchBar.searchMode eq 'search_phone' ? 'selected' : ''}>
                    <fmt:message key="demographic.zdemographicfulltitlesearch.formPhone"/>
                </option>
                <option value="search_dob" ${searchBar.searchMode eq 'search_dob' ? 'selected' : ''}>
                    <fmt:message key="demographic.zdemographicfulltitlesearch.formDOB"/>
                </option>
                <option value="search_address" ${searchBar.searchMode eq 'search_address' ? 'selected' : ''}>
                    <fmt:message key="demographic.zdemographicfulltitlesearch.formAddr"/>
                </option>
                <option value="search_hin" ${searchBar.searchMode eq 'search_hin' ? 'selected' : ''}>
                    <fmt:message key="demographic.zdemographicfulltitlesearch.formHIN"/>
                </option>
                <option value="search_chart_no" ${searchBar.searchMode eq 'search_chart_no' ? 'selected' : ''}>
                    <fmt:message key="demographic.zdemographicfulltitlesearch.formChart"/>
                </option>
                <option value="search_demographic_no" ${searchBar.searchMode eq 'search_demographic_no' ? 'selected' : ''}>
                    <fmt:message key="demographic.zdemographicfulltitlesearch.formDemographicNo"/>
                </option>
                <c:if test="${searchBar.firstNationsModuleEnabled}">
                    <option value="search_band_number" ${searchBar.searchMode eq 'search_band_number' ? 'selected' : ''}>
                        <fmt:message key="demographic.zdemographicfulltitlesearch.formBandNumber"/>
                    </option>
                </c:if>
            </select>

            <input class="wideInput form-control" type="search"
                   placeholder="${carlos:forHtmlAttribute(searchLabel)}"
                   name="keyword" id="keyword"
                   aria-label="${carlos:forHtmlAttribute(searchLabel)}"
                   value="${carlos:forHtmlAttribute(searchBar.keyword)}" size="17" maxlength="100"
                   data-record-input="search-date"
                   data-record-keyup="search-date"/>

            <input type="hidden" name="orderby" value="last_name, first_name"/>
            <input type="hidden" name="limit1" value="0"/>
            <input type="hidden" name="limit2" value="10"/>
            <input type="hidden" name="ptstatus" value="active"/>
            <input type="hidden" name="fromMessenger" value="${searchBar.fromMessenger ? 'true' : 'false'}"/>
            <input type="hidden" name="outofdomain" value=""/>
            <div class="input-group">
                <input type="submit" class="rightButton blueButton top btn btn-primary"
                       value="${carlos:forHtmlAttribute(searchLabel)}" size="17"
                       title="${carlos:forHtmlAttribute(searchActiveTitle)}"/>

                <input type="button" class="btn btn-secondary" data-record-click="search-inactive"
                       title="${carlos:forHtmlAttribute(searchInactiveTitle)}"
                       value="${carlos:forHtmlAttribute(searchInactiveLabel)}"/>

                <input type="button" class="btn btn-secondary" data-record-click="search-all"
                       title="${carlos:forHtmlAttribute(searchAllTitle)}"
                       value="${carlos:forHtmlAttribute(searchAllLabel)}"/>

                <input type="button" class="btn btn-secondary search-back-btn"
                       data-record-click="return-to-opener"
                       value="${carlos:forHtmlAttribute(btnBackLabel)}"
                       title="${carlos:forHtmlAttribute(btnBackLabel)}"/>

                <input type="button" class="btn btn-link"
                       data-record-click="reset-search"
                       value="${carlos:forHtmlAttribute(mostRecentLabel)}"
                       title="${carlos:forHtmlAttribute(mostRecentLabel)}"/>
            </div>

            <c:if test="${searchBar.canSearchOutOfDomain}">
                <input type="button" data-record-click="search-out-of-domain"
                       title="${carlos:forHtmlAttribute(outOfDomainTitle)}"
                       value="${carlos:forHtmlAttribute(outOfDomainLabel)}"/>
            </c:if>
        </div>
    </form>
</div>
