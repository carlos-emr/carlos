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

    Ontario ONE ID & ONE Access Provider Gateway Admin Settings Page
    @since 2026-12-05
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="jakarta.tags.functions" prefix="fn" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<!DOCTYPE html>
<html lang="${pageContext.request.locale.language}">
<head>
    <meta charset="UTF-8"/>
    <meta name="viewport" content="width=device-width, initial-scale=1"/>
    <title><fmt:message key="oneid.admin.settings.title"/></title>
    <link rel="stylesheet" href="${pageContext.request.contextPath}/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
</head>
<body class="bg-light">
<main class="container py-4">
    <h1 class="h4 mb-3"><fmt:message key="oneid.admin.settings.heading"/></h1>

    <c:if test="${oneIdActionSuccess eq true}">
        <div class="alert alert-success" role="status">
            <fmt:message key="oneid.admin.settings.savedSuccess"/>
            <c:if test="${not empty oneIdSupportRef}">
                (<code><carlos:encode value="${oneIdSupportRef}" context="html"/></code>)
            </c:if>
        </div>
    </c:if>
    <c:if test="${not empty oneIdErrors}">
        <%-- After a successful save this list says what is still to be done. --%>
        <div class="alert ${oneIdActionSuccess eq true ? 'alert-warning' : 'alert-danger'}" role="alert">
            <ul class="mb-0">
                <c:forEach var="err" items="${oneIdErrors}">
                    <li><c:choose>
                        <c:when test="${fn:startsWith(err, 'oneid.admin.settings.')}"><fmt:message key="${err}"/></c:when>
                        <c:otherwise><carlos:encode value="${err}" context="html"/></c:otherwise>
                    </c:choose></li>
                </c:forEach>
            </ul>
        </div>
    </c:if>

    <div class="card mb-3">
        <div class="card-header"><fmt:message key="oneid.admin.settings.statusHeading"/></div>
        <div class="card-body">
            <p class="mb-1">
                <strong><fmt:message key="oneid.admin.settings.profileStatusLabel"/>:</strong>
                <span class="badge bg-info text-dark"><carlos:encode value="${oneIdConfig.profileStatus}" context="html"/></span>
                &nbsp;|&nbsp;
                <strong><fmt:message key="oneid.admin.settings.generationLabel"/>:</strong>
                <carlos:encode value="${oneIdConfig.profileGeneration}" context="html"/>
            </p>
        </div>
    </div>

    <div class="card mb-3">
        <div class="card-header"><fmt:message key="oneid.admin.settings.draftHeading"/></div>
        <div class="card-body">
            <form method="post" action="${pageContext.request.contextPath}/admin/oneId/settings" autocomplete="off">
                <input type="hidden" name="operation" value="saveDraft"/>
                <input type="hidden" name="configVersion" value="<carlos:encode value='${oneIdConfig.configVersion}' context='htmlAttribute'/>"/>
                <div class="row g-3">
                    <div class="col-md-4">
                        <label class="form-label" for="environment"><fmt:message key="oneid.admin.settings.environment"/></label>
                        <select id="environment" name="environment" class="form-select">
                            <option value="PST" ${oneIdDraft.environment eq 'PST' ? 'selected' : ''}>PST</option>
                            <option value="PROD" ${oneIdDraft.environment eq 'PROD' ? 'selected' : ''}>PROD</option>
                        </select>
                    </div>
                    <div class="col-md-8">
                        <label class="form-label" for="clientId"><fmt:message key="oneid.admin.settings.clientId"/></label>
                        <input id="clientId" name="clientId" type="text" class="form-control"
                               value="<carlos:encode value='${oneIdDraft.clientId}' context='htmlAttribute'/>"/>
                    </div>
                    <div class="col-md-12">
                        <label class="form-label" for="issuer"><fmt:message key="oneid.admin.settings.issuer"/></label>
                        <input id="issuer" name="issuer" type="url" class="form-control" aria-describedby="issuerHelp"
                               value="<carlos:encode value='${oneIdDraft.issuer}' context='htmlAttribute'/>"/>
                        <div id="issuerHelp" class="form-text"><fmt:message key="oneid.admin.settings.issuerHelp"/></div>
                    </div>
                    <div class="col-md-6">
                        <label class="form-label" for="callbackUri"><fmt:message key="oneid.admin.settings.callbackUri"/></label>
                        <input id="callbackUri" name="callbackUri" type="url" class="form-control"
                               value="<carlos:encode value='${oneIdDraft.callbackUri}' context='htmlAttribute'/>"/>
                    </div>
                    <div class="col-md-6">
                        <label class="form-label" for="postLogoutRedirectUri"><fmt:message key="oneid.admin.settings.postLogoutUri"/></label>
                        <input id="postLogoutRedirectUri" name="postLogoutRedirectUri" type="url" class="form-control"
                               value="<carlos:encode value='${oneIdDraft.postLogoutRedirectUri}' context='htmlAttribute'/>"/>
                    </div>
                    <div class="col-md-6">
                        <label class="form-label" for="signingKeystorePath"><fmt:message key="oneid.admin.settings.signingKeystorePath"/></label>
                        <input id="signingKeystorePath" name="signingKeystorePath" type="text" class="form-control"
                               value="<carlos:encode value='${oneIdDraft.signingKeystorePath}' context='htmlAttribute'/>"/>
                    </div>
                    <div class="col-md-6">
                        <label class="form-label" for="activeSigningKeyAlias"><fmt:message key="oneid.admin.settings.signingKeyAlias"/></label>
                        <input id="activeSigningKeyAlias" name="activeSigningKeyAlias" type="text" class="form-control"
                               value="<carlos:encode value='${oneIdDraft.activeSigningKeyAlias}' context='htmlAttribute'/>"/>
                    </div>
                    <div class="col-md-6">
                        <label class="form-label" for="signingKeystorePassword"><fmt:message key="oneid.admin.settings.signingStoreUnlockLabel"/></label>
                        <input id="signingKeystorePassword" name="signingKeystorePassword" type="password" class="form-control"
                               placeholder="<carlos:encode value='${oneIdSecretSentinel}' context='htmlAttribute'/>"/>
                    </div>
                    <div class="col-md-6">
                        <label class="form-label" for="gatewayClientId"><fmt:message key="oneid.admin.settings.gatewayClientId"/></label>
                        <input id="gatewayClientId" name="gatewayClientId" type="text" class="form-control"
                               value="<carlos:encode value='${oneIdDraft.gatewayClientId}' context='htmlAttribute'/>"/>
                    </div>
                    <div class="col-md-6">
                        <label class="form-label" for="gatewayClientSecret"><fmt:message key="oneid.admin.settings.gatewayClientCredential"/></label>
                        <input id="gatewayClientSecret" name="gatewayClientSecret" type="password" class="form-control"
                               aria-describedby="gatewayClientSecretHelp"
                               placeholder="<c:if test="${oneIdGatewayClientSecretStored}"><carlos:encode value='${oneIdSecretSentinel}' context='htmlAttribute'/></c:if>"/>
                        <div id="gatewayClientSecretHelp" class="form-text"><fmt:message key="oneid.admin.settings.gatewayClientCredentialHelp"/></div>
                        <c:if test="${oneIdGatewayClientSecretStored}">
                            <div class="form-check mt-1">
                                <input id="removeGatewayClientSecret" name="removeGatewayClientSecret" value="true" type="checkbox" class="form-check-input"/>
                                <label class="form-check-label" for="removeGatewayClientSecret"><fmt:message key="oneid.admin.settings.removeGatewayClientCredential"/></label>
                            </div>
                        </c:if>
                    </div>
                    <div class="col-md-6">
                        <label class="form-label" for="gatewayMtlsKeystorePath"><fmt:message key="oneid.admin.settings.gatewayMtlsKeystore"/></label>
                        <input id="gatewayMtlsKeystorePath" name="gatewayMtlsKeystorePath" type="text" class="form-control"
                               value="<carlos:encode value='${oneIdDraft.gatewayMtlsKeystorePath}' context='htmlAttribute'/>"/>
                    </div>
                    <%-- The gateway cannot be switched on without the four fields below: the key
                         alias and passphrase for its mTLS keystore, its origin, and the scopes
                         registered for it. A field left blank keeps its saved value. --%>
                    <div class="col-md-6">
                        <label class="form-label" for="gatewayMtlsKeyAlias"><fmt:message key="oneid.admin.settings.gatewayMtlsKeyAlias"/></label>
                        <input id="gatewayMtlsKeyAlias" name="gatewayMtlsKeyAlias" type="text" class="form-control"
                               value="<carlos:encode value='${oneIdDraft.gatewayMtlsKeyAlias}' context='htmlAttribute'/>"/>
                    </div>
                    <div class="col-md-6">
                        <label class="form-label" for="gatewayMtlsKeystorePassword"><fmt:message key="oneid.admin.settings.gatewayMtlsStoreUnlockLabel"/></label>
                        <input id="gatewayMtlsKeystorePassword" name="gatewayMtlsKeystorePassword" type="password" class="form-control"
                               placeholder="<carlos:encode value='${oneIdSecretSentinel}' context='htmlAttribute'/>"/>
                    </div>
                    <div class="col-md-6">
                        <label class="form-label" for="gatewayBaseOrigin"><fmt:message key="oneid.admin.settings.gatewayBaseOrigin"/></label>
                        <input id="gatewayBaseOrigin" name="gatewayBaseOrigin" type="url" class="form-control"
                               value="<carlos:encode value='${oneIdDraft.gatewayBaseOrigin}' context='htmlAttribute'/>"/>
                    </div>
                    <div class="col-md-12">
                        <label class="form-label" for="registeredGatewayScopes"><fmt:message key="oneid.admin.settings.gatewayScopes"/></label>
                        <input id="registeredGatewayScopes" name="registeredGatewayScopes" type="text" class="form-control"
                               aria-describedby="registeredGatewayScopesHelp"
                               value="<c:forEach var="gatewayScope" items="${oneIdDraft.approvedGatewayScopes}" varStatus="scopeStatus"><carlos:encode value='${gatewayScope}' context='htmlAttribute'/><c:if test="${not scopeStatus.last}"> </c:if></c:forEach>"/>
                        <div id="registeredGatewayScopesHelp" class="form-text"><fmt:message key="oneid.admin.settings.gatewayScopesHelp"/></div>
                    </div>
                    <div class="col-md-6">
                        <label class="form-label" for="approvedResourceProfiles"><fmt:message key="oneid.admin.settings.resourceProfiles"/></label>
                        <%-- No white space may sit between the tag and its content: a textarea keeps it. --%>
                        <textarea id="approvedResourceProfiles" name="approvedResourceProfiles" class="form-control font-monospace" rows="3"
                                  spellcheck="false" aria-describedby="approvedResourceProfilesHelp"><c:forEach var="resourceProfile" items="${oneIdDraft.approvedResourceProfiles}" varStatus="profileStatus"><carlos:encode value="${resourceProfile}" context="html"/><c:if test="${not profileStatus.last}">&#10;</c:if></c:forEach></textarea>
                        <div id="approvedResourceProfilesHelp" class="form-text"><fmt:message key="oneid.admin.settings.resourceProfilesHelp"/></div>
                    </div>
                    <div class="col-md-6">
                        <label class="form-label" for="gatewaySubscribedProductVersions"><fmt:message key="oneid.admin.settings.subscribedProducts"/></label>
                        <textarea id="gatewaySubscribedProductVersions" name="gatewaySubscribedProductVersions" class="form-control font-monospace" rows="3"
                                  spellcheck="false" aria-describedby="gatewaySubscribedProductVersionsHelp"><c:forEach var="product" items="${oneIdDraft.gatewaySubscribedProductVersions}" varStatus="productStatus"><carlos:encode value="${product.key}" context="html"/>=<carlos:encode value="${product.value}" context="html"/><c:if test="${not productStatus.last}">&#10;</c:if></c:forEach></textarea>
                        <div id="gatewaySubscribedProductVersionsHelp" class="form-text"><fmt:message key="oneid.admin.settings.subscribedProductsHelp"/></div>
                    </div>
                </div>
                <c:if test="${not empty oneIdDraft.provisionalFields}">
                    <div class="alert alert-warning mt-3 mb-2 py-2 small" role="status">
                        <strong><fmt:message key="oneid.admin.settings.provisionalNotice"/>:</strong>
                        <c:forEach var="pf" items="${oneIdDraft.provisionalFields}" varStatus="pfStatus">
                            <code><carlos:encode value="${pf}" context="html"/></code><c:if test="${not pfStatus.last}">, </c:if>
                        </c:forEach>
                    </div>
                    <div class="form-check mt-2">
                        <input id="confirmOnboardingFields" name="confirmOnboardingFields" value="true" type="checkbox" class="form-check-input"/>
                        <label class="form-check-label" for="confirmOnboardingFields">
                            <fmt:message key="oneid.admin.settings.confirmOnboardingFields"/>
                        </label>
                    </div>
                </c:if>
                <c:if test="${oneIdCanWrite}">
                    <div class="mt-3">
                        <button type="submit" class="btn btn-primary btn-sm"><fmt:message key="oneid.admin.settings.saveDraftButton"/></button>
                    </div>
                </c:if>
            </form>
        </div>
    </div>

    <c:if test="${oneIdCanWrite}">
        <div class="d-flex flex-wrap align-items-center gap-3 mb-3">
            <form method="post" action="${pageContext.request.contextPath}/admin/oneId/settings" class="d-flex align-items-center gap-2">
                <input type="hidden" name="operation" value="validate"/>
                <div class="form-check mb-0">
                    <input id="validateGateway" name="validateGateway" value="true" type="checkbox" class="form-check-input"/>
                    <label class="form-check-label small" for="validateGateway">
                        <fmt:message key="oneid.admin.settings.validateGateway"/>
                    </label>
                </div>
                <button type="submit" class="btn btn-outline-primary btn-sm"><fmt:message key="oneid.admin.settings.validateButton"/></button>
            </form>
            <form method="post" action="${pageContext.request.contextPath}/admin/oneId/settings" class="d-flex align-items-center gap-2">
                <input type="hidden" name="operation" value="activate"/>
                <div class="form-check mb-0">
                    <input id="confirmIssuerMigration" name="confirmIssuerMigration" value="true" type="checkbox" class="form-check-input"/>
                    <label class="form-check-label small" for="confirmIssuerMigration">
                        <fmt:message key="oneid.admin.settings.confirmIssuerMigration"/>
                    </label>
                </div>
                <button type="submit" class="btn btn-success btn-sm"><fmt:message key="oneid.admin.settings.activateButton"/></button>
            </form>
        </div>

        <div class="card">
            <div class="card-header"><fmt:message key="oneid.admin.settings.modesHeading"/></div>
            <div class="card-body">
                <form method="post" action="${pageContext.request.contextPath}/admin/oneId/settings">
                    <input type="hidden" name="operation" value="updateModes"/>
                    <div class="form-check mb-2">
                        <input id="directLoginEnabled" name="directLoginEnabled" value="true" type="checkbox" class="form-check-input"
                               ${oneIdConfig.directLoginEnabled ? 'checked' : ''}/>
                        <label class="form-check-label" for="directLoginEnabled"><fmt:message key="oneid.admin.settings.enableDirectLogin"/></label>
                    </div>
                    <div class="form-check mb-2">
                        <input id="stepUpEnabled" name="stepUpEnabled" value="true" type="checkbox" class="form-check-input"
                               ${oneIdConfig.stepUpEnabled ? 'checked' : ''}/>
                        <label class="form-check-label" for="stepUpEnabled"><fmt:message key="oneid.admin.settings.enableStepUp"/></label>
                    </div>
                    <div class="form-check mb-3">
                        <input id="gatewayEnabled" name="gatewayEnabled" value="true" type="checkbox" class="form-check-input"
                               ${oneIdConfig.gatewayEnabled ? 'checked' : ''}/>
                        <label class="form-check-label" for="gatewayEnabled"><fmt:message key="oneid.admin.settings.enableGateway"/></label>
                    </div>
                    <button type="submit" class="btn btn-warning btn-sm"><fmt:message key="oneid.admin.settings.updateModesButton"/></button>
                </form>
            </div>
        </div>
    </c:if>
</main>
</body>
</html>
