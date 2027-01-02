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

    Ontario ONE ID Direct Login Local Proof Challenge Page
    @since 2026-12-05
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="https://owasp.org/www-project-csrfguard/Owasp.CsrfGuard.tld" prefix="csrf" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.request.locale.language}">
<head>
    <meta charset="UTF-8"/>
    <meta name="viewport" content="width=device-width, initial-scale=1"/>
    <title><fmt:message key="oneid.directChallenge.title"/></title>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
</head>
<body class="bg-light">
<main class="container py-5" style="max-width: 560px;">
    <div class="card shadow-sm">
        <div class="card-header bg-primary text-white">
            <h1 class="h5 mb-0"><fmt:message key="oneid.directChallenge.heading"/></h1>
        </div>
        <div class="card-body">
            <c:if test="${not empty oneIdChallengeError}">
                <div class="alert alert-danger" role="alert">
                    <c:choose>
                        <c:when test="${oneIdChallengeError eq 'NEW_PASSWORD_TOO_LONG'}">
                            <fmt:message key="provider.providerchangepassword.errorPasswordTooLong"/>
                        </c:when>
                        <c:otherwise>
                            <carlos:encode value="${oneIdChallengeError}" context="html"/>
                        </c:otherwise>
                    </c:choose>
                </div>
            </c:if>
            <c:choose>
                <c:when test="${not empty oneIdChallenge and oneIdChallenge.valid()}">
                    <p class="text-muted">
                        <fmt:message key="oneid.directChallenge.accountLabel"/>:
                        <strong><carlos:encode value="${oneIdChallenge.maskedUserName()}" context="html"/></strong>
                    </p>
                    <form method="post" action="${pageContext.request.contextPath}/oneId/directChallenge" autocomplete="off">
                        <input type="hidden" name="<csrf:tokenname/>" value="<csrf:tokenvalue/>"/>
                        <c:if test="${oneIdChallenge.requiresForcedPasswordReset()}">
                            <div class="alert alert-warning" role="status">
                                <fmt:message key="oneid.directChallenge.forcedResetNotice"/>
                            </div>
                            <div class="mb-3">
                                <label class="form-label" for="localPassword"><fmt:message key="oneid.directChallenge.currentLoginLabel"/></label>
                                <input id="localPassword" name="localPassword" type="password" class="form-control" required/>
                            </div>
                            <div class="mb-3">
                                <label class="form-label" for="newPassword"><fmt:message key="oneid.directChallenge.newLoginLabel"/></label>
                                <input id="newPassword" name="newPassword" type="password" class="form-control" required/>
                            </div>
                            <div class="mb-3">
                                <label class="form-label" for="confirmNewPassword"><fmt:message key="oneid.directChallenge.confirmNewLoginLabel"/></label>
                                <input id="confirmNewPassword" name="confirmNewPassword" type="password" class="form-control" required/>
                            </div>
                        </c:if>
                        <c:if test="${oneIdChallenge.requiresLocalPassword() and not oneIdChallenge.requiresForcedPasswordReset()}">
                            <div class="mb-3">
                                <label class="form-label" for="localPassword"><fmt:message key="oneid.directChallenge.localLoginLabel"/></label>
                                <input id="localPassword" name="localPassword" type="password" class="form-control" required/>
                            </div>
                        </c:if>
                        <c:if test="${oneIdChallenge.requiresPin()}">
                            <div class="mb-3">
                                <label class="form-label" for="pin"><fmt:message key="oneid.directChallenge.pin"/></label>
                                <input id="pin" name="pin" type="password" class="form-control" required/>
                            </div>
                        </c:if>
                        <c:if test="${oneIdChallenge.requiresMfaEnrollment()}">
                            <div class="alert alert-info" role="status">
                                <fmt:message key="oneid.directChallenge.mfaEnrollmentNotice"/>
                            </div>
                            <c:if test="${not empty oneIdChallenge.mfaQrImageData()}">
                                <fmt:message key="oneid.directChallenge.mfaQrAlt" var="mfaQrAlt"/>
                                <div class="mb-3 text-center">
                                    <img src="<carlos:encode value='${oneIdChallenge.mfaQrImageData()}' context='htmlAttribute'/>"
                                         alt="${carlos:forHtmlAttribute(mfaQrAlt)}"
                                         class="img-fluid border rounded p-2 bg-white"/>
                                </div>
                            </c:if>
                            <div class="mb-3">
                                <label class="form-label" for="mfaCode"><fmt:message key="oneid.directChallenge.mfaCode"/></label>
                                <input id="mfaCode" name="mfaCode" type="text" inputmode="numeric" pattern="[0-9]{6}" maxlength="6" class="form-control" required/>
                            </div>
                        </c:if>
                        <c:if test="${oneIdChallenge.requiresMfaCode() and not oneIdChallenge.requiresMfaEnrollment()}">
                            <div class="mb-3">
                                <label class="form-label" for="mfaCode"><fmt:message key="oneid.directChallenge.mfaCode"/></label>
                                <input id="mfaCode" name="mfaCode" type="text" inputmode="numeric" pattern="[0-9]{6}" maxlength="6" class="form-control" required/>
                            </div>
                        </c:if>
                        <c:if test="${oneIdChallenge.requiresAuaAcceptance()}">
                            <div class="form-check mb-3">
                                <input id="auaAccepted" name="auaAccepted" value="true" type="checkbox" class="form-check-input" required/>
                                <label class="form-check-label" for="auaAccepted"><fmt:message key="oneid.directChallenge.auaAccept"/></label>
                            </div>
                        </c:if>
                        <div class="d-flex justify-content-between align-items-center">
                            <button type="submit" class="btn btn-primary"><fmt:message key="oneid.directChallenge.submit"/></button>
                            <a class="btn btn-link" href="${pageContext.request.contextPath}/index"><fmt:message key="oneid.common.cancel"/></a>
                        </div>
                    </form>
                </c:when>
                <c:otherwise>
                    <p><fmt:message key="oneid.directChallenge.expired"/></p>
                    <a class="btn btn-secondary" href="${pageContext.request.contextPath}/index"><fmt:message key="oneid.logout.returnToLogin"/></a>
                </c:otherwise>
            </c:choose>
        </div>
    </div>
</main>
</body>
</html>
