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

    <c:if test="${not empty oneIdKeys}">
        <div class="card mb-3">
            <div class="card-header"><fmt:message key="oneid.admin.settings.keysHeading"/></div>
            <div class="card-body">
                <p class="form-text mt-0"><fmt:message key="oneid.admin.settings.keysHelp"/></p>
                <table id="oneIdKeys" class="table table-sm mb-0">
                    <thead>
                    <tr>
                        <th scope="col"><fmt:message key="oneid.admin.settings.keyUse"/></th>
                        <th scope="col"><fmt:message key="oneid.admin.settings.keyAlias"/></th>
                        <th scope="col"><fmt:message key="oneid.admin.settings.keyDaysLeft"/></th>
                    </tr>
                    </thead>
                    <tbody>
                    <c:forEach var="key" items="${oneIdKeys}">
                        <tr class="${key.daysLeft eq null or key.daysLeft lt 30 ? 'table-warning' : ''}">
                            <td><fmt:message key="${key.useLabel}"/><c:if test="${key.earlier}"> (<fmt:message key="oneid.admin.settings.keyEarlier"/>)</c:if></td>
                            <td><carlos:encode value="${key.alias}" context="html"/></td>
                            <td><c:choose>
                                <c:when test="${key.daysLeft eq null}"><fmt:message key="oneid.admin.settings.keyUnreadable"/></c:when>
                                <c:when test="${key.daysLeft lt 0}"><fmt:message key="oneid.admin.settings.keyExpired"/></c:when>
                                <c:otherwise><carlos:encode value="${key.daysLeft}" context="html"/></c:otherwise>
                            </c:choose></td>
                        </tr>
                    </c:forEach>
                    </tbody>
                </table>
            </div>
        </div>
    </c:if>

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
                    <div class="col-md-12">
                        <h2 class="h6 mt-2 mb-0"><fmt:message key="oneid.admin.settings.keyChangeHeading"/></h2>
                    </div>
                    <div class="col-md-6">
                        <label class="form-label" for="previousPublicKeyAliases"><fmt:message key="oneid.admin.settings.previousPublicKeyAliases"/></label>
                        <textarea id="previousPublicKeyAliases" name="previousPublicKeyAliases" class="form-control font-monospace" rows="2"
                                  spellcheck="false" aria-describedby="previousPublicKeyAliasesHelp"><c:forEach var="earlierAlias" items="${oneIdDraft.previousPublicKeyAliases}" varStatus="earlierStatus"><carlos:encode value="${earlierAlias}" context="html"/><c:if test="${not earlierStatus.last}">&#10;</c:if></c:forEach></textarea>
                        <div id="previousPublicKeyAliasesHelp" class="form-text"><fmt:message key="oneid.admin.settings.previousPublicKeyAliasesHelp"/></div>
                    </div>
                    <div class="col-md-6">
                        <label class="form-label" for="previousDecryptionKeyAliases"><fmt:message key="oneid.admin.settings.previousDecryptionKeyAliases"/></label>
                        <textarea id="previousDecryptionKeyAliases" name="previousDecryptionKeyAliases" class="form-control font-monospace" rows="2"
                                  spellcheck="false" aria-describedby="previousDecryptionKeyAliasesHelp"><c:forEach var="earlierAlias" items="${oneIdDraft.previousDecryptionKeyAliases}" varStatus="earlierStatus"><carlos:encode value="${earlierAlias}" context="html"/><c:if test="${not earlierStatus.last}">&#10;</c:if></c:forEach></textarea>
                        <div id="previousDecryptionKeyAliasesHelp" class="form-text"><fmt:message key="oneid.admin.settings.previousDecryptionKeyAliasesHelp"/></div>
                    </div>
                    <div class="col-md-6">
                        <label class="form-label" for="jweMode"><fmt:message key="oneid.admin.settings.jweMode"/></label>
                        <select id="jweMode" name="jweMode" class="form-select" aria-describedby="jweModeHelp">
                            <option value="NONE" ${oneIdDraft.jweMode eq 'NONE' ? 'selected' : ''}><fmt:message key="oneid.admin.settings.jweModeNone"/></option>
                            <option value="REQUIRED" ${oneIdDraft.jweMode eq 'REQUIRED' ? 'selected' : ''}><fmt:message key="oneid.admin.settings.jweModeRequired"/></option>
                        </select>
                        <div id="jweModeHelp" class="form-text"><fmt:message key="oneid.admin.settings.jweModeHelp"/></div>
                    </div>
                    <div class="col-md-6">
                        <label class="form-label" for="decryptionKeystorePath"><fmt:message key="oneid.admin.settings.decryptionKeystorePath"/></label>
                        <input id="decryptionKeystorePath" name="decryptionKeystorePath" type="text" class="form-control"
                               value="<carlos:encode value='${oneIdDraft.decryptionKeystorePath}' context='htmlAttribute'/>"/>
                    </div>
                    <div class="col-md-6">
                        <label class="form-label" for="activeDecryptionKeyAlias"><fmt:message key="oneid.admin.settings.decryptionKeyAlias"/></label>
                        <input id="activeDecryptionKeyAlias" name="activeDecryptionKeyAlias" type="text" class="form-control"
                               value="<carlos:encode value='${oneIdDraft.activeDecryptionKeyAlias}' context='htmlAttribute'/>"/>
                    </div>
                    <div class="col-md-6">
                        <label class="form-label" for="decryptionKeystorePassword"><fmt:message key="oneid.admin.settings.decryptionStoreUnlockLabel"/></label>
                        <input id="decryptionKeystorePassword" name="decryptionKeystorePassword" type="password" class="form-control"
                               placeholder="<carlos:encode value='${oneIdSecretSentinel}' context='htmlAttribute'/>"/>
                    </div>
                    <div class="col-md-12">
                        <h2 class="h6 mt-2 mb-0"><fmt:message key="oneid.admin.settings.connectionHeading"/></h2>
                    </div>
                    <div class="col-md-4">
                        <label class="form-label" for="maxIdleSeconds"><fmt:message key="oneid.admin.settings.maxIdleSeconds"/></label>
                        <input id="maxIdleSeconds" name="maxIdleSeconds" type="number" min="60" step="1" class="form-control"
                               aria-describedby="connectionLimitsHelp"
                               value="<carlos:encode value='${oneIdDraft.maxIdleSeconds}' context='htmlAttribute'/>"/>
                    </div>
                    <div class="col-md-4">
                        <label class="form-label" for="maxGrantLifetimeSeconds"><fmt:message key="oneid.admin.settings.maxGrantLifetimeSeconds"/></label>
                        <input id="maxGrantLifetimeSeconds" name="maxGrantLifetimeSeconds" type="number" min="300" step="1" class="form-control"
                               aria-describedby="connectionLimitsHelp"
                               value="<carlos:encode value='${oneIdDraft.maxGrantLifetimeSeconds}' context='htmlAttribute'/>"/>
                    </div>
                    <div class="col-md-4">
                        <label class="form-label" for="gatewayReadTimeoutSeconds"><fmt:message key="oneid.admin.settings.gatewayReadTimeoutSeconds"/></label>
                        <input id="gatewayReadTimeoutSeconds" name="gatewayReadTimeoutSeconds" type="number" min="5" max="65" step="1" class="form-control"
                               value="<carlos:encode value='${oneIdDraft.gatewayReadTimeoutSeconds}' context='htmlAttribute'/>"/>
                    </div>
                    <div id="connectionLimitsHelp" class="col-md-12 form-text"><fmt:message key="oneid.admin.settings.connectionLimitsHelp"/></div>
                    <div class="col-md-6">
                        <%-- A browser sends nothing for an empty box, so the hidden field says that the box was shown. --%>
                        <input type="hidden" name="inboundBackchannelLogoutSubmitted" value="true"/>
                        <div class="form-check">
                            <input id="inboundBackchannelLogoutEnabled" name="inboundBackchannelLogoutEnabled" value="true" type="checkbox" class="form-check-input"
                                   aria-describedby="inboundBackchannelLogoutHelp" ${oneIdDraft.inboundBackchannelLogoutEnabled ? 'checked' : ''}/>
                            <label class="form-check-label" for="inboundBackchannelLogoutEnabled"><fmt:message key="oneid.admin.settings.inboundBackchannelLogout"/></label>
                        </div>
                        <div id="inboundBackchannelLogoutHelp" class="form-text"><fmt:message key="oneid.admin.settings.inboundBackchannelLogoutHelp"/></div>
                    </div>
                    <div class="col-md-6">
                        <input type="hidden" name="authTimeTrustedSubmitted" value="true"/>
                        <div class="form-check">
                            <input id="authTimeTrusted" name="authTimeTrusted" value="true" type="checkbox" class="form-check-input"
                                   aria-describedby="authTimeTrustedHelp" ${oneIdDraft.authTimeTrusted ? 'checked' : ''}/>
                            <label class="form-check-label" for="authTimeTrusted"><fmt:message key="oneid.admin.settings.authTimeTrusted"/></label>
                        </div>
                        <div id="authTimeTrustedHelp" class="form-text"><fmt:message key="oneid.admin.settings.authTimeTrustedHelp"/></div>
                    </div>
                    <div class="col-md-6">
                        <label class="form-label" for="permittedAcrValues"><fmt:message key="oneid.admin.settings.permittedAcrValues"/></label>
                        <input id="permittedAcrValues" name="permittedAcrValues" type="text" class="form-control" spellcheck="false"
                               aria-describedby="permittedAcrValuesHelp"
                               value="<c:forEach var="permittedAcr" items="${oneIdDraft.permittedAcrValues}" varStatus="acrStatus"><carlos:encode value='${permittedAcr}' context='htmlAttribute'/><c:if test="${not acrStatus.last}"> </c:if></c:forEach>"/>
                        <div id="permittedAcrValuesHelp" class="form-text"><fmt:message key="oneid.admin.settings.permittedValuesHelp"/></div>
                    </div>
                    <div class="col-md-6">
                        <label class="form-label" for="permittedAmrValues"><fmt:message key="oneid.admin.settings.permittedAmrValues"/></label>
                        <input id="permittedAmrValues" name="permittedAmrValues" type="text" class="form-control" spellcheck="false"
                               aria-describedby="permittedAmrValuesHelp"
                               value="<c:forEach var="permittedAmr" items="${oneIdDraft.permittedAmrValues}" varStatus="amrStatus"><carlos:encode value='${permittedAmr}' context='htmlAttribute'/><c:if test="${not amrStatus.last}"> </c:if></c:forEach>"/>
                        <div id="permittedAmrValuesHelp" class="form-text"><fmt:message key="oneid.admin.settings.permittedValuesHelp"/></div>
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

        <c:if test="${not empty oneIdWithdrawableKeys}">
            <div class="card mt-3">
                <div class="card-header"><fmt:message key="oneid.admin.settings.withdrawHeading"/></div>
                <div class="card-body">
                    <p class="form-text mt-0"><fmt:message key="oneid.admin.settings.withdrawHelp"/></p>
                    <form method="post" action="${pageContext.request.contextPath}/admin/oneId/settings" class="d-flex flex-wrap align-items-center gap-3">
                        <input type="hidden" name="operation" value="withdrawKey"/>
                        <div class="d-flex align-items-center gap-2">
                            <label for="withdrawKeyAlias"><fmt:message key="oneid.admin.settings.keyAlias"/></label>
                            <select id="withdrawKeyAlias" name="withdrawKeyAlias" class="form-select form-select-sm">
                                <c:forEach var="keyAlias" items="${oneIdWithdrawableKeys}">
                                    <option value="<carlos:encode value='${keyAlias}' context='htmlAttribute'/>"><carlos:encode value="${keyAlias}" context="html"/></option>
                                </c:forEach>
                            </select>
                        </div>
                        <div class="form-check mb-0">
                            <input id="confirmWithdrawKey" name="confirmWithdrawKey" value="true" type="checkbox" class="form-check-input" required/>
                            <label class="form-check-label small" for="confirmWithdrawKey"><fmt:message key="oneid.admin.settings.confirmWithdrawKey"/></label>
                        </div>
                        <button type="submit" class="btn btn-danger btn-sm"><fmt:message key="oneid.admin.settings.withdrawKeyButton"/></button>
                    </form>
                </div>
            </div>
        </c:if>
    </c:if>
</main>
</body>
</html>
