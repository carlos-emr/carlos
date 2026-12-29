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
<%--
  SMART-on-FHIR v2.0 platform, confidential client, and OIDC signing key administration page.
  Rendered by ViewSmartClientsController with request attributes smartAdminLocale, smartClients,
  smartSigningKeys, smartConfig, and canWriteSmart. All mutations POST to CSRF-protected
  /admin/smart/* endpoints requiring _admin.smart w.
  The settings form posts smartEnabled (unchecked means disabled) and fhirBaseUrl
  (canonical HTTPS issuer, required when enabled). Disabling SMART or changing the
  active issuer invalidates pending launches and revokes existing grants.
  @since 2026-12-21
--%>
<%@ page contentType="text/html; charset=UTF-8" session="false" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%@ taglib prefix="fmt" uri="jakarta.tags.fmt" %>
<%@ taglib prefix="carlos" uri="carlos" %>
<fmt:setLocale value="${smartAdminLocale}"/>
<fmt:setBundle basename="oscarResources"/>
<!doctype html>
<html lang="${carlos:forHtmlAttribute(smartAdminLocale.language)}">
<head>
    <meta charset="utf-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <title><fmt:message key="smart.admin.clients.title"/></title>
    <link rel="stylesheet" href="<c:url value='/library/bootstrap/5.3.8/css/bootstrap.min.css'/>">
    <script src="<c:url value='/csrfguard'/>"></script>
</head>
<body class="bg-light">
<fmt:message key="smart.admin.btn.disableClient" var="confirmDisableClient"/>
<fmt:message key="smart.admin.btn.revokeClientGrants" var="confirmRevokeClientGrants"/>
<fmt:message key="smart.admin.btn.deactivateKey" var="confirmDeactivateKey"/>
<fmt:message key="smart.admin.btn.revokeProviderGrants" var="confirmRevokeProviderGrants"/>
<fmt:message key="smart.admin.btn.revokeGrants" var="confirmRevokeAllGrants"/>
<main class="container py-4">
    <h1 class="h3 mb-3"><fmt:message key="smart.admin.clients.title"/></h1>

    <c:if test="${not empty smartClientErrors}">
        <div class="alert alert-danger" role="alert"><fmt:message key="smart.admin.error.notSaved"/></div>
    </c:if>
    <c:if test="${not empty smartOutcome}">
        <div class="alert alert-success" id="smartOutcome" role="status"><fmt:message key="${smartOutcome}"><c:if test="${not empty smartOutcomeCount}"><fmt:param value="${smartOutcomeCount}"/></c:if></fmt:message></div>
    </c:if>

    <table class="table table-sm table-striped mb-4">
        <thead>
        <tr>
            <th scope="col"><fmt:message key="smart.admin.col.clientId"/></th>
            <th scope="col"><fmt:message key="smart.admin.col.displayName"/></th>
            <th scope="col"><fmt:message key="smart.admin.col.authMethod"/></th>
            <th scope="col"><fmt:message key="smart.admin.col.scopes"/></th>
            <th scope="col"><fmt:message key="smart.admin.col.state"/></th>
            <c:if test="${canWriteSmart}"><th scope="col"><fmt:message key="smart.admin.col.action"/></th></c:if>
        </tr>
        </thead>
        <tbody>
        <c:forEach items="${smartClients}" var="client">
            <tr>
                <td><carlos:encode value="${client.clientId}"/></td>
                <td><carlos:encode value="${client.displayName}"/></td>
                <td><carlos:encode value="${client.authMethod}"/></td>
                <td><carlos:encode value="${client.allowedScopes}"/></td>
                <td><fmt:message key="${client.enabled ? 'smart.admin.client.on' : 'smart.admin.client.off'}"/></td>
                <c:if test="${canWriteSmart}">
                    <td>
                        <fmt:message key="smart.admin.confirm.switchOff" var="confirmSwitchOff">
                            <fmt:param value="${client.displayName}"/>
                        </fmt:message>
                        <form method="post" action="<c:url value='/admin/smart/setClientEnabled'/>"<c:if test="${client.enabled}"> data-confirm-action="revoke" data-confirm-message="${carlos:forHtmlAttribute(confirmSwitchOff)}"</c:if>>
                            <input type="hidden" name="clientId" value="${carlos:forHtmlAttribute(client.clientId)}">
                            <input type="hidden" name="enabled" value="${not client.enabled}">
                            <button type="submit" class="btn btn-sm ${client.enabled ? 'btn-outline-danger' : 'btn-outline-primary'}"><fmt:message key="${client.enabled ? 'smart.admin.btn.switchOff' : 'smart.admin.btn.switchOn'}"/></button>
                        </form>
                        <fmt:message key="smart.admin.confirm.revokeClient" var="confirmRevokeClient">
                            <fmt:param value="${client.displayName}"/>
                        </fmt:message>
                        <form method="post" action="<c:url value='/admin/smart/revokeGrants'/>" class="mt-1" data-confirm-action="revoke" data-confirm-message="${carlos:forHtmlAttribute(confirmRevokeClient)}">
                            <input type="hidden" name="scope" value="client">
                            <input type="hidden" name="targetClientId" value="${carlos:forHtmlAttribute(client.clientId)}">
                            <button type="submit" class="btn btn-sm btn-outline-danger"><fmt:message key="smart.admin.btn.revokeClient"/></button>
                        </form>
                    </td>
                </c:if>
            </tr>
        </c:forEach>
        </tbody>
    </table>

    <h2 class="h5"><fmt:message key="smart.admin.key.title"/></h2>
    <c:choose>
        <c:when test="${empty smartSigningKeys}">
            <p id="smartNoSigningKey" class="alert alert-warning"><fmt:message key="smart.admin.key.none"/></p>
        </c:when>
        <c:otherwise>
            <table id="smartSigningKeys" class="table table-sm table-striped mb-4">
                <thead>
                <tr>
                    <th scope="col"><fmt:message key="smart.admin.key.kid"/></th>
                    <th scope="col"><fmt:message key="smart.admin.key.algorithm"/></th>
                    <th scope="col"><fmt:message key="smart.admin.key.created"/></th>
                    <th scope="col"><fmt:message key="smart.admin.col.state"/></th>
                    <c:if test="${canWriteSmart}"><th scope="col"><fmt:message key="smart.admin.col.action"/></th></c:if>
                </tr>
                </thead>
                <tbody>
                <c:forEach items="${smartSigningKeys}" var="signingKey">
                    <tr>
                        <td><carlos:encode value="${signingKey.kid}"/></td>
                        <td><carlos:encode value="${signingKey.algorithm}"/></td>
                        <td><carlos:encode value="${signingKey.created}"/></td>
                        <td>
                            <c:choose>
                                <c:when test="${empty signingKey.until}"><fmt:message key="smart.admin.key.inUse"/></c:when>
                                <c:otherwise><fmt:message key="smart.admin.key.replaced"><fmt:param value="${signingKey.until}"/></fmt:message></c:otherwise>
                            </c:choose>
                        </td>
                        <c:if test="${canWriteSmart}">
                            <td>
                                <fmt:message key="smart.admin.confirm.withdrawKey" var="confirmWithdraw"/>
                                <form method="post" action="<c:url value='/admin/smart/withdrawKey'/>" data-confirm-action="revoke" data-confirm-message="${carlos:forHtmlAttribute(confirmWithdraw)}">
                                    <input type="hidden" name="kid" value="${carlos:forHtmlAttribute(signingKey.kid)}">
                                    <button type="submit" class="btn btn-sm btn-outline-danger"><fmt:message key="smart.admin.btn.withdrawKey"/></button>
                                </form>
                            </td>
                        </c:if>
                    </tr>
                </c:forEach>
                </tbody>
            </table>
        </c:otherwise>
    </c:choose>

    <c:if test="${canWriteSmart}">
        <form method="post" action="<c:url value='/admin/smart/saveConfig'/>" class="card card-body mb-4">
            <fieldset <c:if test="${not canWriteSmart}">disabled</c:if>>
                <div class="form-check mb-2">
                    <input class="form-check-input" type="checkbox" id="smartEnabled" name="smartEnabled" value="true"
                           <c:if test="${smartConfig.smartEnabled}">checked</c:if>>
                    <label class="form-check-label" for="smartEnabled"><fmt:message key="ereferral.admin.flag.smartEnabled"/></label>
                </div>
                <label for="fhirBaseUrl" class="form-label"><fmt:message key="smart.admin.label.fhirBaseUrl"/></label>
                <input type="url" class="form-control mb-3" id="fhirBaseUrl" name="fhirBaseUrl" maxlength="512"
                       placeholder="https://emr.example.ca/carlos/fhir/r4" value="${carlos:forHtmlAttribute(smartConfig.fhirBaseUrl)}">
                <c:if test="${canWriteSmart}">
                    <button type="submit" class="btn btn-primary"><fmt:message key="global.btnSave"/></button>
                </c:if>
            </fieldset>
        </form>
    </c:if>

    <c:if test="${canWriteSmart}">
        <form method="post" action="<c:url value='/admin/smart/saveClient'/>" class="card card-body mb-4">
            <input type="hidden" name="actionMode" value="save">
            <h2 class="h5"><fmt:message key="smart.admin.register.title"/></h2>
            <p id="smartChangeNotice" class="form-text"><fmt:message key="smart.admin.register.changeNotice"/></p>
            <p id="smartLaunchNote" class="form-text"><fmt:message key="smart.admin.register.launchNote"/></p>
            <div class="mb-2">
                <label for="clientId" class="form-label"><fmt:message key="smart.admin.col.clientId"/></label>
                <input type="text" class="form-control${empty smartClientErrors.clientId ? '' : ' is-invalid'}" id="clientId" name="clientId" value="${carlos:forHtmlAttribute(smartClientEntries.clientId)}" required aria-invalid="${not empty smartClientErrors.clientId}" aria-describedby="clientIdError">
                <c:if test="${not empty smartClientErrors.clientId}">
                    <div class="invalid-feedback d-block" id="clientIdError"><fmt:message key="${smartClientErrors.clientId}"/></div>
                </c:if>
            </div>
            <div class="mb-2">
                <label for="displayName" class="form-label"><fmt:message key="smart.admin.col.displayName"/></label>
                <input type="text" class="form-control${empty smartClientErrors.displayName ? '' : ' is-invalid'}" id="displayName" name="displayName" value="${carlos:forHtmlAttribute(smartClientEntries.displayName)}" required aria-invalid="${not empty smartClientErrors.displayName}" aria-describedby="displayNameError">
                <c:if test="${not empty smartClientErrors.displayName}">
                    <div class="invalid-feedback d-block" id="displayNameError"><fmt:message key="${smartClientErrors.displayName}"/></div>
                </c:if>
            </div>
            <div class="mb-2">
                <label for="authMethod" class="form-label"><fmt:message key="smart.admin.col.authMethod"/></label>
                <select class="form-select${empty smartClientErrors.authMethod ? '' : ' is-invalid'}" id="authMethod" name="authMethod" aria-invalid="${not empty smartClientErrors.authMethod}" aria-describedby="authMethodError">
                    <option value="private_key_jwt">private_key_jwt</option>
                    <option value="client_secret_basic" ${smartClientEntries.authMethod eq 'client_secret_basic' ? 'selected' : ''}>client_secret_basic</option>
                </select>
                <c:if test="${not empty smartClientErrors.authMethod}">
                    <div class="invalid-feedback d-block" id="authMethodError"><fmt:message key="${smartClientErrors.authMethod}"/></div>
                </c:if>
            </div>
            <div class="mb-2">
                <label for="clientSecret" class="form-label"><fmt:message key="smart.admin.label.clientSecret"/></label>
                <input type="password" class="form-control${empty smartClientErrors.clientSecret ? '' : ' is-invalid'}" id="clientSecret" name="clientSecret" minlength="16" autocomplete="new-password" aria-invalid="${not empty smartClientErrors.clientSecret}" aria-describedby="clientSecretError">
                <c:if test="${not empty smartClientErrors.clientSecret}">
                    <div class="invalid-feedback d-block" id="clientSecretError"><fmt:message key="${smartClientErrors.clientSecret}"/></div>
                </c:if>
            </div>
            <div class="mb-2">
                <label for="jwksUri" class="form-label"><fmt:message key="smart.admin.label.jwksUri"/></label>
                <input type="url" class="form-control${empty smartClientErrors.jwksUri ? '' : ' is-invalid'}" id="jwksUri" name="jwksUri" value="${carlos:forHtmlAttribute(smartClientEntries.jwksUri)}" aria-invalid="${not empty smartClientErrors.jwksUri}" aria-describedby="jwksUriError">
                <c:if test="${not empty smartClientErrors.jwksUri}">
                    <div class="invalid-feedback d-block" id="jwksUriError"><fmt:message key="${smartClientErrors.jwksUri}"/></div>
                </c:if>
            </div>
            <div class="mb-2">
                <label for="jwksJson" class="form-label"><fmt:message key="smart.admin.label.jwksJson"/></label>
                <textarea class="form-control${empty smartClientErrors.jwksJson ? '' : ' is-invalid'}" id="jwksJson" name="jwksJson" rows="3" aria-invalid="${not empty smartClientErrors.jwksJson}" aria-describedby="jwksJsonError"></textarea>
                <c:if test="${not empty smartClientErrors.jwksJson}">
                    <div class="invalid-feedback d-block" id="jwksJsonError"><fmt:message key="${smartClientErrors.jwksJson}"/></div>
                </c:if>
            </div>
            <div class="mb-2">
                <label for="redirectUris" class="form-label"><fmt:message key="smart.admin.label.redirectUris"/></label>
                <textarea class="form-control${empty smartClientErrors.redirectUris ? '' : ' is-invalid'}" id="redirectUris" name="redirectUris" rows="2" required aria-invalid="${not empty smartClientErrors.redirectUris}" aria-describedby="redirectUrisError"><carlos:encode value="${smartClientEntries.redirectUris}"/></textarea>
                <c:if test="${not empty smartClientErrors.redirectUris}">
                    <div class="invalid-feedback d-block" id="redirectUrisError"><fmt:message key="${smartClientErrors.redirectUris}"/></div>
                </c:if>
            </div>
            <div class="mb-3">
                <label for="allowedScopes" class="form-label"><fmt:message key="smart.admin.col.scopes"/></label>
                <input type="text" class="form-control${empty smartClientErrors.allowedScopes ? '' : ' is-invalid'}" id="allowedScopes" name="allowedScopes" value="${carlos:forHtmlAttribute(smartClientEntries.allowedScopes)}" required aria-invalid="${not empty smartClientErrors.allowedScopes}" aria-describedby="allowedScopesError">
                <c:if test="${not empty smartClientErrors.allowedScopes}">
                    <div class="invalid-feedback d-block" id="allowedScopesError"><fmt:message key="${smartClientErrors.allowedScopes}"/></div>
                </c:if>
            </div>
            <button type="submit" class="btn btn-primary"><fmt:message key="smart.admin.btn.saveClient"/></button>
        </form>

        <div class="d-flex flex-wrap align-items-end gap-3">
            <form method="post" action="<c:url value='/admin/smart/rotateKey'/>">
                <input type="hidden" name="actionMode" value="rotate">
                <label for="keyAlgorithm" class="form-label"><fmt:message key="smart.admin.label.keyAlgorithm"/></label>
                <select id="keyAlgorithm" name="algorithm" class="form-select mb-2">
                    <option value="RS256"><fmt:message key="smart.admin.option.rs256"/></option>
                    <option value="RS384">RS384</option>
                    <option value="ES384">ES384</option>
                </select>
                <button type="submit" class="btn btn-outline-secondary"><fmt:message key="${empty smartSigningKeys ? 'smart.admin.btn.createKey' : 'smart.admin.btn.rotateKey'}"/></button>
            </form>
            <form method="post" action="<c:url value='/admin/smart/revokeGrants'/>" class="d-flex align-items-end gap-2" data-confirm-action="revoke" data-confirm-message="${carlos:forHtmlAttribute(confirmRevokeProviderGrants)}?">
                <input type="hidden" name="scope" value="provider">
                <div>
                    <label for="targetProviderNo" class="form-label mb-1"><fmt:message key="smart.admin.label.targetProviderNo"/></label>
                    <input type="text" class="form-control form-control-sm" id="targetProviderNo" name="targetProviderNo" maxlength="16" pattern=".*\S.*" required>
                </div>
                <button type="submit" class="btn btn-outline-warning"><fmt:message key="smart.admin.btn.revokeProviderGrants"/></button>
            </form>
            <fmt:message key="smart.admin.confirm.revokeGrants" var="confirmOneId"/>
            <form method="post" action="<c:url value='/admin/smart/revokeGrants'/>" data-confirm-action="revoke" data-confirm-message="${carlos:forHtmlAttribute(confirmOneId)}">
                <input type="hidden" name="scope" value="oneId">
                <button type="submit" class="btn btn-outline-warning"><fmt:message key="smart.admin.btn.revokeOneId"/></button>
            </form>
            <form method="post" action="<c:url value='/admin/smart/revokeGrants'/>" data-confirm-action="revoke" data-confirm-message="${carlos:forHtmlAttribute(confirmRevokeAllGrants)}?">
                <input type="hidden" name="scope" value="all">
                <button type="submit" class="btn btn-outline-danger"><fmt:message key="smart.admin.btn.revokeGrants"/></button>
            </form>
        </div>
    </c:if>
</main>
<script src="<c:url value='/js/integration/ereferral-ui.js'/>"></script>
</body>
</html>
