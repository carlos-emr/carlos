<%--

    Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
    This software is published under the GPL GNU General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU General Public License
    as published by the Free Software Foundation; either version 2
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
    Patient Search Interface with Barcode Scanner Support

    Purpose:
    This JSP fragment provides a comprehensive patient search interface with support for multiple
    search modes (name, phone, DOB, address, HIN, chart number, demographic number) and Ontario
    health card barcode scanning capabilities.

    Features:
    - Multi-mode patient search (name, phone, DOB, address, HIN, chart, demographic #)
    - Ontario health card barcode scanner support (%b610054 format)
    - Global keyboard listener for hands-free barcode scanning
    - Real-time DOB formatting and validation (YYYY, YYYY-MM or YYYY-MM-DD; % wildcards as a
      whole segment) via share/javascript/dobSearchKeyword.js
    - Inactive/All patient search options
    - Most Recent Patients quick access
    - Out-of-domain search (with appropriate security)

    Parameters:
    - search_mode: Type of search (search_name, search_phone, search_dob, etc.)
    - keyword: Search term entered by user
    - fromMessenger: Boolean indicating if called from messenger context

    @since 2006-01-01 (original OSCAR implementation)
    @since 2026-02-09 (CARLOS enhancement: barcode scanner support)
    @since 2026-09-26 (CARLOS enhancement: partial and wildcard DOB search, issue #3956)
--%>

<%@page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@ page import="java.lang.*" %>
<%@page import="io.github.carlos_emr.CarlosProperties" %>
<%
    boolean fromMessenger = request.getParameter("fromMessenger") == null ? false : (request.getParameter("fromMessenger")).equalsIgnoreCase("true") ? true : false;
    String roleName = session.getAttribute("userrole") + "," + session.getAttribute("user");
%>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="https://owasp.org/www-project-csrfguard/Owasp.CsrfGuard.tld" prefix="csrf" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setLocale value="<%= io.github.carlos_emr.carlos.utility.LocaleUtils.resolveBundleLocale(request) %>"/>
<fmt:setBundle basename="oscarResources"/>

<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%@ taglib uri="/WEB-INF/caisi-tag.tld" prefix="caisi" %>
<%@ taglib uri="/WEB-INF/oscar-tag.tld" prefix="oscar" %>

<%@ taglib uri="carlos" prefix="carlos" %>

<c:if test="${not requestScope.carlosLinkedScripts}">
    <script defer src="${pageContext.request.contextPath}/js/demographic/record-actions.js" integrity="sha384-cnyKiFzcCuH+IH0VjYVsSdy4JsPaVeT4Q6YS01rwDK1gPXzKwQAXNswkqibBeUmL"></script>
</c:if>
<script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/share/javascript/dobSearchKeyword.js" integrity="sha384-axz+1gy7lFm+EQO4YahNUxFRiXU18h+ikrfAMxNcGDhkDIexDzQLzOmtOwctZ7d8"></script>
<fmt:message key="demographic.zdemographicfulltitlesearch.msgDobFormat" var="dobFormatMessage"/>
<script src="${pageContext.request.contextPath}/js/demographic/record-search.js" integrity="sha384-bvmvLQhCF3ERX3hbk8fNR0PR28J7lJUg/gdw4g6eiDfR9FIfJVsh9r7CBaRk6Kja"
                data-dob-format-message="${carlos:forHtmlAttribute(dobFormatMessage)}"></script>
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
    <form method="post" name="titlesearch" action="<%=request.getContextPath()%>/demographic/DemographicSearch"
          data-record-submit="check-type-in">
        <input type="hidden" name="<csrf:tokenname/>" value="<csrf:tokenvalue/>"/>

        <% String searchMode = request.getParameter("search_mode");
            String keyWord = request.getParameter("keyword");
            if (searchMode == null || searchMode.equals("")) {
                searchMode = CarlosProperties.getInstance().getProperty("default_search_mode", "search_name");
            }
            if (keyWord == null) {
                keyWord = "";
            }
        %>
        <div class="input-group select-group">
            <label class="visually-hidden" for="search_mode"><fmt:message key="admin.search.formSearchCriteria"/></label>
            <select class="form-select" name="search_mode" id="search_mode" data-record-change="search-mode">
                <option value="search_name" <%=searchMode.equals("search_name") ? "selected" : ""%>>
                    <fmt:message key="demographic.zdemographicfulltitlesearch.formName"/>
                </option>
                <option value="search_phone" <%=searchMode.equals("search_phone") ? "selected" : ""%>>
                    <fmt:message key="demographic.zdemographicfulltitlesearch.formPhone"/>
                </option>
                <option value="search_dob" <%=searchMode.equals("search_dob") ? "selected" : ""%>>
                    <fmt:message key="demographic.zdemographicfulltitlesearch.formDOB"/>
                </option>
                <option value="search_address" <%=searchMode.equals("search_address") ? "selected" : ""%>>
                    <fmt:message key="demographic.zdemographicfulltitlesearch.formAddr"/>
                </option>
                <option value="search_hin" <%=searchMode.equals("search_hin") ? "selected" : ""%>>
                    <fmt:message key="demographic.zdemographicfulltitlesearch.formHIN"/>
                </option>
                <option value="search_chart_no" <%=searchMode.equals("search_chart_no") ? "selected" : ""%>>
                    <fmt:message key="demographic.zdemographicfulltitlesearch.formChart"/>
                </option>
                <option value="search_demographic_no" <%=searchMode.equals("search_demographic_no") ? "selected" : ""%>>
                    <fmt:message key="demographic.zdemographicfulltitlesearch.formDemographicNo"/>
                </option>
                <oscar:oscarPropertiesCheck value="true" defaultVal="false" property="FIRST_NATIONS_MODULE">
                    <option value="search_band_number" <%=searchMode.equals("search_band_number") ? "selected" : ""%> >
                        <fmt:message key="demographic.zdemographicfulltitlesearch.formBandNumber"/>
                    </option>
                </oscar:oscarPropertiesCheck>
            </select>

            <input class="wideInput form-control" type="search"
                   placeholder="<fmt:message key="demographic.zdemographicfulltitlesearch.msgSearch"/>"
                   NAME="keyword" ID="keyword"
                   aria-label="<fmt:message key="demographic.zdemographicfulltitlesearch.msgSearch"/>"
                   VALUE="<carlos:encode value='<%= keyWord %>' context="htmlAttribute"/>" SIZE="17" MAXLENGTH="100"
                   data-record-input="search-date"
                   data-record-keyup="search-date">


            <INPUT TYPE="hidden" NAME="orderby" VALUE="last_name, first_name">
            <INPUT TYPE="hidden" NAME="dboperation" VALUE="search_titlename">
            <INPUT TYPE="hidden" NAME="limit1" VALUE="0">
            <INPUT TYPE="hidden" NAME="limit2" VALUE="10">
            <INPUT TYPE="hidden" NAME="displaymode" VALUE="Search">
            <INPUT TYPE="hidden" NAME="ptstatus" VALUE="active">
            <INPUT TYPE="hidden" NAME="fromMessenger" VALUE="<%=fromMessenger%>">
            <INPUT TYPE="hidden" NAME="outofdomain" VALUE="">
            <div class="input-group">
                <INPUT TYPE="SUBMIT" class="rightButton blueButton top btn btn-primary"
                       VALUE="<fmt:message key="demographic.zdemographicfulltitlesearch.msgSearch"/>" SIZE="17"
                       TITLE="<fmt:message key="demographic.zdemographicfulltitlesearch.tooltips.searchActive"/>">


                <INPUT TYPE="button" class="btn btn-secondary" data-record-click="search-inactive"
                       TITLE="<fmt:message key="demographic.zdemographicfulltitlesearch.tooltips.searchInactive"/>"
                       VALUE="<fmt:message key="demographic.search.Inactive"/>">

                <INPUT TYPE="button" class="btn btn-secondary" data-record-click="search-all"
                       TITLE="<fmt:message key="demographic.zdemographicfulltitlesearch.tooltips.searchAll"/>"
                       VALUE="<fmt:message key="demographic.search.All"/>">

                <INPUT TYPE="button" class="btn btn-secondary search-back-btn"
                       data-record-click="return-to-opener"
                       VALUE="<fmt:message key="global.btnBack"/>"
                       TITLE="<fmt:message key="global.btnBack"/>">

                <INPUT TYPE="button" class="btn btn-link"
                       data-record-click="reset-search"
                       VALUE="<fmt:message key="demographic.demographicsearchresults.msgMostRecentPatients"/>"
                       TITLE="<fmt:message key="demographic.demographicsearchresults.msgMostRecentPatients"/>">
            </div>

            <security:oscarSec roleName="<%=roleName%>" objectName="_search.outofdomain" rights="r">
                <INPUT TYPE="button" data-record-click="search-out-of-domain"
                       TITLE="<fmt:message key="demographic.zdemographicfulltitlesearch.tooltips.searchOutOfDomain"/>"
                       VALUE="<fmt:message key="demographic.search.OutOfDomain"/>">
            </security:oscarSec>

            <caisi:isModuleLoad moduleName="caisi">
                <input type="button" value="cancel"
                       data-record-click="provider" data-url="${pageContext.request.contextPath}/PMmodule/ProviderInfo">
            </caisi:isModuleLoad>
        </div>

    </form>
</div>
