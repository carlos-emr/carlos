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
--%>
<%--
  Explains to a clinician why a form cannot be opened, that saved records are kept and what to do. It has no technical
  detail: that is in the audit entry and in the administration report. The sender has already set the HTTP status.

  Request attribute: formExplanation (FormExplanation).

  @since 2026-12-22
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="/WEB-INF/oscar-tag.tld" prefix="oscar" %>
<c:set var="page" value="${requestScope.formExplanation}"/>
<!doctype html>
<html lang="${carlos:forHtmlAttribute(page.language())}">
<head>
    <meta charset="utf-8">
    <title><carlos:encode value="${page.title()}"/></title>
    <link rel="icon" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/images/favicon.ico">
    <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
</head>
<body>
<main class="container py-4">
    <c:if test="${page.patient() gt 0}"><p class="fw-bold"><oscar:nameage demographicNo="${page.patient()}"/></p></c:if>
    <h1 class="h3"><carlos:encode value="${page.title()}"/></h1>
    <c:if test="${not empty page.form()}"><p class="fs-5" id="form-name"><carlos:encode value="${page.form()}"/></p></c:if>
    <p class="alert alert-warning" role="alert"><carlos:encode value="${page.text()}"/></p>
    <c:if test="${not empty page.links()}">
        <ul class="list-unstyled">
            <c:forEach var="link" items="${page.links()}">
                <li class="mb-2"><a class="btn btn-outline-primary" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}${carlos:forHtmlAttribute(link.url())}"><carlos:encode value="${link.label()}"/></a></li>
            </c:forEach>
        </ul>
    </c:if>
</main>
</body>
</html>
