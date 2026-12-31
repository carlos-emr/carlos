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

    Clinician Self-Service Ontario ONE ID Account Management Page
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
    <title><fmt:message key="oneid.account.title"/></title>
    <link rel="stylesheet" href="${pageContext.request.contextPath}/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
</head>
<body class="bg-light">
<main class="container py-4" style="max-width: 780px;">
    <h1 class="h4 mb-3"><fmt:message key="oneid.account.heading"/></h1>

    <c:if test="${param.disconnected eq '1'}">
        <div class="alert alert-success" role="status"><fmt:message key="oneid.account.disconnectedSuccess"/></div>
    </c:if>
    <c:if test="${param.unlinked eq '1'}">
        <div class="alert alert-success" role="status"><fmt:message key="oneid.account.unlinkedSuccess"/></div>
    </c:if>
    <c:if test="${not empty param.error}">
        <div class="alert alert-danger" role="alert">
            <fmt:message key="oneid.account.actionFailed"/>:
            <code><carlos:encode value="${param.error}" context="html"/></code>
        </div>
    </c:if>

    <div class="card mb-3">
        <div class="card-header"><fmt:message key="oneid.account.linkStatusHeading"/></div>
        <div class="card-body">
            <c:choose>
                <c:when test="${oneIdAccount.linked}">
                    <p class="mb-2">
                        <span class="badge bg-success"><fmt:message key="oneid.account.linked"/></span>
                    </p>
                    <%-- The controller hands over a grant only while it can still be used; a step-up
                         grant that ended without a disconnect is not shown as the session's. --%>
                    <c:if test="${not empty oneIdAccount.activeGrant}">
                        <p class="mb-2">
                            <strong><fmt:message key="oneid.account.activeSessionLabel"/>:</strong>
                            <carlos:encode value="${oneIdAccount.activeGrant.flowMode}" context="html"/>
                        </p>
                        <c:if test="${not empty oneIdAccount.activeGrant.selectedUaoUpi}">
                            <p class="mb-2">
                                <strong><fmt:message key="oneid.account.organizationLabel"/>:</strong>
                                <c:choose>
                                    <c:when test="${not empty oneIdAccount.activeGrant.selectedUaoName}">
                                        <carlos:encode value="${oneIdAccount.activeGrant.selectedUaoName}" context="html"/>
                                        <span class="text-muted small">(<carlos:encode value="${oneIdAccount.activeGrant.selectedUaoUpi}" context="html"/>)</span>
                                    </c:when>
                                    <c:otherwise>
                                        <carlos:encode value="${oneIdAccount.activeGrant.selectedUaoUpi}" context="html"/>
                                    </c:otherwise>
                                </c:choose>
                            </p>
                        </c:if>
                    </c:if>
                    <c:if test="${oneIdAccount.awaitingOrganization}">
                        <div class="alert alert-info py-2" role="status">
                            <fmt:message key="oneid.account.awaitingOrganization"/>
                            <a class="alert-link" href="${pageContext.request.contextPath}/oneId/uaoSelect">
                                <fmt:message key="oneid.account.chooseOrganizationLink"/>
                            </a>
                        </div>
                    </c:if>
                    <c:if test="${oneIdAccount.canConnect}">
                        <form method="post" action="${pageContext.request.contextPath}/oneId/connect" class="d-inline me-2">
                            <input type="hidden" name="returnDestination" value="PROVIDER_ONEID_ACCOUNT"/>
                            <button type="submit" class="btn btn-primary btn-sm">
                                <fmt:message key="oneid.account.connectButton"/>
                            </button>
                        </form>
                    </c:if>
                    <%-- Offered only when the user has more than one organisation to switch among. --%>
                    <c:if test="${oneIdAccount.canSwitchOrganization}">
                        <a class="btn btn-outline-primary btn-sm me-2" href="${pageContext.request.contextPath}/oneId/uaoSelect">
                            <fmt:message key="oneid.account.switchOrganizationLink"/>
                        </a>
                    </c:if>
                    <c:if test="${not empty oneIdAccount.activeGrant or oneIdAccount.awaitingOrganization}">
                        <form method="post" action="${pageContext.request.contextPath}/oneId/disconnect" class="d-inline me-2">
                            <button type="submit" class="btn btn-outline-warning btn-sm">
                                <fmt:message key="oneid.account.disconnectButton"/>
                            </button>
                        </form>
                    </c:if>
                </c:when>
                <c:otherwise>
                    <p><fmt:message key="oneid.account.notLinked"/></p>
                    <c:if test="${oneIdAccount.profileActive}">
                        <p><fmt:message key="oneid.account.linkNeedsOperatorNote"/></p>
                        <form method="post" action="${pageContext.request.contextPath}/oneId/linkStart" autocomplete="off">
                            <div class="mb-2">
                                <label class="form-label" for="linkLocalPassword"><fmt:message key="oneid.directChallenge.localLoginLabel"/></label>
                                <input id="linkLocalPassword" name="localPassword" type="password" class="form-control" required/>
                            </div>
                            <c:if test="${oneIdAccount.requiresPin}">
                                <div class="mb-2">
                                    <label class="form-label" for="linkPin"><fmt:message key="oneid.directChallenge.pin"/></label>
                                    <input id="linkPin" name="pin" type="password" class="form-control" required/>
                                </div>
                            </c:if>
                            <c:if test="${oneIdAccount.requiresMfa}">
                                <div class="mb-2">
                                    <label class="form-label" for="linkMfaCode"><fmt:message key="oneid.directChallenge.mfaCode"/></label>
                                    <input id="linkMfaCode" name="mfaCode" type="text" inputmode="numeric" pattern="[0-9]{6}" maxlength="6" class="form-control" required/>
                                </div>
                            </c:if>
                            <button type="submit" class="btn btn-primary btn-sm">
                                <fmt:message key="oneid.account.linkButton"/>
                            </button>
                        </form>
                    </c:if>
                </c:otherwise>
            </c:choose>
        </div>
    </div>

    <c:if test="${oneIdAccount.linked}">
        <div class="card border-danger">
            <div class="card-header text-danger"><fmt:message key="oneid.account.unlinkHeading"/></div>
            <div class="card-body">
                <p class="small text-muted"><fmt:message key="oneid.account.unlinkDescription"/></p>
                <form method="post" action="${pageContext.request.contextPath}/oneId/unlink" autocomplete="off">
                    <div class="mb-3">
                        <label class="form-label" for="localPassword"><fmt:message key="oneid.directChallenge.localLoginLabel"/></label>
                        <input id="localPassword" name="localPassword" type="password" class="form-control" required/>
                    </div>
                    <div class="form-check mb-3">
                        <input id="confirmUnlink" name="confirmUnlink" value="true" type="checkbox" class="form-check-input" required/>
                        <label class="form-check-label" for="confirmUnlink"><fmt:message key="oneid.account.unlinkConfirm"/></label>
                    </div>
                    <button type="submit" class="btn btn-danger btn-sm"><fmt:message key="oneid.account.unlinkButton"/></button>
                </form>
            </div>
        </div>
    </c:if>
</main>
</body>
</html>
