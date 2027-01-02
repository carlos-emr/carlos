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
    RptByExamplesAllFavorites.jsp
    =============================
    Purpose: Popup window for managing saved favourite queries. Allows providers to
             edit the name/content of a saved query or delete it.

    Features:
    - Bootstrap 5 / HTML5 compliant layout
    - Strict script policy with external carlosPage.js action handlers
    - OWASP null-safe CARLOS encoding for all server-supplied values
    - i18n via oscarResources bundle
    - Edit posts to RptByExamplesFavoriteEdit, Delete to RptByExamplesFavoriteDelete
    - Close button reloads the opener window and closes this popup

    Data (from QueryByExampleFavouriteController):
    - favorites — the user's favourites (id, name, query)

    Security:
    - Enforced by QueryByExampleFavouriteController (_report or _admin read privilege)
    - CSRF token auto-injected by CsrfGuardScriptInjectionFilter

    @since 2001-2002
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="button.close" var="closeLabel"/>
<fmt:message key="oscarReport.RptByExample.MsgConfirmDelete" var="msgConfirmDelete"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title>
        <fmt:message key="oscarReport.RptByExample.MsgQueryByExamples"/> -
        <fmt:message key="oscarReport.RptByExample.MsgMyFavorites"/>
    </title>

    <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
    <carlos:stylesheet href="/share/css/extractedFromPages.css" media="all"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/report/queryByExampleFavorites.js" defer="defer"/>
</head>
<body>

<div class="container">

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

    <!-- Page header bar -->
    <div class="page-header-bar d-flex align-items-center justify-content-between py-2 mb-3 border-bottom"
         id="header">
        <div class="d-flex align-items-center gap-2">
            <i class="fas fa-star text-secondary" aria-hidden="true"></i>
            <span class="fw-semibold"><fmt:message key="oscarReport.CDMReport.msgReport"/></span>
        </div>
        <span>
            <fmt:message key="oscarReport.RptByExample.MsgQueryByExamples"/> -
            <fmt:message key="oscarReport.RptByExample.MsgMyFavorites"/>
        </span>
    </div>

    <!-- Favourites management form -->
    <form id="favoritesForm"
          action="${pageContext.request.contextPath}/oscarReport/RptByExamplesFavoriteEdit"
          method="post">

        <table class="table table-sm table-hover">
            <thead>
                <tr>
                    <th scope="col" style="width:200px"><fmt:message key="oscarReport.RptByExample.MsgName"/></th>
                    <th scope="col"><fmt:message key="oscarReport.RptByExample.MsgQuery"/></th>
                    <th scope="col" style="width:160px"></th>
                </tr>
            </thead>
            <tbody>
                <c:forEach var="favorite" items="${favorites}">
                    <tr>
                        <td>${carlos:forHtmlContent(favorite.name)}</td>
                        <td>${carlos:forHtmlContent(favorite.query)}</td>
                        <td class="text-nowrap">
                            <button type="submit" name="id" value="${carlos:forHtmlAttribute(favorite.id)}"
                                    class="btn btn-outline-secondary btn-sm"><fmt:message key="oscarReport.RptByExample.MsgEdit"/></button>
                            <button type="submit" name="id" value="${carlos:forHtmlAttribute(favorite.id)}"
                                    formaction="${pageContext.request.contextPath}/oscarReport/RptByExamplesFavoriteDelete"
                                    class="btn btn-danger btn-sm"
                                    data-confirm-message="${carlos:forHtmlAttribute(msgConfirmDelete)}"
                                    data-on-click="report.qbe.confirmDelete"><fmt:message key="oscarReport.RptByExample.MsgDelete"/></button>
                        </td>
                    </tr>
                </c:forEach>
            </tbody>
        </table>

    </form>

    <!-- Close button outside the submit form -->
    <div class="mt-2">
        <button type="button"
                class="btn btn-outline-secondary btn-sm"
                data-on-click="report.qbe.closeAndRefresh">
            <fmt:message key="global.btnClose"/>
        </button>
    </div>

</div><!-- end .container -->

</body>
</html>
