<%--
  Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.

  This software is published under the GNU Affero General Public License.
  This program is free software; you can redistribute it and/or
  modify it under the terms of the GNU Affero General Public License
  as published by the Free Software Foundation; version 3
  of the License, or (at your option) any later version.

  This program is distributed in the hope that it will be useful,
  but WITHOUT ANY WARRANTY; without even the implied warranty of
  MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
  GNU Affero General Public License for more details.

  You should have received a copy of the GNU Affero General Public License
  along with this program; if not, see <https://www.gnu.org/licenses/>.

  SPDX-License-Identifier: AGPL-3.0-or-later

  CARLOS EMR Project
  https://github.com/carlos-emr/carlos

  Purpose:
  Administration > Ontario SMART & eReferral > audit log. Lists ereferral_audit_log newest first,
  for everybody or one patient, with the request attributes set by EReferralAdministrationController.

  @since 2026-12-25
--%>
<%@ page contentType="text/html; charset=UTF-8" session="false" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%@ taglib prefix="fmt" uri="jakarta.tags.fmt" %>
<%@ taglib prefix="carlos" uri="carlos" %>
<fmt:setLocale value="${ereferralLocale}"/>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!doctype html>
<html lang="${carlos:forHtmlAttribute(ereferralLocale.language)}">
<head>
    <meta charset="utf-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <title><fmt:message key="ereferral.admin.audit.title"/></title>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
</head>
<body class="bg-light">
<main class="container-fluid py-4">
    <h1 class="h3 mb-2"><fmt:message key="ereferral.admin.audit.title"/></h1>
    <p class="text-body-secondary"><fmt:message key="ereferral.admin.audit.intro"/></p>

    <c:url var="allUrl" value="/admin/ereferral/viewAuditLog"/>
    <c:url var="firstPageUrl" value="/admin/ereferral/viewAuditLog">
        <c:if test="${not empty auditDemographicNo}"><c:param name="demographicNo" value="${auditDemographicNo}"/></c:if>
    </c:url>
    <form method="get" action="${carlos:forHtmlAttribute(allUrl)}" class="row g-2 align-items-end mb-3" autocomplete="off">
        <div class="col-auto">
            <label for="auditDemographicNo" class="form-label"><fmt:message key="ereferral.admin.audit.col.patient"/></label>
            <input type="text" inputmode="numeric" maxlength="10" id="auditDemographicNo" name="demographicNo"
                   class="form-control form-control-sm${auditFilterInvalid ? ' is-invalid' : ''}"
                   value="${carlos:forHtmlAttribute(auditDemographicNo)}"
                   aria-invalid="${auditFilterInvalid ? 'true' : 'false'}"<c:if test="${auditFilterInvalid}"> aria-describedby="auditFilterError"</c:if>>
        </div>
        <div class="col-auto">
            <button type="submit" class="btn btn-sm btn-primary"><fmt:message key="ereferral.admin.audit.btn.filter"/></button>
            <a id="auditClear" class="btn btn-sm btn-outline-secondary" href="${carlos:forHtmlAttribute(allUrl)}"><fmt:message key="ereferral.admin.audit.btn.clear"/></a>
        </div>
        <c:if test="${auditFilterInvalid}">
            <div class="col-12 text-danger" id="auditFilterError" role="alert"><fmt:message key="ereferral.admin.audit.error.patient"/></div>
        </c:if>
    </form>

    <c:choose>
        <c:when test="${empty auditEntries}">
            <c:if test="${not auditFilterInvalid}">
                <div class="alert alert-info" role="status"><fmt:message key="ereferral.admin.audit.empty"/></div>
            </c:if>
        </c:when>
        <c:otherwise>
            <div class="table-responsive">
                <table id="auditEntries" class="table table-striped table-sm align-middle small">
                    <thead>
                    <tr>
                        <th scope="col"><fmt:message key="ereferral.admin.audit.col.time"/></th>
                        <th scope="col"><fmt:message key="ereferral.admin.audit.col.user"/></th>
                        <th scope="col"><fmt:message key="ereferral.admin.audit.col.patient"/></th>
                        <th scope="col"><fmt:message key="ereferral.admin.audit.col.application"/></th>
                        <th scope="col"><fmt:message key="ereferral.admin.audit.col.operation"/></th>
                        <th scope="col"><fmt:message key="ereferral.admin.audit.col.outcome"/></th>
                        <th scope="col"><fmt:message key="ereferral.admin.audit.col.reason"/></th>
                        <th scope="col"><fmt:message key="ereferral.admin.audit.col.correlationId"/></th>
                    </tr>
                    </thead>
                    <tbody>
                    <c:forEach items="${auditEntries}" var="entry">
                        <tr>
                            <td class="text-nowrap"><carlos:encode value="${entry.time}"/></td>
                            <td><carlos:encode value="${entry.user}"/></td>
                            <td><carlos:encode value="${entry.demographicNo}"/></td>
                            <td class="text-break"><carlos:encode value="${entry.application}"/></td>
                            <td class="text-break"><carlos:encode value="${entry.operation}"/></td>
                            <td><carlos:encode value="${entry.outcome}"/></td>
                            <td class="text-break"><carlos:encode value="${entry.reason}"/></td>
                            <td class="text-break"><carlos:encode value="${entry.correlationId}"/></td>
                        </tr>
                    </c:forEach>
                    </tbody>
                </table>
            </div>
        </c:otherwise>
    </c:choose>
    <c:if test="${auditContinued or not empty auditNextAfter}">
        <nav class="d-flex gap-2" aria-label="<fmt:message key="ereferral.admin.audit.pages"/>">
            <c:if test="${auditContinued}">
                <a id="auditFirstPage" class="btn btn-sm btn-outline-primary" href="${carlos:forHtmlAttribute(firstPageUrl)}"><fmt:message key="ereferral.workqueue.firstPage"/></a>
            </c:if>
            <c:if test="${not empty auditNextAfter}">
                <c:url var="nextPageUrl" value="/admin/ereferral/viewAuditLog">
                    <c:if test="${not empty auditDemographicNo}"><c:param name="demographicNo" value="${auditDemographicNo}"/></c:if>
                    <c:param name="after" value="${auditNextAfter}"/>
                </c:url>
                <a id="auditNextPage" class="btn btn-sm btn-primary" href="${carlos:forHtmlAttribute(nextPageUrl)}"><fmt:message key="ereferral.workqueue.nextPage"/></a>
            </c:if>
        </nav>
    </c:if>
</main>
</body>
</html>
