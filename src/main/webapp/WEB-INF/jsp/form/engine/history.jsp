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
  Saved records of one form of one patient, whether or not the form is installed. A record that cannot be opened keeps its
  line, with the reason and a link to the explanation.

  Request attributes: formHistory (HistoryPage) from form/nativeHistory, and confidentiality, see printed-end.jspf.

  @since 2026-12-22
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="/WEB-INF/oscar-tag.tld" prefix="oscar" %>
<c:set var="page" value="${requestScope.formHistory}"/>
<c:set var="root" value="${carlos:forHtmlAttribute(pageContext.request.contextPath)}"/>
<fmt:setLocale value="${page.language()}"/>
<fmt:setBundle basename="oscarResources"/>
<!doctype html>
<html lang="${carlos:forHtmlAttribute(page.language())}">
<head>
    <meta charset="utf-8">
    <title><fmt:message key="form.engine.history.title"/><c:if test="${not empty page.form()}">: <carlos:encode value="${page.form()}"/></c:if></title>
    <link rel="icon" href="${root}/images/favicon.ico">
    <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
</head>
<body>
<main class="container-fluid py-3">
    <p class="fw-bold mb-2"><oscar:nameage demographicNo="${page.patient()}"/></p>
    <h1 class="h4"><fmt:message key="form.engine.history.title"/><c:if test="${not empty page.form()}">: <carlos:encode value="${page.form()}"/></c:if></h1>
    <c:forEach var="problem" items="${page.problems()}">
        <p class="alert alert-warning py-2" role="alert"><i class="fa-solid fa-triangle-exclamation" aria-hidden="true"></i>
            <c:if test="${not empty problem.label()}"><strong><carlos:encode value="${problem.label()}"/>:</strong></c:if>
            <carlos:encode value="${problem.text()}"/></p>
    </c:forEach>
    <c:choose>
        <c:when test="${not empty page.rows()}">
            <div class="table-responsive">
                <table class="table table-sm table-striped align-middle" id="form-history">
                    <thead>
                    <tr>
                        <th scope="col"><fmt:message key="form.engine.history.edited"/></th>
                        <th scope="col"><fmt:message key="form.engine.history.created"/></th>
                        <th scope="col"><fmt:message key="form.engine.history.author"/></th>
                        <th scope="col"><fmt:message key="form.engine.history.release"/></th>
                        <th scope="col"><fmt:message key="form.engine.history.state"/></th>
                        <th scope="col"><fmt:message key="form.engine.history.actions"/></th>
                    </tr>
                    </thead>
                    <tbody>
                    <c:forEach var="row" items="${page.rows()}">
                        <tr>
                            <td><carlos:encode value="${row.edited()}"/>
                                <c:if test="${row.latest()}"><span class="badge text-bg-primary"><fmt:message key="form.engine.history.latest"/></span></c:if>
                                <c:if test="${row.label() ne page.form()}"><br><small><carlos:encode value="${row.label()}"/></small></c:if></td>
                            <td><carlos:encode value="${row.created()}"/></td>
                            <td><carlos:encode value="${row.author()}"/></td>
                            <td><carlos:encode value="${row.release()}"/></td>
                            <td><c:choose>
                                <c:when test="${row.complete() eq true}"><fmt:message key="form.engine.history.complete"/></c:when>
                                <c:when test="${row.complete() eq false}"><fmt:message key="form.engine.history.incomplete"/></c:when>
                            </c:choose></td>
                            <td><c:choose>
                                <c:when test="${not empty row.problem()}">
                                    <i class="fa-solid fa-triangle-exclamation text-warning" aria-hidden="true"></i>
                                    <carlos:encode value="${row.problem()}"/>
                                    <a href="${root}${carlos:forHtmlAttribute(row.openUrl())}"><fmt:message key="form.engine.history.why"/></a>
                                </c:when>
                                <c:otherwise>
                                    <a class="btn btn-sm btn-outline-primary" href="${root}${carlos:forHtmlAttribute(row.openUrl())}"><i class="fa-solid fa-folder-open" aria-hidden="true"></i> <fmt:message key="form.engine.history.open"/></a>
                                    <c:if test="${not empty row.printUrl()}">
                                        <a class="btn btn-sm btn-outline-secondary" href="${root}${carlos:forHtmlAttribute(row.printUrl())}"><i class="fa-solid fa-print" aria-hidden="true"></i> <fmt:message key="form.engine.history.print"/></a>
                                    </c:if>
                                    <c:if test="${not empty row.exportUrl()}">
                                        <a class="btn btn-sm btn-outline-secondary" href="${root}${carlos:forHtmlAttribute(row.exportUrl())}"><i class="fa-solid fa-file-export" aria-hidden="true"></i> <fmt:message key="form.engine.history.export"/></a>
                                    </c:if>
                                </c:otherwise>
                            </c:choose></td>
                        </tr>
                    </c:forEach>
                    </tbody>
                </table>
            </div>
            <c:if test="${page.pages() gt 1}">
                <nav class="d-flex gap-3 align-items-center" id="form-history-pages">
                    <c:if test="${not empty page.previousUrl()}"><a rel="prev" href="${root}${carlos:forHtmlAttribute(page.previousUrl())}"><fmt:message key="form.engine.history.previous"/></a></c:if>
                    <span><fmt:message key="form.engine.history.page"><fmt:param value="${page.page()}"/><fmt:param value="${page.pages()}"/></fmt:message></span>
                    <c:if test="${not empty page.nextUrl()}"><a rel="next" href="${root}${carlos:forHtmlAttribute(page.nextUrl())}"><fmt:message key="form.engine.history.next"/></a></c:if>
                </nav>
            </c:if>
        </c:when>
        <%-- After a failure an empty list says nothing about what is saved. --%>
        <c:when test="${empty page.problems()}"><p id="form-history-none"><fmt:message key="form.engine.history.none"/></p></c:when>
    </c:choose>
    <p class="mt-3"><a href="${root}${carlos:forHtmlAttribute(page.formsUrl())}"><fmt:message key="form.engine.history.allForms"/></a></p>
</main>
<%@ include file="/WEB-INF/jsp/form/engine/printed-end.jspf" %>
</body>
</html>
