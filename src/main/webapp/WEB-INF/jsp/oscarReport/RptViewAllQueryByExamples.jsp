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
    RptViewAllQueryByExamples.jsp
    =============================
    Purpose: Displays all previously executed queries for the current provider,
             allowing them to select and save any query as a favourite.

    Features:
    - Bootstrap 5 / HTML5 compliant layout
    - Strict script policy with external Flatpickr and carlosPage.js initialization
    - OWASP null-safe CARLOS encoding for all dynamic values
    - i18n via oscarResources bundle
    - Date-range filter to narrow query history
    - "Add to Favourite" button opens the editor (RptByExamplesFavoriteEdit) with the selected query

    Data (from QueryByExampleController):
    - queries     — the queries that ran (date, query, lastName, firstName)
    - startDate   — Start date filter currently applied (String)
    - endDate     — End date filter currently applied (String)

    Security:
    - Enforced by QueryByExampleController (_report or _admin read privilege)
    - CSRF token auto-injected by CsrfGuardScriptInjectionFilter

    @since 2001-2002
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="button.close" var="closeLabel"/>
<fmt:message key="yyyy-mm-dd" var="datePlaceholder"/>
<fmt:message key="oscarReport.RptByExample.MsgAddToFavorite" var="addToFavoriteLabel"/>
<c:set var="flatpickrLanguage"
       value="${pageContext.request.locale.language == 'es' || pageContext.request.locale.language == 'fr' || pageContext.request.locale.language == 'pl' || pageContext.request.locale.language == 'pt' ? pageContext.request.locale.language : 'en'}"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <meta charset="UTF-8">
    <title>
        <fmt:message key="oscarReport.RptByExample.MsgQueryByExamples"/> -
        <fmt:message key="oscarReport.RptByExample.MsgAllQueriesExecuted"/>
    </title>

    <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
    <carlos:stylesheet href="/share/css/extractedFromPages.css" media="all"/>
    <carlos:stylesheet href="/library/flatpickr/flatpickr.min.css"/>
    <carlos:script src="/library/flatpickr/flatpickr.min.js" defer="defer"/>
    <c:choose>
        <c:when test="${flatpickrLanguage == 'es'}">
            <carlos:script src="/library/flatpickr/l10n/es.js" defer="defer"/>
        </c:when>
        <c:when test="${flatpickrLanguage == 'fr'}">
            <carlos:script src="/library/flatpickr/l10n/fr.js" defer="defer"/>
        </c:when>
        <c:when test="${flatpickrLanguage == 'pl'}">
            <carlos:script src="/library/flatpickr/l10n/pl.js" defer="defer"/>
        </c:when>
        <c:when test="${flatpickrLanguage == 'pt'}">
            <carlos:script src="/library/flatpickr/l10n/pt.js" defer="defer"/>
        </c:when>
    </c:choose>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/report/queryByExampleHistory.js" defer="defer"/>
</head>
<body>

<div class="container" data-start="report.qbe.history"
     data-flatpickr-language="${carlos:forHtmlAttribute(flatpickrLanguage)}">

    <!-- Alert banner — hidden by default; surfaced via JS on error -->
    <div id="jsAlertBanner"
         class="alert alert-danger alert-dismissible"
         style="display:none"
         role="alert">
        <span id="jsAlertText"></span>
        <button type="button"
                class="btn-close"
                data-on-click="report.qbe.dismissAlert"
                aria-label="${carlos:forHtmlAttribute(closeLabel)}"></button>
    </div>

    <!-- Page header bar: report label on the left, date-range refresh form on the right -->
    <div class="page-header-bar d-flex align-items-center justify-content-between py-2 mb-3 border-bottom"
         id="header">
        <div class="d-flex align-items-center gap-2">
            <i class="fas fa-search text-secondary" aria-hidden="true"></i>
            <span class="fw-semibold"><fmt:message key="oscarReport.CDMReport.msgReport"/></span>
        </div>
        <form action="${pageContext.request.contextPath}/oscarReport/RptViewAllQueryByExamples"
              method="post"
              class="d-flex align-items-center gap-2">
            <label for="startDateInput" class="form-label form-label-sm mb-0">
                <fmt:message key="oscarReport.RptByExample.MsgAllQueriesExecutedFrom"/>:
            </label>
            <input type="text" id="startDateInput" name="startDate"
                   value="${carlos:forHtmlAttribute(startDate)}"
                   class="form-control form-control-sm" placeholder="${carlos:forHtmlAttribute(datePlaceholder)}"
                   style="width:8em"/>
            <label for="endDateInput" class="form-label form-label-sm mb-0">
                <fmt:message key="oscarReport.RptByExample.MsgTo"/>
            </label>
            <input type="text" id="endDateInput" name="endDate"
                   value="${carlos:forHtmlAttribute(endDate)}"
                   class="form-control form-control-sm" placeholder="${carlos:forHtmlAttribute(datePlaceholder)}"
                   style="width:8em"/>
            <button type="submit" class="btn btn-primary btn-sm"><fmt:message key="oscarReport.RptByExample.MsgRefresh"/></button>
        </form>
    </div>

    <!-- Main content area -->
    <div class="bg-light border rounded p-2">
        <div class="row g-2">

            <!-- Left sidebar column -->
            <div class="col-12 col-md-2"></div>

            <!-- Right content column: all-queries table -->
            <div class="col-12 col-md-10">

                <form id="favouriteForm"
                      action="${pageContext.request.contextPath}/oscarReport/RptByExamplesFavoriteEdit"
                      method="post">
                    <input type="hidden" id="newQuery" name="newQuery" value="error"/>

                    <table class="table table-sm table-hover">
                        <thead>
                            <tr>
                                <th scope="col" style="width:140px"><fmt:message key="oscarReport.RptByExample.MsgDate"/></th>
                                <th scope="col" style="width:400px"><fmt:message key="oscarReport.RptByExample.MsgQuery"/></th>
                                <th scope="col" style="width:100px"><fmt:message key="oscarReport.RptByExample.MsgProvider"/></th>
                                <th scope="col" style="width:100px"><fmt:message key="oscarReport.RptByExample.MsgAddToFavorite"/></th>
                            </tr>
                        </thead>
                        <tbody>
                            <c:forEach var="queryInfo" items="${queries}">
                                <tr>
                                    <td>${carlos:forHtmlContent(queryInfo.date)}</td>
                                    <td>${carlos:forHtmlContent(queryInfo.query)}</td>
                                    <td>${carlos:forHtmlContent(queryInfo.lastName)}, ${carlos:forHtmlContent(queryInfo.firstName)}</td>
                                    <td>
                                        <input type="button"
                                               class="btn btn-outline-secondary btn-sm"
                                               value="${carlos:forHtmlAttribute(addToFavoriteLabel)}"
                                               data-query="${carlos:forHtmlAttribute(queryInfo.query)}"
                                               data-on-click="report.qbe.addToFavorite"/>
                                    </td>
                                </tr>
                            </c:forEach>
                        </tbody>
                    </table>

                </form>
            </div><!-- end right column -->

        </div><!-- end .row -->
    </div><!-- end .bg-light -->

</div><!-- end .container -->

</body>
</html>
