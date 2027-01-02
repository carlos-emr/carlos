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
    manageProvider.jsp
    Purpose: Lists provider group memberships so authorized users can select providers
             for a report action and submit the updated list to DbManageProvider.
    Data (from ReportProvidersController):
    - page (ReportProviderListViewModel): action, headingAction, and checklist rows.
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="oscarReport.manageProvider.btnSubmit" var="submitLabel"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <meta charset="UTF-8"/>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
        <title><fmt:message key="oscarReport.manageProvider.title"/></title>
    </head>
    <body>
    <div class="container">
    <div class="searchBox">

        <div class="page-header-bar">
            <h4 class="page-header-title">
                <svg xmlns="http://www.w3.org/2000/svg" width="18" height="18" fill="currentColor" viewBox="0 0 16 16" class="page-header-icon">
                    <path d="M7 14s-1 0-1-1 1-4 5-4 5 3 5 4-1 1-1 1zm4-6a3 3 0 1 0 0-6 3 3 0 0 0 0 6m-5.784 6A2.24 2.24 0 0 1 5 13c0-1.355.68-2.75 1.936-3.72A6.3 6.3 0 0 0 5 9c-4 0-5 3-5 4s1 1 1 1zM4.5 8a2.5 2.5 0 1 0 0-5 2.5 2.5 0 0 0 0 5"/>
                </svg>
                &nbsp;<fmt:message key="oscarReport.manageProvider.msgManageProvider"/>
                <span class="text-info">${carlos:forHtmlContent(page.headingAction)}</span>
            </h4>
        </div>

        <form name="form1" action="DbManageProvider" method="post">
            <table class="table table-hover table-sm table-striped">
                <thead>
                <tr>
                    <th width="40%"><fmt:message key="oscarReport.manageProvider.msgTeam"/></th>
                    <th width="50%"><fmt:message key="oscarReport.manageProvider.msgProviderName"/></th>
                    <th width="10%"><fmt:message key="oscarReport.manageProvider.msgCheck"/></th>
                </tr>
                </thead>
                <tbody>
                <c:forEach var="row" items="${page.rows}">
                    <tr>
                        <td>${carlos:forHtmlContent(row.team)}</td>
                        <td>${carlos:forHtmlContent(row.providerName)}</td>
                        <td>
                            <input type="checkbox"
                                   name="provider"
                                   value="${carlos:forHtmlAttribute(row.checkboxValue)}"
                                   <c:if test="${row.checked}">checked</c:if>>
                        </td>
                    </tr>
                </c:forEach>
                </tbody>
            </table>

            <%-- A browser sends nothing for a box without a tick. This field says that the list was sent. --%>
            <input type="hidden" name="provider" value="">
            <input type="hidden" name="action" value="${carlos:forHtmlAttribute(page.action)}">
            <input class="btn btn-sm btn-primary" type="submit" value="${carlos:forHtmlAttribute(submitLabel)}">
        </form>

    </div>
    </div>
    </body>
</html>
