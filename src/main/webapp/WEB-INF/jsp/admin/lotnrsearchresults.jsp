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
    Purpose: Display paged vaccine lot number search results.
    Data: lotSearch (VaccineLotSearchModel) from VaccineLotController.
    Script: /js/admin/vaccineLot.js.
    @since 2026-12-29
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="admin.lotnrsearchresults.btnSubmit" var="submitLabel"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.response.locale.language)}">
    <head>
        <meta charset="UTF-8">
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="admin.lotnrsearchresults.title"/></title>
        <carlos:stylesheet href="/web.css"/>
        <carlos:stylesheet href="/css/admin/vaccineLot.css"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/admin/vaccineLot.js" defer="defer"/>
    </head>
    <body class="lotnr-page">
    <div class="lotnr-center">
        <table class="lotnr-banner">
            <tr class="lotnr-banner-deep">
                <th><fmt:message key="admin.lotnrsearchresults.description"/></th>
            </tr>
        </table>
        <form method="post" action="${pageContext.request.contextPath}/admin/LotNrSearchResults" name="searchlotnr"
              data-start="admin.lotnr.searchForm" data-on-submit="admin.lotnr.lowercaseKeyword">
            <table class="lotnr-search-panel lotnr-search-panel-weak">
                <tr>
                    <td rowspan="2" class="lotnr-search-label"><b><i><fmt:message key="admin.search.formSearchCriteria"/></i></b></td>
                    <td class="lotnr-search-mode">
                        <label>
                            <input type="radio" name="search_mode" value="search_prev"
                                   data-on-click="admin.lotnr.focusKeyword"
                                   <c:if test="${lotSearch.searchMode() eq 'search_prev'}">checked="checked"</c:if>>
                            <fmt:message key="admin.lotnrsearch.prevention"/>
                        </label>
                    </td>
                    <td rowspan="2">
                        <input type="text" name="keyword" size="17" maxlength="100"
                               value="${carlos:forHtmlAttribute(lotSearch.keyword())}">
                        <input type="hidden" name="orderby" value="prevention_type">
                        <input type="hidden" name="dboperation" value="lotnr_search_prevention">
                        <input type="hidden" name="limit1" value="0">
                        <input type="hidden" name="limit2" value="10">
                        <input type="submit" name="button" value="${carlos:forHtmlAttribute(submitLabel)}">
                    </td>
                </tr>
            </table>
        </form>

        <table class="lotnr-keywords">
            <tr>
                <td>
                    <i><fmt:message key="admin.search.keywords"/></i>:
                    <carlos:encode value="${lotSearch.keyword()}" context="html"/>
                </td>
            </tr>
        </table>

        <table class="lotnr-results-table">
            <thead>
                <tr class="lotnr-banner-deep">
                    <th><fmt:message key="admin.lotnrsearchresults.prevention"/></th>
                    <th><fmt:message key="admin.lotnrsearchresults.lotnr"/></th>
                </tr>
            </thead>
            <tbody>
                <c:forEach var="row" items="${lotSearch.rows()}" varStatus="rowStatus">
                    <tr class="${rowStatus.index % 2 eq 0 ? 'lotnr-row-odd' : 'lotnr-row-even'}">
                        <td><carlos:encode value="${row.preventionType()}" context="html"/></td>
                        <td>
                            <a href="${pageContext.request.contextPath}/admin/ViewLotNrDeleteRecordHtm?prevention=${carlos:forUriComponent(row.preventionType())}&amp;lotnr=${carlos:forUriComponent(row.lotNumber())}">
                                <carlos:encode value="${row.lotNumber()}" context="html"/>
                            </a>
                        </td>
                    </tr>
                </c:forEach>
            </tbody>
        </table>
        <br>
        <c:if test="${lotSearch.lastPageOffset() ge 0}">
            <a href="${pageContext.request.contextPath}/admin/LotNrSearchResults?keyword=${carlos:forUriComponent(lotSearch.keyword())}&amp;search_mode=${carlos:forUriComponent(lotSearch.searchMode())}&amp;limit1=${carlos:forUriComponent(lotSearch.lastPageOffset())}&amp;limit2=${carlos:forUriComponent(lotSearch.limit2())}"><fmt:message key="admin.lotnrsearchresults.btnLastPage"/></a> |
        </c:if>
        <c:if test="${lotSearch.rows().size() eq lotSearch.limit2()}">
            <a href="${pageContext.request.contextPath}/admin/LotNrSearchResults?keyword=${carlos:forUriComponent(lotSearch.keyword())}&amp;search_mode=${carlos:forUriComponent(lotSearch.searchMode())}&amp;limit1=${carlos:forUriComponent(lotSearch.nextPageOffset())}&amp;limit2=${carlos:forUriComponent(lotSearch.limit2())}"><fmt:message key="admin.lotnrsearchresults.btnNextPage"/></a>
        </c:if>
        <p><fmt:message key="admin.lotnrsearchresults.msgClickForEditing"/></p>
        <br/>
        <a href="${pageContext.request.contextPath}/admin/ViewLotNrAddRecordHtm">Add new Lot #</a>
    </div>
    </body>
</html>
