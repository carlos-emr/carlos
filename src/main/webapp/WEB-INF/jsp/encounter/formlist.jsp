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
    Chart Forms list (formlist.jsp), served by /encounter/ViewFormlist.
    Lists every saved form of one patient, grouped by form type, newest first within each type,
    and pages through them with FormListPageCalculator via CarlosFormListViewModelAssembler.
    @since 2001 (original), paging restored 2026-11-05
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <meta charset="UTF-8"/>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="encounter.formlist.title"/></title>
        <carlos:stylesheet href="/css/carlosPage.css"/>
        <carlos:stylesheet href="/encounter/encounterStyles.css"/>
        <carlos:stylesheet href="/css/fontawesome-all.min.css"/>
        <carlos:stylesheet href="/css/encounter/formlist.css"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
    </head>
    <body class="formlist-body" data-start="window-focus">
        <table class="formlist-banner" role="presentation">
            <tr>
                <td class="heading-cell"><fmt:message key="encounter.formlist.msgFormList"/></td>
            </tr>
        </table>
        <div class="formlist-container">
            <c:forEach var="problem" items="${page.problems}">
                <p role="alert">
                    <i class="fa-solid fa-triangle-exclamation" aria-hidden="true"></i>
                    <c:if test="${problem.label ne null}">
                        <strong><carlos:encode value="${problem.label}"/>:</strong>
                    </c:if>
                    <carlos:encode value="${problem.clinical}"/>
                </p>
            </c:forEach>
            <table class="formlist-table">
                <tr class="formlist-header-row">
                    <th scope="col" class="formlist-col-name"><fmt:message key="encounter.formlist.formName"/></th>
                    <th scope="col" class="formlist-col-created"><fmt:message key="encounter.formlist.formCreated"/></th>
                    <th scope="col" class="formlist-col-edited"><fmt:message key="encounter.formlist.formEditedTime"/></th>
                </tr>
                <c:forEach var="row" items="${page.rows}">
                    <tr class="${carlos:forHtmlAttribute(row.rowClass)}">
                        <td>
                            <%-- Keep window.opener (no rel="noopener") so form/form-completion.js can refresh this list on save. --%>
                            <a href="${carlos:forHtmlAttribute(row.formUrl)}"
                               data-on-click="open-window"
                               data-window="${carlos:forHtmlAttribute(row.windowName)}"
                               data-window-size="960x700"><carlos:encode value="${row.formName}"/><c:if test="${row.currentRow}"> (current)</c:if></a>
                            <c:if test="${row.problem ne null}">
                                <i class="fa-solid fa-triangle-exclamation" role="img"
                                   aria-label="${carlos:forHtmlAttribute(row.problem)}"
                                   title="${carlos:forHtmlAttribute(row.problem)}"></i>
                            </c:if>
                        </td>
                        <td class="formlist-center"><carlos:encode value="${row.created}"/></td>
                        <td class="formlist-center"><carlos:encode value="${row.edited}"/></td>
                    </tr>
                </c:forEach>
                <c:if test="${page.hasPrevious or page.hasNext}">
                    <tr>
                        <td colspan="3" class="formlist-center">
                            <c:if test="${page.hasPrevious}">
                                <a href="${carlos:forHtmlAttribute(page.previousUrl)}"><fmt:message key="encounter.formlist.formLastpage"/></a>
                            </c:if>
                            <c:if test="${page.hasPrevious and page.hasNext}"> | </c:if>
                            <c:if test="${page.hasNext}">
                                <a href="${carlos:forHtmlAttribute(page.nextUrl)}"><fmt:message key="encounter.formlist.formNextPage"/></a>
                            </c:if>
                        </td>
                    </tr>
                </c:if>
            </table>
        </div>
    </body>
</html>
