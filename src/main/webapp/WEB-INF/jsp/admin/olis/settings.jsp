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
    Administration > Ontario OLIS > Settings.
    Displays non-secret OlisVaultStatus metadata, FHIR endpoint configuration, the write-only
    encrypted client secret, nomenclature TSV/CSV upload, and the provider records whose licence
    number states no licence type.

    The HL7 connection and polling are not offered in this release (request attribute
    olisHl7Offered, from OlisFeatureAvailability): their endpoint, keystore, polling target, manual
    poll, alert and poll run parts stay in this page behind that attribute, and a notice says so.

    Security:
    Stored keystores, passphrases, and client secrets are NEVER echoed into the DOM. Every POST
    form submits to an explicit action path so CSRFGuard enforces CSRF tokens. Zero scriptlets.

    @since 2026-12-20
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ page errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<c:set var="ctx" value="${pageContext.request.contextPath}"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
<head>
    <meta charset="UTF-8"/>
    <title><fmt:message key="olis.settings.title"/></title>
    <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
    <carlos:stylesheet href="/share/css/olis.css"/>
</head>
<body class="bg-light">
<main class="container py-3 olis-admin-shell">
    <h1 class="h4 mb-3">
        <i class="fa-solid fa-sliders me-2" aria-hidden="true"></i>
        <fmt:message key="olis.settings.heading"/>
    </h1>

    <c:if test="${not olisHl7Offered}">
        <div id="olisNotOffered" class="alert alert-info" role="note"><fmt:message key="olis.settings.notOffered"/></div>
    </c:if>

    <c:if test="${not empty olisOutcome}">
        <c:choose>
            <c:when test="${olisOutcome eq 'SAVED'}">
                <div class="alert alert-success" role="status"><fmt:message key="olis.settings.outcome.saved"/></div>
            </c:when>
            <c:when test="${olisOutcome eq 'INVALID'}">
                <div class="alert alert-danger" role="alert"><fmt:message key="olis.settings.outcome.saveError"/></div>
            </c:when>
            <c:when test="${olisOutcome eq 'TARGET_INCOMPLETE'}">
                <div class="alert alert-danger" role="alert"><fmt:message key="olis.settings.outcome.targetIncomplete"/></div>
            </c:when>
            <c:when test="${olisOutcome eq 'TARGET_LICENSE_TYPE'}">
                <div class="alert alert-danger" role="alert"><fmt:message key="olis.settings.outcome.targetLicenseType"/></div>
            </c:when>
            <c:when test="${olisOutcome eq 'TARGET_FACILITY_NUMBER'}">
                <div class="alert alert-danger" role="alert"><fmt:message key="olis.settings.outcome.targetFacilityNumber"/></div>
            </c:when>
            <c:when test="${olisOutcome eq 'TARGET_PROVIDER_REQUIRED'}">
                <div class="alert alert-danger" role="alert"><fmt:message key="olis.settings.outcome.targetProviderRequired"/></div>
            </c:when>
            <c:when test="${olisOutcome eq 'TARGET_PROVIDER_UNKNOWN'}">
                <div class="alert alert-danger" role="alert"><fmt:message key="olis.settings.outcome.targetProviderUnknown"/></div>
            </c:when>
            <c:when test="${olisOutcome eq 'TARGET_START_MISSING'}">
                <div class="alert alert-danger" role="alert"><fmt:message key="olis.settings.outcome.targetStartMissing"/></div>
            </c:when>
            <c:when test="${olisOutcome eq 'TARGET_START_INVALID'}">
                <div class="alert alert-danger" role="alert"><fmt:message key="olis.settings.outcome.targetStartInvalid"/></div>
            </c:when>
            <c:when test="${olisOutcome eq 'POLLED'}">
                <div class="alert alert-success" role="status"><fmt:message key="olis.settings.outcome.pollTriggered"/></div>
            </c:when>
            <c:when test="${olisOutcome eq 'POLLED_WITH_GAPS'}">
                <div class="alert alert-warning" role="alert"><fmt:message key="olis.settings.outcome.pollWithGaps"/></div>
            </c:when>
            <c:when test="${olisOutcome eq 'POLL_NO_TARGET'}">
                <div class="alert alert-warning" role="alert"><fmt:message key="olis.settings.outcome.pollNoTarget"/></div>
            </c:when>
            <c:when test="${olisOutcome eq 'ALERT_ACKNOWLEDGED'}">
                <div class="alert alert-success" role="status"><fmt:message key="olis.settings.outcome.alertAcknowledged"/></div>
            </c:when>
            <c:when test="${olisOutcome eq 'POLL_NOT_OFFERED'}">
                <div class="alert alert-warning" role="alert"><fmt:message key="olis.settings.outcome.pollNotOffered"/></div>
            </c:when>
            <c:when test="${olisOutcome eq 'ERROR'}">
                <div class="alert alert-danger" role="alert"><fmt:message key="olis.settings.outcome.pollError"/></div>
            </c:when>
            <c:when test="${olisOutcome eq 'NOMENCLATURE_UPLOADED'}">
                <div id="olisNomenclatureCounts" class="alert ${olisRowsSkipped gt 0 ? 'alert-warning' : 'alert-success'}" role="status">
                    <fmt:message key="olis.settings.outcome.nomenclatureUploaded" var="olisNomenclatureUploadedMsg">
                        <fmt:param value="${olisCodesLoaded}"/>
                        <fmt:param value="${olisRowsSkipped}"/>
                    </fmt:message>
                    <carlos:encode value="${olisNomenclatureUploadedMsg}"/>
                </div>
            </c:when>
            <c:otherwise>
                <div class="alert alert-danger" role="alert"><fmt:message key="olis.settings.outcome.nomenclatureError"/></div>
            </c:otherwise>
        </c:choose>
    </c:if>

    <section class="card mb-3" aria-labelledby="olisVaultStatusHeading">
        <div class="card-header">
            <h2 id="olisVaultStatusHeading" class="h6 mb-0"><fmt:message key="olis.settings.statusHeading"/></h2>
        </div>
        <div class="card-body small">
            <div class="row g-2">
                <c:if test="${olisHl7Offered}">
                <div class="col-md-3">
                    <strong><fmt:message key="olis.settings.vault.mtls"/>:</strong>
                    <span class="badge ${olisStatus.mtlsKeystoreConfigured() ? 'text-bg-success' : 'text-bg-secondary'}">
                        <c:choose>
                            <c:when test="${olisStatus.mtlsKeystoreConfigured()}"><fmt:message key="olis.settings.status.configured"/></c:when>
                            <c:otherwise><fmt:message key="olis.settings.status.notConfigured"/></c:otherwise>
                        </c:choose>
                    </span>
                    <c:if test="${not empty olisStatus.mtlsCertSubject()}">
                        <div class="text-body-secondary font-monospace"><carlos:encode value="${olisStatus.mtlsCertSubject()}"/></div>
                    </c:if>
                </div>
                <div class="col-md-3">
                    <strong><fmt:message key="olis.settings.vault.wss"/>:</strong>
                    <span class="badge ${olisStatus.wssKeystoreConfigured() ? 'text-bg-success' : 'text-bg-secondary'}">
                        <c:choose>
                            <c:when test="${olisStatus.wssKeystoreConfigured()}"><fmt:message key="olis.settings.status.configured"/></c:when>
                            <c:otherwise><fmt:message key="olis.settings.status.notConfigured"/></c:otherwise>
                        </c:choose>
                    </span>
                    <c:if test="${not empty olisStatus.wssCertSubject()}">
                        <div class="text-body-secondary font-monospace"><carlos:encode value="${olisStatus.wssCertSubject()}"/></div>
                    </c:if>
                </div>
                </c:if>
                <div class="col-md-3">
                    <c:if test="${olisHl7Offered}">
                    <strong><fmt:message key="olis.settings.vault.truststore"/>:</strong>
                    <span class="badge ${olisStatus.truststoreConfigured() ? 'text-bg-success' : 'text-bg-secondary'}">
                        <c:choose>
                            <c:when test="${olisStatus.truststoreConfigured()}"><fmt:message key="olis.settings.status.configured"/></c:when>
                            <c:otherwise><fmt:message key="olis.settings.status.notConfigured"/></c:otherwise>
                        </c:choose>
                    </span>
                    </c:if>
                    <div class="mt-1">
                        <strong><fmt:message key="olis.settings.vault.clientSecret"/>:</strong>
                        <span class="badge ${olisStatus.customClientSecretConfigured() ? 'text-bg-success' : 'text-bg-secondary'}">
                            <c:choose>
                                <c:when test="${olisStatus.customClientSecretConfigured()}"><fmt:message key="olis.settings.status.configured"/></c:when>
                                <c:otherwise><fmt:message key="olis.settings.status.notConfigured"/></c:otherwise>
                            </c:choose>
                        </span>
                    </div>
                </div>
                <div class="col-md-3">
                    <strong><fmt:message key="olis.settings.vault.nomenclature"/>:</strong>
                    <div class="font-monospace">
                        TR: <carlos:encode value="${olisRequestNomenclatureCount}"/> /
                        LOINC: <carlos:encode value="${olisResultNomenclatureCount}"/>
                    </div>
                </div>
            </div>
        </div>
    </section>

    <form id="olisSettingsForm" method="post" action="${carlos:forHtmlAttribute(ctx)}/admin/olis/settings/save"
          autocomplete="off" novalidate>
        <fieldset ${olisCanWrite ? '' : 'disabled'}>
            <section class="card mb-3" aria-labelledby="olisGeneralHeading">
                <div class="card-header">
                    <h2 id="olisGeneralHeading" class="h6 mb-0"><fmt:message key="olis.settings.section.general"/></h2>
                </div>
                <div class="card-body row g-3">
                    <div class="col-md-4">
                        <div class="form-check form-switch">
                            <input id="olisEnabled" name="enabled" value="true" type="checkbox" role="switch" class="form-check-input"
                                   ${olisStatus.enabled() ? 'checked' : ''}/>
                            <label class="form-check-label" for="olisEnabled"><fmt:message key="olis.settings.label.enabled"/></label>
                        </div>
                    </div>
                    <div class="col-md-4">
                        <div class="form-check form-switch">
                            <input id="olisFhirEnabled" name="fhirEnabled" value="true" type="checkbox" role="switch" class="form-check-input"
                                   ${olisStatus.fhirEnabled() ? 'checked' : ''}/>
                            <label class="form-check-label" for="olisFhirEnabled"><fmt:message key="olis.settings.label.fhirEnabled"/></label>
                        </div>
                    </div>
                    <c:if test="${olisHl7Offered}">
                    <div class="col-md-4">
                        <div class="form-check form-switch">
                            <input id="olisHl7SoapEnabled" name="hl7SoapEnabled" value="true" type="checkbox" role="switch" class="form-check-input"
                                   ${olisStatus.hl7SoapEnabled() ? 'checked' : ''}/>
                            <label class="form-check-label" for="olisHl7SoapEnabled"><fmt:message key="olis.settings.label.hl7SoapEnabled"/></label>
                        </div>
                    </div>
                    </c:if>

                    <div class="col-md-4">
                        <label for="fhirServiceCode" class="form-label small mb-1"><fmt:message key="olis.settings.label.fhirServiceCode"/></label>
                        <input id="fhirServiceCode" name="fhirServiceCode" type="text" class="form-control form-control-sm"
                               value="${carlos:forHtmlAttribute(olisStatus.fhirServiceCode())}"/>
                    </div>
                    <div class="col-md-8">
                        <label for="fhirEndpointPath" class="form-label small mb-1"><fmt:message key="olis.settings.label.fhirEndpointPath"/></label>
                        <input id="fhirEndpointPath" name="fhirEndpointPath" type="text" class="form-control form-control-sm font-monospace"
                               value="${carlos:forHtmlAttribute(olisStatus.fhirEndpointPath())}"/>
                    </div>
                    <c:if test="${olisHl7Offered}">
                    <div class="col-md-12">
                        <label for="soapEndpointUrl" class="form-label small mb-1"><fmt:message key="olis.settings.label.soapEndpointUrl"/></label>
                        <input id="soapEndpointUrl" name="soapEndpointUrl" type="url" class="form-control form-control-sm font-monospace"
                               value="${carlos:forHtmlAttribute(olisStatus.soapEndpointUrl())}"/>
                    </div>
                    <div class="col-md-3">
                        <label for="sendingApplication" class="form-label small mb-1"><fmt:message key="olis.settings.label.sendingApplication"/></label>
                        <input id="sendingApplication" name="sendingApplication" type="text" class="form-control form-control-sm"
                               value="${carlos:forHtmlAttribute(olisStatus.sendingApplication())}"/>
                    </div>
                    <div class="col-md-3">
                        <label for="sendingFacility" class="form-label small mb-1"><fmt:message key="olis.settings.label.sendingFacility"/></label>
                        <input id="sendingFacility" name="sendingFacility" type="text" class="form-control form-control-sm"
                               value="${carlos:forHtmlAttribute(olisStatus.sendingFacility())}"/>
                    </div>
                    <div class="col-md-3">
                        <label for="hicId" class="form-label small mb-1"><fmt:message key="olis.settings.label.hicId"/></label>
                        <input id="hicId" name="hicId" type="text" class="form-control form-control-sm"
                               value="${carlos:forHtmlAttribute(olisStatus.hicId())}"/>
                    </div>
                    <div class="col-md-3">
                        <label for="hicName" class="form-label small mb-1"><fmt:message key="olis.settings.label.hicName"/></label>
                        <input id="hicName" name="hicName" type="text" class="form-control form-control-sm"
                               value="${carlos:forHtmlAttribute(olisStatus.hicName())}"/>
                    </div>
                    <div class="col-md-2">
                        <label for="pollIntervalMinutes" class="form-label small mb-1"><fmt:message key="olis.settings.label.pollIntervalMinutes"/></label>
                        <input id="pollIntervalMinutes" name="pollIntervalMinutes" type="number" min="1" max="1440" class="form-control form-control-sm"
                               value="${carlos:forHtmlAttribute(olisStatus.pollIntervalMinutes())}"/>
                    </div>
                    </c:if>
                    <div class="col-md-2">
                        <label for="connectTimeoutSeconds" class="form-label small mb-1"><fmt:message key="olis.settings.label.connectTimeoutSeconds"/></label>
                        <input id="connectTimeoutSeconds" name="connectTimeoutSeconds" type="number" min="1" max="60" class="form-control form-control-sm"
                               value="${carlos:forHtmlAttribute(olisStatus.connectTimeoutSeconds())}"/>
                    </div>
                    <div class="col-md-2">
                        <label for="readTimeoutSeconds" class="form-label small mb-1"><fmt:message key="olis.settings.label.readTimeoutSeconds"/></label>
                        <input id="readTimeoutSeconds" name="readTimeoutSeconds" type="number" min="1" max="120" class="form-control form-control-sm"
                               value="${carlos:forHtmlAttribute(olisStatus.readTimeoutSeconds())}"/>
                    </div>
                    <c:if test="${olisHl7Offered}">
                    <div class="col-md-3">
                        <label for="maxResponseBytes" class="form-label small mb-1"><fmt:message key="olis.settings.label.maxResponseBytes"/></label>
                        <input id="maxResponseBytes" name="maxResponseBytes" type="number" min="65536" class="form-control form-control-sm"
                               value="${carlos:forHtmlAttribute(olisStatus.maxResponseBytes())}"/>
                    </div>
                    <div class="col-md-3">
                        <label for="outageAlertThreshold" class="form-label small mb-1"><fmt:message key="olis.settings.label.outageAlertThreshold"/></label>
                        <input id="outageAlertThreshold" name="outageAlertThreshold" type="number" min="1" max="100" class="form-control form-control-sm"
                               value="${carlos:forHtmlAttribute(olisStatus.outageAlertThreshold())}"/>
                    </div>
                    </c:if>
                    <div class="col-md-6">
                        <label for="pcoiToolbarKey" class="form-label small mb-1"><fmt:message key="olis.settings.label.pcoiToolbarKey"/></label>
                        <input id="pcoiToolbarKey" name="pcoiToolbarKey" type="text" class="form-control form-control-sm"
                               value="${carlos:forHtmlAttribute(olisStatus.pcoiToolbarKey())}"/>
                    </div>
                    <div class="col-md-6">
                        <label for="fhirIssuerToolbarKey" class="form-label small mb-1"><fmt:message key="olis.settings.label.fhirIssuerToolbarKey"/></label>
                        <input id="fhirIssuerToolbarKey" name="fhirIssuerToolbarKey" type="text" class="form-control form-control-sm"
                               value="${carlos:forHtmlAttribute(olisStatus.fhirIssuerToolbarKey())}"/>
                    </div>
                </div>
            </section>

            <section class="card mb-3" aria-labelledby="olisCredentialsHeading">
                <div class="card-header">
                    <h2 id="olisCredentialsHeading" class="h6 mb-0"><fmt:message key="olis.settings.section.credentials"/></h2>
                </div>
                <div class="card-body row g-3">
                    <c:if test="${olisHl7Offered}">
                    <div class="col-md-8">
                        <label for="mtlsKeystoreBase64" class="form-label small mb-1"><fmt:message key="olis.settings.label.mtlsKeystoreBase64"/></label>
                        <textarea id="mtlsKeystoreBase64" name="mtlsKeystoreBase64" rows="2" class="form-control form-control-sm font-monospace"></textarea>
                    </div>
                    <div class="col-md-4">
                        <label for="mtlsPassword" class="form-label small mb-1"><fmt:message key="olis.settings.label.mtlsPassword"/></label>
                        <input id="mtlsPassword" name="mtlsPassword" type="password" value="" class="form-control form-control-sm"/>
                    </div>
                    <div class="col-md-8">
                        <label for="wssKeystoreBase64" class="form-label small mb-1"><fmt:message key="olis.settings.label.wssKeystoreBase64"/></label>
                        <textarea id="wssKeystoreBase64" name="wssKeystoreBase64" rows="2" class="form-control form-control-sm font-monospace"></textarea>
                    </div>
                    <div class="col-md-4">
                        <label for="wssPassword" class="form-label small mb-1"><fmt:message key="olis.settings.label.wssPassword"/></label>
                        <input id="wssPassword" name="wssPassword" type="password" value="" class="form-control form-control-sm"/>
                    </div>
                    </c:if>
                    <div class="col-md-6">
                        <label for="customClientSecret" class="form-label small mb-1"><fmt:message key="olis.settings.label.customClientSecret"/></label>
                        <input id="customClientSecret" name="customClientSecret" type="password" value="" class="form-control form-control-sm"/>
                    </div>
                    <div class="col-md-6 d-flex align-items-end">
                        <div class="form-check">
                            <input id="clearCustomClientSecret" name="clearCustomClientSecret" value="true" type="checkbox" class="form-check-input"/>
                            <label class="form-check-label small" for="clearCustomClientSecret"><fmt:message key="olis.settings.label.clearCustomClientSecret"/></label>
                        </div>
                    </div>
                    <c:if test="${olisHl7Offered}">
                    <div class="col-md-12">
                        <label for="truststorePem" class="form-label small mb-1"><fmt:message key="olis.settings.label.truststorePem"/></label>
                        <textarea id="truststorePem" name="truststorePem" rows="3" class="form-control form-control-sm font-monospace"></textarea>
                    </div>
                    </c:if>
                </div>
            </section>

            <c:if test="${olisHl7Offered}">
            <section class="card mb-3" aria-labelledby="olisPollTargetHeading">
                <div class="card-header">
                    <h2 id="olisPollTargetHeading" class="h6 mb-0"><fmt:message key="olis.settings.section.pollTarget"/></h2>
                </div>
                <div class="card-body row g-3">
                    <c:if test="${not empty olisEditTarget}">
                        <input type="hidden" name="pollTargetId" value="${carlos:forHtmlAttribute(olisEditTarget.id)}"/>
                    </c:if>
                    <div class="col-md-4">
                        <label for="pollTargetScopeType" class="form-label small mb-1"><fmt:message key="olis.settings.label.pollTargetScopeType"/></label>
                        <c:choose>
                            <c:when test="${not empty olisEditTarget}">
                                <fmt:message var="editScope"
                                             key="${olisEditTarget.scopeType eq 'FACILITY_Z06' ? 'olis.settings.scope.facility' : 'olis.settings.scope.provider'}"/>
                                <input id="pollTargetScopeType" type="text" readonly class="form-control-plaintext form-control-sm"
                                       value="${carlos:forHtmlAttribute(editScope)}"/>
                            </c:when>
                            <c:otherwise>
                                <select id="pollTargetScopeType" name="pollTargetScopeType" class="form-select form-select-sm">
                                    <option value=""><fmt:message key="olis.settings.scope.none"/></option>
                                    <option value="PROVIDER_Z04"><fmt:message key="olis.settings.scope.provider"/></option>
                                    <option value="FACILITY_Z06"><fmt:message key="olis.settings.scope.facility"/></option>
                                </select>
                            </c:otherwise>
                        </c:choose>
                    </div>
                    <div class="col-md-4">
                        <label for="pollTargetLicenseType" class="form-label small mb-1"><fmt:message key="olis.settings.label.pollTargetLicenseType"/></label>
                        <c:choose>
                            <c:when test="${not empty olisEditTarget}">
                                <input id="pollTargetLicenseType" type="text" readonly class="form-control-plaintext form-control-sm"
                                       value="${carlos:forHtmlAttribute(olisEditTarget.licenseType)}"/>
                            </c:when>
                            <c:otherwise>
                                <select id="pollTargetLicenseType" name="pollTargetLicenseType" class="form-select form-select-sm">
                                    <option value=""><fmt:message key="olis.settings.notChosen"/></option>
                                    <option value="MDL"><fmt:message key="olis.settings.licenseType.MDL"/></option>
                                    <option value="NPL"><fmt:message key="olis.settings.licenseType.NPL"/></option>
                                    <option value="ML"><fmt:message key="olis.settings.licenseType.ML"/></option>
                                    <option value="DDSL"><fmt:message key="olis.settings.licenseType.DDSL"/></option>
                                    <option value="NAT"><fmt:message key="olis.settings.licenseType.NAT"/></option>
                                    <option value="PHARM"><fmt:message key="olis.settings.licenseType.PHARM"/></option>
                                </select>
                            </c:otherwise>
                        </c:choose>
                    </div>
                    <div class="col-md-4">
                        <label for="pollTargetLicenseNumber" class="form-label small mb-1"><fmt:message key="olis.settings.label.pollTargetLicenseNumber"/></label>
                        <c:choose>
                            <c:when test="${not empty olisEditTarget}">
                                <input id="pollTargetLicenseNumber" type="text" readonly class="form-control-plaintext form-control-sm"
                                       value="${carlos:forHtmlAttribute(olisEditTarget.licenseNumber)}"/>
                            </c:when>
                            <c:otherwise>
                                <input id="pollTargetLicenseNumber" name="pollTargetLicenseNumber" type="text" maxlength="64" class="form-control form-control-sm"/>
                            </c:otherwise>
                        </c:choose>
                    </div>
                    <div class="col-md-4">
                        <label for="pollTargetProviderNo" class="form-label small mb-1"><fmt:message key="olis.settings.label.pollTargetProviderNo"/></label>
                        <select id="pollTargetProviderNo" name="pollTargetProviderNo" class="form-select form-select-sm">
                            <option value=""><fmt:message key="olis.settings.notChosen"/></option>
                            <c:set var="storedProviderListed" value="${empty olisEditTarget.providerNo}"/>
                            <c:forEach items="${olisActiveProviders}" var="provider">
                                <c:set var="isStoredProvider" value="${provider.providerNo eq olisEditTarget.providerNo}"/>
                                <c:if test="${isStoredProvider}"><c:set var="storedProviderListed" value="${true}"/></c:if>
                                <option value="${carlos:forHtmlAttribute(provider.providerNo)}" ${isStoredProvider ? 'selected' : ''}><carlos:encode value="${provider.formattedName}"/> (<carlos:encode value="${provider.providerNo}"/>)</option>
                            </c:forEach>
                            <c:if test="${not storedProviderListed}">
                                <option value="${carlos:forHtmlAttribute(olisEditTarget.providerNo)}" selected><carlos:encode value="${olisEditTarget.providerNo}"/></option>
                            </c:if>
                        </select>
                    </div>
                    <div class="col-md-4">
                        <label for="pollTargetStart" class="form-label small mb-1"><fmt:message key="olis.settings.label.pollTargetStart"/></label>
                        <input id="pollTargetStart" name="pollTargetStart" type="datetime-local" class="form-control form-control-sm"
                               aria-describedby="pollTargetStartHelp"/>
                        <div id="pollTargetStartHelp" class="form-text">
                            <c:choose>
                                <c:when test="${not empty olisTargetStarts[olisEditTarget.id]}">
                                    <fmt:message key="olis.settings.help.pollTargetStartStored" var="olisPollTargetStartStoredMsg">
                                        <fmt:param value="${olisTargetStarts[olisEditTarget.id]}"/>
                                    </fmt:message>
                                    <carlos:encode value="${olisPollTargetStartStoredMsg}"/>
                                </c:when>
                                <c:otherwise><fmt:message key="olis.settings.help.pollTargetStart"/></c:otherwise>
                            </c:choose>
                        </div>
                    </div>
                    <div class="col-md-4">
                        <div class="form-check mt-md-4">
                            <input id="pollTargetEnabled" name="pollTargetEnabled" value="true" type="checkbox"
                                   ${empty olisEditTarget or olisEditTarget.enabled ? 'checked' : ''} class="form-check-input"/>
                            <label class="form-check-label small" for="pollTargetEnabled"><fmt:message key="olis.settings.label.pollTargetEnabled"/></label>
                        </div>
                        <c:if test="${not empty olisEditTarget}">
                            <a class="small" href="${carlos:forHtmlAttribute(ctx)}/admin/olis/settings"><fmt:message key="olis.settings.btn.newTarget"/></a>
                        </c:if>
                    </div>
                </div>
            </section>
            </c:if>
        </fieldset>

        <c:if test="${olisCanWrite}">
            <div class="mb-4">
                <button id="olisSettingsSaveBtn" type="submit" class="btn btn-primary btn-sm">
                    <i class="fa-solid fa-floppy-disk me-1" aria-hidden="true"></i>
                    <fmt:message key="olis.settings.btn.save"/>
                </button>
            </div>
        </c:if>
    </form>

    <c:if test="${olisCanWrite}">
        <div class="row g-3 mb-3">
            <c:if test="${olisHl7Offered}">
            <div class="col-md-4">
                <section class="card h-100" aria-labelledby="olisPollNowHeading">
                    <div class="card-header">
                        <h2 id="olisPollNowHeading" class="h6 mb-0"><fmt:message key="olis.settings.section.pollNow"/></h2>
                    </div>
                    <div class="card-body">
                        <form method="post" action="${carlos:forHtmlAttribute(ctx)}/admin/olis/pollNow">
                            <button id="olisPollNowBtn" type="submit" class="btn btn-outline-primary btn-sm">
                                <i class="fa-solid fa-rotate me-1" aria-hidden="true"></i>
                                <fmt:message key="olis.settings.btn.pollNow"/>
                            </button>
                        </form>
                    </div>
                </section>
            </div>
            </c:if>
            <div class="${olisHl7Offered ? 'col-md-8' : 'col-12'}">
                <section class="card h-100" aria-labelledby="olisNomenclatureHeading">
                    <div class="card-header">
                        <h2 id="olisNomenclatureHeading" class="h6 mb-0"><fmt:message key="olis.settings.section.nomenclature"/></h2>
                    </div>
                    <div class="card-body">
                        <form method="post" action="${carlos:forHtmlAttribute(ctx)}/admin/olis/nomenclature/upload"
                              enctype="multipart/form-data" class="row g-2 align-items-end">
                            <div class="col-md-4">
                                <label for="tableType" class="form-label small mb-1"><fmt:message key="olis.settings.label.tableType"/></label>
                                <select id="tableType" name="tableType" class="form-select form-select-sm">
                                    <option value="REQUEST"><fmt:message key="olis.settings.tableType.request"/></option>
                                    <option value="RESULT"><fmt:message key="olis.settings.tableType.result"/></option>
                                </select>
                            </div>
                            <div class="col-md-3">
                                <label for="nomenclatureVersion" class="form-label small mb-1"><fmt:message key="olis.settings.label.nomenclatureVersion"/></label>
                                <input id="nomenclatureVersion" name="nomenclatureVersion" type="text" class="form-control form-control-sm" value="2026.1"/>
                            </div>
                            <div class="col-md-5">
                                <label for="nomenclatureFile" class="form-label small mb-1"><fmt:message key="olis.settings.label.nomenclatureFile"/></label>
                                <input id="nomenclatureFile" name="nomenclatureFile" type="file" accept=".csv,.tsv,.txt" class="form-control form-control-sm"
                                       aria-describedby="olisNomenclatureLayout"/>
                            </div>
                            <%-- The column names are the ones that OlisNomenclatureLoaderService looks for, so they are not translated. --%>
                            <div id="olisNomenclatureLayout" class="col-12 form-text">
                                <fmt:message key="olis.settings.help.nomenclatureFile"/>
                                <ul class="mb-1">
                                    <li><fmt:message key="olis.settings.tableType.request"/>:
                                        <span class="font-monospace" lang="en">OLIS Test Request Code, Test Request Name, Test Request Category, Sort Key, Validation Status Indicator</span></li>
                                    <li><fmt:message key="olis.settings.tableType.result"/>:
                                        <span class="font-monospace" lang="en">LOINC Code, Result Alternate Name 1, Result Category, Units, Validation Status Indicator</span></li>
                                </ul>
                                <fmt:message key="olis.settings.help.nomenclatureOwnList"/>
                            </div>
                            <div class="col-12">
                                <button id="olisUploadNomenclatureBtn" type="submit" class="btn btn-outline-secondary btn-sm">
                                    <i class="fa-solid fa-upload me-1" aria-hidden="true"></i>
                                    <fmt:message key="olis.settings.btn.uploadNomenclature"/>
                                </button>
                            </div>
                        </form>
                    </div>
                </section>
            </div>
        </div>
    </c:if>

    <c:if test="${not empty olisUntypedProviders}">
    <fmt:message key="admin.provider.formCPSIDType" var="licenceTypeField"/>
    <section class="card mb-3" aria-labelledby="olisUntypedProvidersHeading">
        <fmt:message key="olis.settings.section.untypedProviders" var="untypedProvidersHeadingMsg"><fmt:param value="${licenceTypeField}"/></fmt:message>
        <fmt:message key="olis.settings.untypedProviders" var="untypedProvidersBodyMsg"><fmt:param value="${licenceTypeField}"/></fmt:message>
        <div class="card-header"><h2 id="olisUntypedProvidersHeading" class="h6 mb-0"><carlos:encode value="${untypedProvidersHeadingMsg}"/></h2></div>
        <div class="card-body small">
            <p><carlos:encode value="${untypedProvidersBodyMsg}"/></p>
            <ul class="mb-0">
                <c:forEach var="provider" items="${olisUntypedProviders}">
                    <li><carlos:encode value="${provider.lastName}, ${provider.firstName} (${provider.providerNo})"/></li>
                </c:forEach>
            </ul>
        </div>
    </section>
    </c:if>

    <c:if test="${olisHl7Offered}">
    <section class="card mb-3" aria-labelledby="olisTargetsHeading">
        <div class="card-header"><h2 id="olisTargetsHeading" class="h6 mb-0"><fmt:message key="olis.settings.section.targets"/></h2></div>
        <div class="table-responsive">
            <table class="table table-sm table-hover mb-0 small">
                <thead class="table-light">
                <tr>
                    <th scope="col"><fmt:message key="olis.settings.col.scope"/></th>
                    <th scope="col"><fmt:message key="olis.settings.col.providerNo"/></th>
                    <th scope="col"><fmt:message key="olis.settings.col.license"/></th>
                    <th scope="col"><fmt:message key="olis.settings.col.status"/></th>
                    <th scope="col"><fmt:message key="olis.settings.col.lastPoll"/></th>
                    <c:if test="${olisCanWrite}">
                        <th scope="col" class="position-relative"><span class="visually-hidden"><fmt:message key="olis.settings.btn.editTarget"/></span></th>
                    </c:if>
                </tr>
                </thead>
                <tbody>
                <c:forEach var="target" items="${olisPollTargets}">
                    <tr>
                        <td><carlos:encode value="${target.scopeType}"/></td>
                        <td class="font-monospace"><carlos:encode value="${target.providerNo}"/></td>
                        <td class="font-monospace"><carlos:encode value="${target.licenseType}"/>:<carlos:encode value="${target.licenseNumber}"/></td>
                        <td>
                            <carlos:encode value="${target.lastRunStatus}"/>
                            <c:if test="${not target.enabled}">
                                <span class="badge text-bg-secondary"><fmt:message key="olis.settings.targetOff"/></span>
                            </c:if>
                        </td>
                        <td class="text-nowrap"><carlos:encode value="${olisTargetStarts[target.id]}"/></td>
                        <c:if test="${olisCanWrite}">
                            <td class="text-end">
                                <fmt:message key="olis.settings.btn.editTarget" var="editTargetLabel"/>
                                <a id="olisEditTarget${carlos:forHtmlAttribute(target.id)}"
                                   href="${carlos:forHtmlAttribute(ctx)}/admin/olis/settings?pollTarget=${carlos:forUriComponent(target.id)}#olisPollTargetHeading"
                                   aria-label="${carlos:forHtmlAttribute(editTargetLabel)} ${carlos:forHtmlAttribute(target.licenseNumber)}"><carlos:encode value="${editTargetLabel}" context="html"/></a>
                            </td>
                        </c:if>
                    </tr>
                </c:forEach>
                <c:if test="${empty olisPollTargets}">
                    <tr><td colspan="${olisCanWrite ? 6 : 5}" class="text-body-secondary text-center py-2"><fmt:message key="olis.settings.emptyTargets"/></td></tr>
                </c:if>
                </tbody>
            </table>
        </div>
    </section>

    <section class="card mb-3" aria-labelledby="olisAlertsHeading">
        <div class="card-header"><h2 id="olisAlertsHeading" class="h6 mb-0"><fmt:message key="olis.settings.section.alerts"/></h2></div>
        <div class="table-responsive">
            <table class="table table-sm table-hover mb-0 small">
                <thead class="table-light">
                <tr>
                    <th scope="col"><fmt:message key="olis.settings.col.started"/></th>
                    <th scope="col"><fmt:message key="olis.settings.col.alertType"/></th>
                    <th scope="col"><fmt:message key="olis.settings.col.severity"/></th>
                    <th scope="col"><fmt:message key="olis.settings.col.message"/></th>
                    <c:if test="${olisCanWrite}">
                        <th scope="col" class="position-relative"><span class="visually-hidden"><fmt:message key="olis.settings.btn.acknowledgeAlert"/></span></th>
                    </c:if>
                </tr>
                </thead>
                <tbody>
                <c:forEach var="alertRow" items="${olisActiveAlerts}">
                    <tr>
                        <td class="text-nowrap"><carlos:encode value="${alertRow.createdAt}"/></td>
                        <td><carlos:encode value="${alertRow.alertType}"/></td>
                        <td><carlos:encode value="${alertRow.severity}"/></td>
                        <td id="olisAlert${carlos:forHtmlAttribute(alertRow.id)}"><carlos:encode value="${alertRow.message}"/></td>
                        <c:if test="${olisCanWrite}">
                            <td class="text-end">
                                <form method="post" action="${carlos:forHtmlAttribute(ctx)}/admin/olis/alert/acknowledge">
                                    <input type="hidden" name="alertId" value="${carlos:forHtmlAttribute(alertRow.id)}"/>
                                    <button type="submit" class="btn btn-outline-secondary btn-sm"
                                            aria-describedby="olisAlert${carlos:forHtmlAttribute(alertRow.id)}"><fmt:message key="olis.settings.btn.acknowledgeAlert"/></button>
                                </form>
                            </td>
                        </c:if>
                    </tr>
                </c:forEach>
                <c:if test="${empty olisActiveAlerts}">
                    <tr><td colspan="${olisCanWrite ? 5 : 4}" class="text-body-secondary text-center py-2"><fmt:message key="olis.settings.emptyAlerts"/></td></tr>
                </c:if>
                </tbody>
            </table>
        </div>
    </section>

    <section class="card" aria-labelledby="olisRunsHeading">
        <div class="card-header"><h2 id="olisRunsHeading" class="h6 mb-0"><fmt:message key="olis.settings.section.recentRuns"/></h2></div>
        <div class="table-responsive">
            <table class="table table-sm table-hover mb-0 small">
                <thead class="table-light">
                <tr>
                    <th scope="col"><fmt:message key="olis.settings.col.started"/></th>
                    <th scope="col"><fmt:message key="olis.settings.col.trigger"/></th>
                    <th scope="col"><fmt:message key="olis.settings.col.status"/></th>
                    <th scope="col"><fmt:message key="olis.settings.col.counts"/></th>
                    <th scope="col"><fmt:message key="olis.settings.col.error"/></th>
                </tr>
                </thead>
                <tbody>
                <c:forEach var="run" items="${olisRecentRuns}">
                    <tr>
                        <td class="text-nowrap"><carlos:encode value="${run.startedAt}"/></td>
                        <td><carlos:encode value="${run.triggerType}"/></td>
                        <td><carlos:encode value="${run.status}"/></td>
                        <td class="font-monospace">
                            <carlos:encode value="${run.reportsReceived}"/> /
                            <carlos:encode value="${run.reportsIngested}"/> /
                            <carlos:encode value="${run.reportsDuplicate}"/>
                        </td>
                        <td><carlos:encode value="${run.errorCategory}"/></td>
                    </tr>
                </c:forEach>
                <c:if test="${empty olisRecentRuns}">
                    <tr><td colspan="5" class="text-body-secondary text-center py-2"><fmt:message key="olis.settings.emptyRuns"/></td></tr>
                </c:if>
                </tbody>
            </table>
        </div>
    </section>
    </c:if>
</main>
</body>
</html>
