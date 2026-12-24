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
--%>
<%@ page contentType="text/html; charset=UTF-8" session="false" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%@ taglib prefix="fmt" uri="jakarta.tags.fmt" %>
<%@ taglib prefix="carlos" uri="carlos" %>
<fmt:setLocale value="${ereferralLocale}"/>
<fmt:setBundle basename="oscarResources"/>
<!doctype html>
<html lang="${carlos:forHtmlAttribute(ereferralLocale.language)}">
<head>
    <meta charset="utf-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <title><fmt:message key="ereferral.workqueue.title"/></title>
    <link rel="stylesheet" href="<c:url value='/library/bootstrap/5.3.8/css/bootstrap.min.css'/>">
</head>
<body class="bg-light">
<main class="container py-4">
    <h1 class="h3 mb-3"><fmt:message key="ereferral.workqueue.title"/></h1>
    <c:choose>
        <c:when test="${empty ereferralRequests}">
            <div class="alert alert-info" role="status">
                <fmt:message key="ereferral.workqueue.empty"/>
            </div>
        </c:when>
        <c:otherwise>
            <div class="table-responsive">
                <table class="table table-striped table-sm align-middle">
                    <thead>
                    <tr>
                        <th scope="col"><fmt:message key="ereferral.col.requestId"/></th>
                        <th scope="col"><fmt:message key="ereferral.col.workflow"/></th>
                        <th scope="col"><fmt:message key="ereferral.col.status"/></th>
                        <th scope="col"><fmt:message key="ereferral.col.taskStatus"/></th>
                        <th scope="col"><fmt:message key="ereferral.col.actions"/></th>
                    </tr>
                    </thead>
                    <tbody>
                    <c:forEach items="${ereferralRequests}" var="item">
                        <tr>
                            <td><carlos:encode value="${item.fhirServiceRequestId}"/></td>
                            <td>
                                <carlos:encode value="${item.workflowKind}"/>
                                <c:if test="${ereferralNeedsToBeSeenIds.contains(item.id)}">
                                    <span class="badge text-bg-warning"><fmt:message key="ereferral.badge.needsToBeSeen"/></span>
                                </c:if>
                            </td>
                            <td>
                                <c:choose>
                                    <c:when test="${item.revoked}">
                                        <span class="badge bg-secondary"><fmt:message key="ereferral.badge.revoked"/></span>
                                    </c:when>
                                    <c:otherwise>
                                        <span class="badge bg-primary"><carlos:encode value="${item.status}"/></span>
                                    </c:otherwise>
                                </c:choose>
                            </td>
                            <td><carlos:encode value="${item.taskStatus}"/></td>
                            <td>
                                <c:url var="detailUrl" value="/ereferral/viewDetail">
                                    <c:param name="serviceRequestId" value="${item.fhirServiceRequestId}"/>
                                </c:url>
                                <a class="btn btn-sm btn-outline-primary" href="${carlos:forHtmlAttribute(detailUrl)}">
                                    <fmt:message key="ereferral.btn.viewDetail"/>
                                </a>
                            </td>
                        </tr>
                    </c:forEach>
                    </tbody>
                </table>
            </div>
        </c:otherwise>
    </c:choose>
</main>
<script src="<c:url value='/js/integration/ereferral-ui.js'/>"></script>
</body>
</html>
