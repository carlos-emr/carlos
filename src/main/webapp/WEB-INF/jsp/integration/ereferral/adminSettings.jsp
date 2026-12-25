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
    <title><fmt:message key="ereferral.admin.settings.title"/></title>
    <link rel="stylesheet" href="<c:url value='/library/bootstrap/5.3.8/css/bootstrap.min.css'/>">
    <script src="<c:url value='/csrfguard'/>"></script>
</head>
<body class="bg-light">
<main class="container py-4">
    <h1 class="h3 mb-3"><fmt:message key="ereferral.admin.settings.title"/></h1>

    <c:if test="${not empty ereferralSettingsErrors}">
        <div class="alert alert-danger" role="alert"><fmt:message key="ereferral.admin.error.notSaved"/></div>
    </c:if>
    <c:if test="${not empty ereferralSettingsOutcome}">
        <div class="alert alert-success" id="ereferralSettingsOutcome" role="status"><fmt:message key="${ereferralSettingsOutcome}"/></div>
    </c:if>

    <div class="alert alert-info">
        <p id="ereferralHowCreated"><fmt:message key="ereferral.admin.note.howCreated"/></p>
        <p id="ereferralPartnerAccess" class="mb-0"><fmt:message key="ereferral.admin.note.partnerAccess"/></p>
    </div>

    <form method="post" action="<c:url value='/admin/ereferral/saveSettings'/>" class="card card-body mb-4">
        <div class="form-check mb-2">
            <input class="form-check-input" type="checkbox" id="enabled" name="enabled" value="true" <c:if test="${ereferralConfig.enabled}">checked</c:if>>
            <label class="form-check-label" for="enabled"><fmt:message key="ereferral.admin.flag.enabled"/></label>
        </div>
        <div class="form-check mb-2">
            <input class="form-check-input${empty ereferralSettingsErrors.smartEnabled ? '' : ' is-invalid'}" type="checkbox" id="smartEnabled" name="smartEnabled" value="true" <c:if test="${ereferralConfig.smartEnabled}">checked</c:if> aria-invalid="${not empty ereferralSettingsErrors.smartEnabled}" aria-describedby="smartEnabledError">
            <label class="form-check-label" for="smartEnabled"><fmt:message key="ereferral.admin.flag.smartEnabled"/></label>
            <c:if test="${not empty ereferralSettingsErrors.smartEnabled}">
                <div class="invalid-feedback d-block" id="smartEnabledError"><fmt:message key="${ereferralSettingsErrors.smartEnabled}"/></div>
            </c:if>
        </div>
        <div class="form-check mb-2">
            <input class="form-check-input" type="checkbox" id="directMessagingEnabled" name="directMessagingEnabled" value="true" <c:if test="${ereferralConfig.directMessagingEnabled}">checked</c:if>>
            <label class="form-check-label" for="directMessagingEnabled"><fmt:message key="ereferral.admin.flag.directMessagingEnabled"/></label>
        </div>
        <div class="form-check mb-2">
            <input class="form-check-input" type="checkbox" id="contextualLaunchEnabled" name="contextualLaunchEnabled" value="true" <c:if test="${ereferralConfig.contextualLaunchEnabled}">checked</c:if>>
            <label class="form-check-label" for="contextualLaunchEnabled"><fmt:message key="ereferral.admin.flag.contextualLaunchEnabled"/></label>
        </div>
        <div class="form-check mb-3">
            <input class="form-check-input" type="checkbox" id="cwmAnalyticsEnabled" name="cwmAnalyticsEnabled" value="true" <c:if test="${ereferralConfig.cwmAnalyticsEnabled}">checked</c:if>>
            <label class="form-check-label" for="cwmAnalyticsEnabled"><fmt:message key="ereferral.admin.flag.cwmAnalyticsEnabled"/></label>
        </div>
        <div class="mb-3">
            <label for="fhirBaseUrl" class="form-label"><fmt:message key="ereferral.admin.label.fhirBaseUrl"/></label>
            <input type="url" class="form-control${empty ereferralSettingsErrors.fhirBaseUrl ? '' : ' is-invalid'}" id="fhirBaseUrl" name="fhirBaseUrl" value="${carlos:forHtmlAttribute(ereferralConfig.fhirBaseUrl)}" aria-invalid="${not empty ereferralSettingsErrors.fhirBaseUrl}" aria-describedby="fhirBaseUrlError">
            <c:if test="${not empty ereferralSettingsErrors.fhirBaseUrl}">
                <div class="invalid-feedback d-block" id="fhirBaseUrlError"><fmt:message key="${ereferralSettingsErrors.fhirBaseUrl}"/></div>
            </c:if>
        </div>
        <div class="mb-3">
            <label for="pccgEndpointUrl" class="form-label"><fmt:message key="ereferral.admin.label.pccgEndpointUrl"/></label>
            <input type="text" class="form-control${empty ereferralSettingsErrors.pccgEndpointUrl ? '' : ' is-invalid'}" id="pccgEndpointUrl" name="pccgEndpointUrl" value="${carlos:forHtmlAttribute(ereferralConfig.pccgEndpointUrl)}" aria-invalid="${not empty ereferralSettingsErrors.pccgEndpointUrl}" aria-describedby="pccgEndpointUrlError">
            <c:if test="${not empty ereferralSettingsErrors.pccgEndpointUrl}">
                <div class="invalid-feedback d-block" id="pccgEndpointUrlError"><fmt:message key="${ereferralSettingsErrors.pccgEndpointUrl}"/></div>
            </c:if>
        </div>
        <div class="mb-3">
            <label for="partnerCredential" class="form-label"><fmt:message key="ereferral.admin.label.partnerCredential"/></label>
            <input type="password" class="form-control${empty ereferralSettingsErrors.partnerCredential ? '' : ' is-invalid'}" id="partnerCredential" name="partnerCredential" maxlength="8192" autocomplete="new-password" aria-invalid="${not empty ereferralSettingsErrors.partnerCredential}" aria-describedby="partnerCredentialHelp partnerCredentialError">
            <div class="form-text" id="partnerCredentialHelp"><fmt:message key="${ereferralCredentialStored ? 'ereferral.admin.partnerCredential.stored' : 'ereferral.admin.partnerCredential.missing'}"/></div>
            <c:if test="${not empty ereferralSettingsErrors.partnerCredential}">
                <div class="invalid-feedback d-block" id="partnerCredentialError"><fmt:message key="${ereferralSettingsErrors.partnerCredential}"/></div>
            </c:if>
        </div>
        <div class="mb-3">
            <label for="otnhubLaunchUrl" class="form-label"><fmt:message key="ereferral.admin.label.otnhubLaunchUrl"/></label>
            <input type="url" class="form-control${empty ereferralSettingsErrors.otnhubLaunchUrl ? '' : ' is-invalid'}" id="otnhubLaunchUrl" name="otnhubLaunchUrl" value="${carlos:forHtmlAttribute(ereferralConfig.otnhubLaunchUrl)}" aria-invalid="${not empty ereferralSettingsErrors.otnhubLaunchUrl}" aria-describedby="otnhubLaunchUrlError">
            <c:if test="${not empty ereferralSettingsErrors.otnhubLaunchUrl}">
                <div class="invalid-feedback d-block" id="otnhubLaunchUrlError"><fmt:message key="${ereferralSettingsErrors.otnhubLaunchUrl}"/></div>
            </c:if>
        </div>
        <div class="mb-3">
            <label for="allowedPartnerOrigins" class="form-label"><fmt:message key="ereferral.admin.label.allowedOrigins"/></label>
            <textarea class="form-control${empty ereferralSettingsErrors.allowedPartnerOrigins ? '' : ' is-invalid'}" id="allowedPartnerOrigins" name="allowedPartnerOrigins" rows="2" aria-invalid="${not empty ereferralSettingsErrors.allowedPartnerOrigins}" aria-describedby="allowedPartnerOriginsError"><carlos:encode value="${ereferralConfig.allowedPartnerOrigins}"/></textarea>
            <c:if test="${not empty ereferralSettingsErrors.allowedPartnerOrigins}">
                <div class="invalid-feedback d-block" id="allowedPartnerOriginsError"><fmt:message key="${ereferralSettingsErrors.allowedPartnerOrigins}"/></div>
            </c:if>
        </div>
        <div class="mb-3">
            <label for="maxRetryAttempts" class="form-label"><fmt:message key="ereferral.admin.label.maxRetryAttempts"/></label>
            <input type="number" class="form-control" id="maxRetryAttempts" name="maxRetryAttempts" min="1" max="10" value="${carlos:forHtmlAttribute(ereferralConfig.maxRetryAttempts)}">
        </div>
        <c:if test="${canWriteSettings}">
            <button type="submit" class="btn btn-primary"><fmt:message key="ereferral.admin.btn.saveSettings"/></button>
        </c:if>
    </form>

    <h2 class="h5 mb-2"><fmt:message key="ereferral.admin.deadLetter.title"/></h2>
    <c:if test="${param.requeued eq '0'}">
        <div id="ereferralNotRequeued" class="alert alert-warning" role="alert"><fmt:message key="ereferral.admin.deadLetter.notRequeued"/></div>
    </c:if>
    <c:choose>
        <c:when test="${empty deadLetterMessages}">
            <div class="alert alert-success" role="status"><fmt:message key="ereferral.admin.deadLetter.empty"/></div>
        </c:when>
        <c:otherwise>
            <table class="table table-sm table-bordered">
                <thead>
                <tr>
                    <th scope="col"><fmt:message key="ereferral.admin.deadLetter.headerId"/></th>
                    <th scope="col"><fmt:message key="ereferral.admin.deadLetter.event"/></th>
                    <th scope="col"><fmt:message key="ereferral.col.requestId"/></th>
                    <th scope="col"><fmt:message key="ereferral.admin.deadLetter.partnerAddress"/></th>
                    <th scope="col"><fmt:message key="ereferral.admin.deadLetter.error"/></th>
                    <th scope="col"><fmt:message key="ereferral.col.actions"/></th>
                </tr>
                </thead>
                <tbody>
                <c:forEach items="${deadLetterMessages}" var="dl">
                    <tr>
                        <td><carlos:encode value="${dl.messageHeaderId}"/></td>
                        <td><carlos:encode value="${dl.eventCode}"/></td>
                        <td><carlos:encode value="${dl.serviceRequestRef}"/></td>
                        <td class="text-break"><carlos:encode value="${empty dl.sourceEndpoint ? '-' : dl.sourceEndpoint}"/></td>
                        <td>
                            <c:choose>
                                <c:when test="${dl.errorCategory eq 'DIRECT_MESSAGING_DISABLED'}"><fmt:message key="ereferral.admin.deadLetter.reason.messagingOff"/></c:when>
                                <c:when test="${dl.errorCategory eq 'PARTNER_ENDPOINT_UNCONFIGURED'}"><fmt:message key="ereferral.admin.deadLetter.reason.noAddress"/></c:when>
                                <c:when test="${dl.errorCategory eq 'PARTNER_ADDRESS_CHANGED'}"><fmt:message key="ereferral.admin.deadLetter.reason.addressChanged"/></c:when>
                                <c:when test="${dl.errorCategory eq 'PARTNER_ADDRESS_UNKNOWN'}"><fmt:message key="ereferral.admin.deadLetter.reason.addressUnknown"/></c:when>
                                <c:otherwise><carlos:encode value="${dl.errorCategory}"/></c:otherwise>
                            </c:choose>
                        </td>
                        <td>
                            <c:if test="${canWriteSettings}">
                                <form method="post" action="<c:url value='/admin/ereferral/requeueMessage'/>">
                                    <input type="hidden" name="messageLogId" value="${carlos:forHtmlAttribute(dl.id)}">
                                    <button type="submit" class="btn btn-sm btn-outline-warning">
                                        <fmt:message key="ereferral.admin.btn.requeue"/>
                                    </button>
                                </form>
                            </c:if>
                        </td>
                    </tr>
                </c:forEach>
                </tbody>
            </table>
        </c:otherwise>
    </c:choose>
</main>
<script src="<c:url value='/js/integration/ereferral-ui.js'/>"></script>
</body>
</html>
