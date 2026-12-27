<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.

    This software is published under the GNU Affero General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU Affero General Public License
    as published by the Free Software Foundation; either version 3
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

    Ontario ONE ID Under Authority Of (UAO) Administration Page
    @since 2026-12-05
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<!DOCTYPE html>
<html lang="${pageContext.request.locale.language}">
<head>
    <meta charset="UTF-8"/>
    <meta name="viewport" content="width=device-width, initial-scale=1"/>
    <title><fmt:message key="oneid.admin.uao.title"/></title>
    <link rel="stylesheet" href="${pageContext.request.contextPath}/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
</head>
<body class="bg-light">
<main class="container py-4">
    <h1 class="h4 mb-3"><fmt:message key="oneid.admin.uao.heading"/></h1>

    <c:if test="${oneIdUaoSuccess eq true}">
        <div class="alert alert-success" role="status"><fmt:message key="oneid.admin.uao.savedSuccess"/></div>
    </c:if>
    <c:if test="${not empty oneIdUaoErrorKey}">
        <div class="alert alert-danger" role="alert"><fmt:message key="${oneIdUaoErrorKey}"/></div>
    </c:if>
    <c:if test="${not empty oneIdUaoError}">
        <div class="alert alert-danger" role="alert"><carlos:encode value="${oneIdUaoError}" context="html"/></div>
    </c:if>

    <div class="card mb-3">
        <div class="card-header"><fmt:message key="oneid.admin.uao.addHeading"/></div>
        <div class="card-body">
            <form method="post" action="${pageContext.request.contextPath}/admin/oneId/uao">
                <input type="hidden" name="operation" value="save"/>
                <%-- No maxlength on these fields: the browser would drop the extra digit without a
                     word, and the rest can be another clinician's number. The server refuses it. --%>
                <div class="row g-3">
                    <div class="col-md-3">
                        <label class="form-label" for="providerNo"><fmt:message key="oneid.admin.uao.providerNo"/></label>
                        <input id="providerNo" name="providerNo" type="text" class="form-control" required/>
                    </div>
                    <div class="col-md-4">
                        <label class="form-label" for="uaoUpi"><fmt:message key="oneid.admin.uao.uaoUpi"/></label>
                        <input id="uaoUpi" name="uaoUpi" type="text" class="form-control" required
                               aria-describedby="uaoUpiHelp"/>
                        <div id="uaoUpiHelp" class="form-text"><fmt:message key="oneid.admin.uao.uaoUpiHelp"/></div>
                    </div>
                    <div class="col-md-5">
                        <label class="form-label" for="friendlyName"><fmt:message key="oneid.admin.uao.friendlyName"/></label>
                        <input id="friendlyName" name="friendlyName" type="text" class="form-control" required/>
                    </div>
                </div>
                <div class="form-check mt-2">
                    <input id="defaultAuthority" name="defaultAuthority" value="true" type="checkbox" class="form-check-input"/>
                    <label class="form-check-label" for="defaultAuthority"><fmt:message key="oneid.admin.uao.defaultLabel"/></label>
                </div>
                <button type="submit" class="btn btn-primary btn-sm mt-3"><fmt:message key="oneid.admin.uao.saveButton"/></button>
            </form>
        </div>
    </div>

    <div class="table-responsive">
        <table class="table table-sm table-striped bg-white">
            <thead>
                <tr>
                    <th><fmt:message key="oneid.admin.uao.providerNo"/></th>
                    <th><fmt:message key="oneid.admin.uao.uaoUpi"/></th>
                    <th><fmt:message key="oneid.admin.uao.friendlyName"/></th>
                    <th><fmt:message key="oneid.admin.uao.activeCol"/></th>
                    <th><fmt:message key="oneid.admin.uao.actionsCol"/></th>
                </tr>
            </thead>
            <tbody>
                <c:forEach var="u" items="${oneIdUaoList}">
                    <tr>
                        <td><carlos:encode value="${u.providerNo}" context="html"/></td>
                        <td><code><carlos:encode value="${u.uaoUpiAsString}" context="html"/></code></td>
                        <td><carlos:encode value="${u.friendlyName}" context="html"/></td>
                        <td><carlos:encode value="${u.active}" context="html"/></td>
                        <td>
                            <%-- Deactivating ends the clinician's ONE ID grants for the organisation. --%>
                            <c:if test="${u.active}">
                                <form method="post" action="${pageContext.request.contextPath}/admin/oneId/uao" class="d-inline">
                                    <input type="hidden" name="operation" value="deactivate"/>
                                    <input type="hidden" name="providerNo" value="${carlos:forHtmlAttribute(u.providerNo)}"/>
                                    <input type="hidden" name="uaoUpi" value="${carlos:forHtmlAttribute(u.uaoUpiAsString)}"/>
                                    <button type="submit" class="btn btn-outline-danger btn-sm">
                                        <fmt:message key="oneid.admin.uao.deactivateButton"/>
                                    </button>
                                </form>
                            </c:if>
                        </td>
                    </tr>
                </c:forEach>
            </tbody>
        </table>
    </div>
</main>
</body>
</html>
