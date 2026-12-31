<%--
  Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
  SPDX-License-Identifier: AGPL-3.0-or-later

  This program is free software: you can redistribute it and/or modify
  it under the terms of the GNU Affero General Public License as
  published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.

  This program is distributed in the hope that it will be useful,
  but WITHOUT ANY WARRANTY; without even the implied warranty of
  MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
  GNU Affero General Public License for more details.

  You should have received a copy of the GNU Affero General Public License
  along with this program. If not, see <https://www.gnu.org/licenses/>.

  CARLOS EMR Project
  https://github.com/carlos-emr/carlos
<%--
  Administration report: installed forms, saved records without a form, and faults, each with what to do about it. It shows
  counts only. The choice of lines and their order are part of the address, so the page needs no script.

  Request attribute: availability (AvailabilityPage) from form/nativeHandlers.

  @since 2026-12-22
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<c:set var="page" value="${requestScope.availability}"/>
<c:set var="choice" value="${page.choice()}"/>
<c:set var="root" value="${carlos:forHtmlAttribute(pageContext.request.contextPath)}"/>
<fmt:setLocale value="${page.language()}"/>
<fmt:setBundle basename="oscarResources"/>
<!doctype html>
<html lang="${carlos:forHtmlAttribute(page.language())}">
<head>
    <meta charset="utf-8">
    <title><fmt:message key="form.engine.report.title"/></title>
    <link rel="icon" href="${root}/images/favicon.ico">
    <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
