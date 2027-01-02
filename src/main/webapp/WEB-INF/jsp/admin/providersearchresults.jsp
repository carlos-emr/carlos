<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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

    CARLOS EMR Project
    https://github.com/carlos-emr/carlos
--%>
<%--
  Page role: Renders `providersearchresults.jsp` for the administration area.
  Keep request setup in the controller and use CARLOS encoding helpers
  for dynamic output rendered by the page.
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" buffer="none" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="global.i18n.datatablescode" var="dtLang"/>
<fmt:message key="admin.providersearchresults.iconTitle" var="searchIconTitle"/>
<fmt:message key="admin.search.btnSubmit" var="searchBtnTitle"/>
<c:set var="ctx" value="${carlos:forHtmlAttribute(pageContext.request.contextPath)}"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <meta charset="UTF-8">
        <link rel="icon" href="${ctx}/images/favicon.ico"/>
        <title><fmt:message key="admin.providersearchresults.title"/></title>
        <carlos:stylesheet href="/library/DataTables/DataTables-1.13.11/css/dataTables.bootstrap5.min.css"/>
        <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
        <carlos:stylesheet href="/css/fontawesome-all.min.css"/>
        <carlos:stylesheet href="/css/admin/providerSearch.css"/>
        <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
        <carlos:script src="/library/DataTables/DataTables-1.13.11/js/jquery.dataTables.min.js" defer="defer"/>
        <carlos:script src="/library/DataTables/DataTables-1.13.11/js/dataTables.bootstrap5.min.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/dataTable.js" defer="defer"/>
        <carlos:script src="/js/admin/providersearchrecordshtm.js" defer="defer"/>
    </head>

    <body>
    <h4>
        <i class="fa-solid fa-magnifying-glass" title="${carlos:forHtmlAttribute(searchIconTitle)}"></i>&nbsp;<fmt:message key="admin.providersearchresults.description"/></h4>

    <form method="post" action="${ctx}/admin/ViewProviderSearchResults"
          name="searchprovider" data-on-submit="admin.providerSearch.lowercaseKeyword">
        <div class="card card-body bg-body-tertiary">
            <table class="provider-search-results-card-table" role="presentation">
                <tr>
                    <td rowspan="2" class="provider-search-results-label">
                        <b class="blue-text"><i><fmt:message key="admin.search.formSearchCriteria"/></i></b>
                    </td>
                    <td class="provider-search-results-option">
                        <input type="radio" ${page.searchMode eq 'search_name' ? 'checked' : ''} name="search_mode"
                               value="search_name" data-on-click="admin.providerSearch.focusKeyword">
                        <fmt:message key="admin.providersearch.formLastName"/>
                    </td>
                    <td class="provider-search-results-option">
                        <input type="radio" ${page.searchMode eq 'search_providerno' ? 'checked' : ''} name="search_mode"
                               value="search_providerno" data-on-click="admin.providerSearch.focusKeyword">
                        <fmt:message key="admin.provider.formProviderNo"/>
                    </td>
                    <td class="provider-search-results-option">
                        <input type="radio" name="search_status" value="All" ${page.searchStatus eq null ? 'checked' : ''}>
                        <fmt:message key="admin.providersearch.formAllStatus"/>
                        <br/>
                        <input type="radio" name="search_status" value="1" ${page.searchStatus eq '1' ? 'checked' : ''}>
                        <fmt:message key="admin.providersearch.formActiveStatus"/>
                        <br/>
                        <input type="radio" name="search_status" value="0" ${page.searchStatus eq '0' ? 'checked' : ''}>
                        <fmt:message key="admin.providersearch.formInactiveStatus"/>
                    </td>
                    <td class="provider-search-results-keyword-cell" rowspan="2">
                        <div class="input-group">
                            <input type="text" name="keyword" class="form-control provider-search-results-keyword-input"
                                   maxlength="100" data-start="focus-and-select">
                            <button type="submit" name="button" class="btn btn-secondary provider-search-results-submit"><i
                                    class="fa-solid fa-magnifying-glass" title="${carlos:forHtmlAttribute(searchBtnTitle)}"></i>
                            </button>
                        </div>
                        <input type="hidden" name="orderby" value="last_name">
                        <input type="hidden" name="limit1" value="0">
                        <input type="hidden" name="limit2" value="10000">
                    </td>
                </tr>
            </table>
        </div>
    </form>

    <table role="presentation">
        <tr>
            <td class="provider-search-summary-cell"><i><fmt:message key="admin.search.keywords"/></i>
                : <carlos:encode value="${page.keyword}"/>
            </td>
        </tr>
    </table>

    <c:if test="${page.failed}">
        <p>failed!!!</p>
    </c:if>

    <table id="tblResults" class="table table-hover table-striped table-sm provider-search-results-table"
           data-start="data-table"
           data-language='{"url": "${ctx}/library/DataTables/i18n/${carlos:forUriComponent(dtLang)}.json"}'>
        <thead>
        <tr>
            <th class="provider-search-col-id"><fmt:message key="admin.providersearchresults.ID"/></th>
            <th class="provider-search-col-name">
                <fmt:message key="admin.provider.formLastName"/>,&nbsp;
                <fmt:message key="admin.provider.formFirstName"/></th>
            <th class="provider-search-col-provider-no"><fmt:message key="admin.provider.formProviderNo"/></th>
            <th class="provider-search-col-specialty"><fmt:message key="admin.provider.formSpecialty"/></th>
            <th class="provider-search-col-team"><fmt:message key="admin.provider.formTeam"/></th>
            <th class="provider-search-col-sex"><fmt:message key="admin.provider.formSex"/></th>
            <th class="provider-search-col-phone"><fmt:message key="admin.providersearchresults.phone"/></th>
            <th class="provider-search-col-status"><fmt:message key="admin.provider.formStatus"/></th>
        </tr>
        </thead>
        <tbody>
        <c:forEach items="${page.rows}" var="provider">
        <tr>
            <td class="provider-search-cell-center"><a
                    href="${ctx}/admin/ViewProviderUpdateProvider?keyword=${carlos:forUriComponent(provider.providerNo)}"><carlos:encode value="${provider.providerNo}"/></a></td>
            <td><carlos:encode value="${provider.fullName}"/></td>
            <td class="provider-search-cell-center"><carlos:encode value="${provider.ohipNo}"/></td>
            <td><carlos:encode value="${provider.specialty}"/></td>
            <td><carlos:encode value="${provider.team}"/></td>
            <td class="provider-search-cell-center"><carlos:encode value="${provider.sex}"/></td>
            <td><carlos:encode value="${provider.phone}"/></td>
            <td><c:choose>
                <c:when test="${provider.status eq '1'}"><fmt:message key="admin.provider.formStatusActive"/></c:when>
                <c:when test="${provider.status ne null}"><fmt:message key="admin.provider.formStatusInactive"/></c:when>
            </c:choose></td>
        </tr>
        </c:forEach>
        </tbody>
    </table>

    <br>
    <div class="provider-search-wrapper">
        <c:if test="${page.hasPrevious}">
            <c:choose>
                <c:when test="${page.searchStatus ne null}">
                    <a href="${ctx}/admin/ViewProviderSearchResults?keyword=${carlos:forUriComponent(page.keyword)}&amp;search_mode=${carlos:forUriComponent(page.searchMode)}&amp;search_status=${carlos:forUriComponent(page.searchStatus)}&amp;orderby=${carlos:forUriComponent(page.orderBy)}&amp;limit1=${carlos:forUriComponent(page.previousOffset)}&amp;limit2=${carlos:forUriComponent(page.limit)}&amp;pageStarts=${carlos:forUriComponent(page.previousHistory)}"><fmt:message key="admin.providersearchresults.btnLastPage"/></a>
                </c:when>
                <c:otherwise>
                    <a href="${ctx}/admin/ViewProviderSearchResults?keyword=${carlos:forUriComponent(page.keyword)}&amp;search_mode=${carlos:forUriComponent(page.searchMode)}&amp;orderby=${carlos:forUriComponent(page.orderBy)}&amp;limit1=${carlos:forUriComponent(page.previousOffset)}&amp;limit2=${carlos:forUriComponent(page.limit)}&amp;pageStarts=${carlos:forUriComponent(page.previousHistory)}"><fmt:message key="admin.providersearchresults.btnLastPage"/></a>
                </c:otherwise>
            </c:choose> |
        </c:if>
        <c:if test="${page.hasNext}">
            <c:choose>
                <c:when test="${page.searchStatus ne null}">
                    <a href="${ctx}/admin/ViewProviderSearchResults?keyword=${carlos:forUriComponent(page.keyword)}&amp;search_mode=${carlos:forUriComponent(page.searchMode)}&amp;search_status=${carlos:forUriComponent(page.searchStatus)}&amp;orderby=${carlos:forUriComponent(page.orderBy)}&amp;limit1=${carlos:forUriComponent(page.nextOffset)}&amp;limit2=${carlos:forUriComponent(page.limit)}&amp;pageStarts=${carlos:forUriComponent(page.nextHistory)}"><fmt:message key="admin.providersearchresults.btnNextPage"/></a>
                </c:when>
                <c:otherwise>
                    <a href="${ctx}/admin/ViewProviderSearchResults?keyword=${carlos:forUriComponent(page.keyword)}&amp;search_mode=${carlos:forUriComponent(page.searchMode)}&amp;orderby=${carlos:forUriComponent(page.orderBy)}&amp;limit1=${carlos:forUriComponent(page.nextOffset)}&amp;limit2=${carlos:forUriComponent(page.limit)}&amp;pageStarts=${carlos:forUriComponent(page.nextHistory)}"><fmt:message key="admin.providersearchresults.btnNextPage"/></a>
                </c:otherwise>
            </c:choose>
        </c:if>
        <p><fmt:message key="admin.providersearchresults.msgClickForEditing"/></p>
    </div>
    </body>
</html>
