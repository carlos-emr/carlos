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
  Rendered by ViewSmartClients2Action with request attributes smartAdminLocale, smartClients,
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

    <table class="table table-sm table-striped mb-4">
        <thead>
        <tr>
            <th scope="col"><fmt:message key="smart.admin.col.clientId"/></th>
            <th scope="col"><fmt:message key="smart.admin.col.displayName"/></th>
            <th scope="col"><fmt:message key="smart.admin.col.authMethod"/></th>
            <th scope="col"><fmt:message key="smart.admin.col.scopes"/></th>
            <th scope="col"><fmt:message key="smart.admin.col.status"/></th>
            <c:if test="${canWriteSmart}">
                <th scope="col"><fmt:message key="smart.admin.col.actions"/></th>
            </c:if>
        </tr>
        </thead>
        <tbody>
        <c:forEach items="${smartClients}" var="client">
            <tr>
                <td><carlos:encode value="${client.clientId}"/></td>
                <td><carlos:encode value="${client.displayName}"/></td>
                <td><carlos:encode value="${client.authMethod}"/></td>
                <td><carlos:encode value="${client.allowedScopes}"/></td>
                <td>
                    <c:choose>
                        <c:when test="${client.enabled}">
                            <span class="badge text-bg-success"><fmt:message key="smart.admin.status.enabled"/></span>
                        </c:when>
                        <c:otherwise>
                            <span class="badge text-bg-secondary"><fmt:message key="smart.admin.status.disabled"/></span>
                        </c:otherwise>
                    </c:choose>
                </td>
                <c:if test="${canWriteSmart}">
                    <td class="d-flex flex-wrap gap-1">
                        <form method="post" action="<c:url value='/admin/smart/saveClient'/>"<c:if test="${client.enabled}"> data-confirm-action="revoke" data-confirm-message="${carlos:forHtmlAttribute(confirmDisableClient)}?"</c:if>>
                            <input type="hidden" name="actionMode" value="toggle">
                            <input type="hidden" name="clientId" value="${carlos:forHtmlAttribute(client.clientId)}">
                            <input type="hidden" name="enabled" value="${client.enabled ? 'false' : 'true'}">
                            <button type="submit" class="btn btn-sm ${client.enabled ? 'btn-outline-warning' : 'btn-outline-success'}">
                                <c:choose>
                                    <c:when test="${client.enabled}"><fmt:message key="smart.admin.btn.disableClient"/></c:when>
                                    <c:otherwise><fmt:message key="smart.admin.btn.enableClient"/></c:otherwise>
                                </c:choose>
                            </button>
                        </form>
                        <form method="post" action="<c:url value='/admin/smart/revokeGrants'/>" data-confirm-action="revoke" data-confirm-message="${carlos:forHtmlAttribute(confirmRevokeClientGrants)}?">
                            <input type="hidden" name="scope" value="client">
                            <input type="hidden" name="targetClientId" value="${carlos:forHtmlAttribute(client.clientId)}">
                            <button type="submit" class="btn btn-sm btn-outline-danger"><fmt:message key="smart.admin.btn.revokeClientGrants"/></button>
                        </form>
                    </td>
                </c:if>
            </tr>
        </c:forEach>
        </tbody>
    </table>

    <h2 class="h5 mb-2"><fmt:message key="smart.admin.keys.title"/></h2>
    <table class="table table-sm table-striped mb-4">
        <thead>
        <tr>
            <th scope="col"><fmt:message key="smart.admin.col.kid"/></th>
            <th scope="col"><fmt:message key="smart.admin.col.algorithm"/></th>
            <th scope="col"><fmt:message key="smart.admin.col.keyState"/></th>
            <c:if test="${canWriteSmart}">
                <th scope="col"><fmt:message key="smart.admin.col.actions"/></th>
            </c:if>
        </tr>
        </thead>
        <tbody>
        <c:forEach items="${smartSigningKeys}" var="signingKey">
            <tr>
                <td><code><carlos:encode value="${signingKey.kid}"/></code></td>
                <td><carlos:encode value="${signingKey.algorithm}"/></td>
                <td>
                    <c:choose>
                        <c:when test="${empty signingKey.retiredAt}">
                            <span class="badge text-bg-success"><fmt:message key="smart.admin.keyState.active"/></span>
                        </c:when>
                        <c:otherwise>
                            <span class="badge text-bg-warning"><fmt:message key="smart.admin.keyState.retiring"/></span>
                        </c:otherwise>
                    </c:choose>
                </td>
                <c:if test="${canWriteSmart}">
                    <td>
                        <form method="post" action="<c:url value='/admin/smart/rotateKey'/>" data-confirm-action="revoke" data-confirm-message="${carlos:forHtmlAttribute(confirmDeactivateKey)}?">
                            <input type="hidden" name="actionMode" value="deactivate">
                            <input type="hidden" name="deactivateKid" value="${carlos:forHtmlAttribute(signingKey.kid)}">
                            <button type="submit" class="btn btn-sm btn-outline-danger"><fmt:message key="smart.admin.btn.deactivateKey"/></button>
                        </form>
                    </td>
                </c:if>
            </tr>
        </c:forEach>
        </tbody>
    </table>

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

    <c:if test="${canWriteSmart}">
        <form method="post" action="<c:url value='/admin/smart/saveClient'/>" class="card card-body mb-4">
            <input type="hidden" name="actionMode" value="save">
            <h2 class="h5"><fmt:message key="smart.admin.register.title"/></h2>
            <div class="mb-2">
                <label for="clientId" class="form-label"><fmt:message key="smart.admin.col.clientId"/></label>
                <input type="text" class="form-control" id="clientId" name="clientId" required>
            </div>
            <div class="mb-2">
                <label for="displayName" class="form-label"><fmt:message key="smart.admin.col.displayName"/></label>
                <input type="text" class="form-control" id="displayName" name="displayName" required>
            </div>
            <div class="mb-2">
                <label for="authMethod" class="form-label"><fmt:message key="smart.admin.col.authMethod"/></label>
                <select class="form-select" id="authMethod" name="authMethod">
                    <option value="private_key_jwt">private_key_jwt</option>
                    <option value="client_secret_basic">client_secret_basic</option>
                </select>
            </div>
            <div class="mb-2">
                <label for="clientSecret" class="form-label"><fmt:message key="smart.admin.label.clientSecret"/></label>
                <input type="password" class="form-control" id="clientSecret" name="clientSecret" autocomplete="new-password">
            </div>
            <div class="mb-2">
                <label for="jwksUri" class="form-label"><fmt:message key="smart.admin.label.jwksUri"/></label>
                <input type="url" class="form-control" id="jwksUri" name="jwksUri">
            </div>
            <div class="mb-2">
                <label for="jwksJson" class="form-label"><fmt:message key="smart.admin.label.jwksJson"/></label>
                <textarea class="form-control" id="jwksJson" name="jwksJson" rows="3"></textarea>
            </div>
            <div class="mb-2">
                <label for="redirectUris" class="form-label"><fmt:message key="smart.admin.label.redirectUris"/></label>
                <textarea class="form-control" id="redirectUris" name="redirectUris" rows="2" required></textarea>
            </div>
            <div class="mb-3">
                <label for="allowedScopes" class="form-label"><fmt:message key="smart.admin.col.scopes"/></label>
                <input type="text" class="form-control" id="allowedScopes" name="allowedScopes" required>
            </div>
            <button type="submit" class="btn btn-primary"><fmt:message key="smart.admin.btn.saveClient"/></button>
        </form>

        <div class="d-flex flex-wrap align-items-end gap-3">
            <form method="post" action="<c:url value='/admin/smart/rotateKey'/>">
                <input type="hidden" name="actionMode" value="rotate">
                <input type="hidden" name="algorithm" value="ES384">
                <button type="submit" class="btn btn-outline-secondary"><fmt:message key="smart.admin.btn.rotateKey"/></button>
            </form>
            <form method="post" action="<c:url value='/admin/smart/revokeGrants'/>" class="d-flex align-items-end gap-2" data-confirm-action="revoke" data-confirm-message="${carlos:forHtmlAttribute(confirmRevokeProviderGrants)}?">
                <input type="hidden" name="scope" value="provider">
                <div>
                    <label for="targetProviderNo" class="form-label mb-1"><fmt:message key="smart.admin.label.targetProviderNo"/></label>
                    <input type="text" class="form-control form-control-sm" id="targetProviderNo" name="targetProviderNo" maxlength="16" pattern=".*\S.*" required>
                </div>
                <button type="submit" class="btn btn-outline-warning"><fmt:message key="smart.admin.btn.revokeProviderGrants"/></button>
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