</head>
<body class="BodyStyle">
<main class="container-fluid py-3">
    <h4><fmt:message key="form.engine.report.title"/></h4>
    <p><fmt:message key="form.engine.report.intro"/></p>
    <p>
        <fmt:message key="form.engine.report.generation"/>:
        <strong id="generation"><c:choose>
            <c:when test="${empty page.report().generation()}"><fmt:message key="form.engine.report.nothingInstalled"/></c:when>
            <c:otherwise><carlos:encode value="${page.report().generation()}"/></c:otherwise>
        </c:choose></strong>
        &middot; <fmt:message key="form.engine.report.created"/> <carlos:encode value="${page.created()}"/>
        <a class="ms-2" href="${root}${carlos:forHtmlAttribute(page.againUrl())}"><i class="fa-solid fa-rotate" aria-hidden="true"></i> <fmt:message key="form.engine.report.again"/></a>
        <a class="ms-2" href="${root}${carlos:forHtmlAttribute(page.csvUrl())}"><i class="fa-solid fa-file-csv" aria-hidden="true"></i> <fmt:message key="form.engine.report.csv"/></a>
    </p>
    <c:if test="${page.notListed() gt 0}">
        <p id="not-listed"><fmt:message key="form.engine.report.notListed"/>:
            <a href="${root}${carlos:forHtmlAttribute(page.notListedUrl())}">${carlos:forHtmlContent(page.notListed())}</a></p>
    </c:if>
    <ul class="nav nav-tabs mb-3">
        <li class="nav-item"><a class="nav-link${choice.all() ? '' : ' active'}" ${choice.all() ? '' : 'aria-current="page"'} href="${root}${carlos:forHtmlAttribute(page.showUrl(false))}"><fmt:message key="form.engine.report.attention"/> <span class="badge ${page.attention() gt 0 ? 'text-bg-warning' : 'text-bg-success'}">${carlos:forHtmlContent(page.attention())}</span></a></li>
        <li class="nav-item"><a class="nav-link${choice.all() ? ' active' : ''}" ${choice.all() ? 'aria-current="page"' : ''} href="${root}${carlos:forHtmlAttribute(page.showUrl(true))}"><fmt:message key="form.engine.report.all"/> <span class="badge text-bg-secondary">${carlos:forHtmlContent(page.report().lines().size())}</span></a></li>
    </ul>
    <form method="get" action="${root}/form/nativeHandlers" class="row g-2 align-items-end mb-3">
        <input type="hidden" name="show" value="${choice.all() ? 'all' : 'attention'}">
        <c:if test="${not empty choice.sort()}">
            <input type="hidden" name="sort" value="${carlos:forHtmlAttribute(choice.sort().name())}">
            <input type="hidden" name="order" value="${choice.descending() ? 'desc' : 'asc'}">
        </c:if>
        <div class="col-auto">
            <label class="form-label" for="filter-kind"><fmt:message key="form.engine.report.column.KIND"/></label>
            <select class="form-select form-select-sm" id="filter-kind" name="kind">
                <option value=""><fmt:message key="form.engine.report.any"/></option>
                <c:forEach var="kind" items="${page.kinds()}">
                    <option value="${carlos:forHtmlAttribute(kind.name())}" ${kind eq choice.kind() ? 'selected' : ''}><fmt:message key="form.engine.report.kind.${kind.name()}"/></option>
                </c:forEach>
            </select>
        </div>
        <div class="col-auto">
            <label class="form-label" for="filter-state"><fmt:message key="form.engine.report.column.STATE"/></label>
            <select class="form-select form-select-sm" id="filter-state" name="state">
                <option value=""><fmt:message key="form.engine.report.any"/></option>
                <c:forEach var="state" items="${page.states()}">
                    <option value="${carlos:forHtmlAttribute(state)}" ${state eq choice.state() ? 'selected' : ''}><fmt:message key="form.engine.report.state.${state}"/></option>
                </c:forEach>
            </select>
        </div>
        <div class="col-auto">
            <label class="form-label" for="filter-text"><fmt:message key="form.engine.report.text"/></label>
            <input class="form-control form-control-sm" id="filter-text" name="text" maxlength="100" value="${carlos:forHtmlAttribute(choice.text())}">
        </div>
        <div class="col-auto"><button class="btn btn-sm btn-primary" type="submit"><fmt:message key="form.engine.report.filter"/></button></div>
    </form>
    <c:choose>
        <c:when test="${not empty page.lines()}">
            <div class="table-responsive">
                <table class="table table-sm table-striped" id="form-report">
                    <thead>
                    <tr>
                        <c:forEach var="column" items="${page.columns()}">
                            <th scope="col" aria-sort="${carlos:forHtmlAttribute(page.sorted(column))}"><a href="${root}${carlos:forHtmlAttribute(page.sortUrl(column))}"><fmt:message key="form.engine.report.column.${column.name()}"/></a>
                                <c:if test="${column eq choice.sort()}"><i class="fa-solid ${choice.descending() ? 'fa-caret-down' : 'fa-caret-up'}" aria-hidden="true"></i></c:if></th>
                        </c:forEach>
                        <th scope="col"><fmt:message key="form.engine.report.column.remedy"/></th>
                    </tr>
                    </thead>
                    <tbody>
                    <c:forEach var="line" items="${page.lines()}">
                        <tr>
                            <td><fmt:message key="form.engine.report.kind.${line.kind().name()}"/></td>
                            <td><c:choose>
                                    <c:when test="${line.kind().name() eq 'DELIVERY'}"><fmt:message key="form.engine.report.state.${line.state()}"/></c:when>
                                    <c:otherwise><carlos:encode value="${line.label()}"/>
                                        <c:if test="${line.key() ne line.label()}"><br><code><carlos:encode value="${line.key()}"/></code></c:if></c:otherwise>
                                </c:choose>
                                <c:if test="${not empty line.opener() and line.opener() ne line.key()}"><br><small><fmt:message key="form.engine.report.column.opener"/>: <carlos:encode value="${line.opener()}"/></small></c:if></td>
                            <td><carlos:encode value="${line.release()}"/>
                                <c:if test="${not empty line.policy()}"><br><small><fmt:message key="form.engine.report.policy.${line.policy()}"/></small></c:if>
                                <c:if test="${line.required()}"><br><span class="badge text-bg-info"><fmt:message key="form.engine.report.column.required"/></span></c:if></td>
                            <td><i class="fa-solid ${line.needsAttention() ? 'fa-triangle-exclamation text-warning' : 'fa-circle-check text-success'}" aria-hidden="true"></i>
                                <fmt:message key="form.engine.report.state.${line.state()}"/></td>
                            <td class="text-end">${carlos:forHtmlContent(line.records())}</td>
                            <td class="text-nowrap"><carlos:encode value="${page.saved(line)}"/></td>
                            <td><fmt:message key="form.engine.report.remedy.${page.remedy(line)}"/>
                                <c:if test="${not empty line.detail()}"><br><small class="text-body-secondary text-break"><carlos:encode value="${line.detail()}"/></small></c:if></td>
                        </tr>
                    </c:forEach>
                    </tbody>
                </table>
            </div>
        </c:when>
        <c:when test="${not choice.all() and page.attention() eq 0}"><p class="alert alert-success"><i class="fa-solid fa-circle-check" aria-hidden="true"></i> <fmt:message key="form.engine.report.fine"/></p></c:when>
        <c:otherwise><p><fmt:message key="form.engine.report.none"/></p></c:otherwise>
    </c:choose>
</main>
</body>
</html>
