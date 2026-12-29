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


    DHDR settings page: Administration > Ontario DHDR > Settings (plan sections 11.5 and 13).

    Purpose: shows whether DHDR can be used and what it lacks, the ONE ID gateway read timeout in
    force (with a warning under 60 seconds), and every DHDR setting, grouped. Users with
    _admin.dhdr.config write can save; others see the form read-only.

    Parameters: reads only the "model" request attribute (DhdrSettingsViewModel), set by
    ViewDhdrSettingsController (GET admin/dhdr/settings) or SaveDhdrSettingsController (POST
    admin/dhdr/settings/save) after their privilege checks.

    Security: the form is a real POST form with an action, so CSRFGuard adds its token. It carries
    the settings' version, and a save from an older version is refused. Every value is encoded
    with the carlos encoder for its place. No inline script.

    @since 2026-12-08
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ page errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<c:set var="ctx" value="${pageContext.request.contextPath}"/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
<head>
    <meta charset="UTF-8"/>
    <title><fmt:message key="dhdr.settings.title"/></title>
    <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
</head>
<body class="bg-light">
<main class="container py-3" style="max-width: 1100px;">
    <h1 class="h4 mb-3"><i class="fa-solid fa-gear me-2" aria-hidden="true"></i><fmt:message key="dhdr.settings.heading"/></h1>

    <c:if test="${not empty model.outcome}">
        <div id="dhdrSettingsOutcome" class="alert alert-${carlos:forHtmlAttribute(model.outcome.level)}"
             role="${model.outcome.level eq 'success' or model.outcome.level eq 'info' ? 'status' : 'alert'}">
            <carlos:encode value="${model.outcome.text}"/>
        </div>
    </c:if>
    <c:if test="${not empty model.errors}">
        <div id="dhdrSettingsErrors" class="alert alert-danger" role="alert">
            <ul class="mb-0">
                <c:forEach var="error" items="${model.errors}">
                    <li><carlos:encode value="${error}"/></li>
                </c:forEach>
            </ul>
        </div>
    </c:if>

    <section class="card mb-3" aria-labelledby="dhdrStatusHeading">
        <div class="card-header"><h2 id="dhdrStatusHeading" class="h6 mb-0"><fmt:message key="dhdr.settings.statusHeading"/></h2></div>
        <div class="card-body small">
            <p class="mb-2">
                <c:choose>
                    <c:when test="${model.state eq 'AVAILABLE'}"><c:set var="stateClass" value="text-bg-success"/></c:when>
                    <c:when test="${model.state eq 'NOT_SET_UP'}"><c:set var="stateClass" value="text-bg-warning"/></c:when>
                    <c:when test="${model.state eq 'SCHEMA_NOT_READY'}"><c:set var="stateClass" value="text-bg-danger"/></c:when>
                    <c:otherwise><c:set var="stateClass" value="text-bg-secondary"/></c:otherwise>
                </c:choose>
                <span id="dhdrSettingsState" class="badge ${stateClass}"><carlos:encode value="${model.stateText}"/></span>
            </p>
            <c:if test="${not empty model.missing}">
                <ul id="dhdrSettingsMissing" class="mb-2">
                    <c:forEach var="item" items="${model.missing}">
                        <li><carlos:encode value="${item}"/></li>
                    </c:forEach>
                </ul>
            </c:if>
            <c:if test="${model.settingsReadable}">
                <p id="dhdrGatewayTimeout" class="mb-0${model.gatewayTimeoutLow ? ' alert alert-warning py-2' : ' text-muted'}">
                    <c:if test="${model.gatewayTimeoutLow}"><i class="fa-solid fa-triangle-exclamation me-1" aria-hidden="true"></i></c:if>
                    <carlos:encode value="${model.gatewayTimeoutText}"/>
                </p>
            </c:if>
        </div>
    </section>

    <c:choose>
        <c:when test="${not model.settingsReadable}">
            <div id="dhdrSettingsUnreadable" class="alert alert-danger" role="alert">
                <carlos:encode value="${model.unreadableNotice}"/>
            </div>
        </c:when>
        <c:otherwise>
            <form id="dhdrSettingsForm" method="post" action="${ctx}/admin/dhdr/settings/save" autocomplete="off" novalidate>
                <input type="hidden" name="version" value="${carlos:forHtmlAttribute(model.values['version'])}"/>
                <fieldset ${model.canWrite ? '' : 'disabled'}>

                <section class="card mb-3" aria-labelledby="dhdrServiceHeading">
                    <div class="card-header"><h2 id="dhdrServiceHeading" class="h6 mb-0"><fmt:message key="dhdr.settings.serviceHeading"/></h2></div>
                    <div class="card-body row g-3">
                        <div class="col-12">
                            <div class="form-check form-switch">
                                <input id="dhdr-enabled" name="enabled" value="true" type="checkbox" role="switch" class="form-check-input"
                                       ${model.values['enabled'] eq 'true' ? 'checked' : ''}/>
                                <label class="form-check-label" for="dhdr-enabled"><fmt:message key="dhdr.settings.label.enabled"/></label>
                            </div>
                            <div class="form-text"><fmt:message key="dhdr.settings.hint.enabled"/></div>
                        </div>
                        <c:set var="field" value="serviceLabel"/><c:set var="fieldType" value="text"/><c:set var="fieldWidth" value="col-md-6"/>
                        <%@ include file="settingsField.jspf" %>
                        <div class="col-md-6">
                            <label class="form-label small mb-1" for="dhdr-queryProfile"><fmt:message key="dhdr.settings.label.queryProfile"/></label>
                            <select id="dhdr-queryProfile" name="queryProfile"
                                    class="form-select form-select-sm${empty model.fieldErrors['queryProfile'] ? '' : ' is-invalid'}">
                                <%-- With no known shape stored, a list without an empty choice would
                                     show the first shape as chosen and save it unasked. --%>
                                <c:set var="queryProfileKnown" value="${false}"/>
                                <c:forEach var="profile" items="${model.queryProfiles}">
                                    <c:if test="${profile eq model.values['queryProfile']}"><c:set var="queryProfileKnown" value="${true}"/></c:if>
                                </c:forEach>
                                <c:if test="${not queryProfileKnown}">
                                    <option value="" selected><fmt:message key="dhdr.settings.option.chooseQueryProfile"/></option>
                                </c:if>
                                <c:forEach var="profile" items="${model.queryProfiles}">
                                    <option value="${carlos:forHtmlAttribute(profile)}" ${profile eq model.values['queryProfile'] ? 'selected' : ''}><carlos:encode value="${profile}"/></option>
                                </c:forEach>
                            </select>
                            <c:if test="${not empty model.fieldErrors['queryProfile']}">
                                <div class="invalid-feedback"><carlos:encode value="${model.fieldErrors['queryProfile']}"/></div>
                            </c:if>
                            <div class="form-text"><fmt:message key="dhdr.settings.hint.queryProfile"/></div>
                        </div>
                        <c:set var="field" value="endpointValue"/><c:set var="fieldType" value="text"/><c:set var="fieldWidth" value="col-md-12"/>
                        <%@ include file="settingsField.jspf" %>
                    </div>
                </section>

                <section class="card mb-3" aria-labelledby="dhdrToolbarHeading">
                    <div class="card-header"><h2 id="dhdrToolbarHeading" class="h6 mb-0"><fmt:message key="dhdr.settings.toolbarHeading"/></h2></div>
                    <div class="card-body row g-3">
                        <c:set var="fieldType" value="text"/><c:set var="fieldWidth" value="col-md-4"/>
                        <c:set var="field" value="fhirIssuerToolbarKey"/>
                        <%@ include file="settingsField.jspf" %>
                        <c:set var="field" value="pcoiToolbarKey"/>
                        <%@ include file="settingsField.jspf" %>
                        <c:set var="field" value="cmsToolbarKey"/>
                        <%@ include file="settingsField.jspf" %>
                    </div>
                </section>

                <section class="card mb-3" aria-labelledby="dhdrSearchHeading">
                    <div class="card-header"><h2 id="dhdrSearchHeading" class="h6 mb-0"><fmt:message key="dhdr.settings.searchHeading"/></h2></div>
                    <div class="card-body row g-3">
                        <div class="col-md-4">
                            <label class="form-label small mb-1" for="dhdr-defaultSearchMode"><fmt:message key="dhdr.settings.label.defaultSearchMode"/></label>
                            <select id="dhdr-defaultSearchMode" name="defaultSearchMode"
                                    class="form-select form-select-sm${empty model.fieldErrors['defaultSearchMode'] ? '' : ' is-invalid'}">
                                <c:forEach var="mode" items="${model.searchModes}">
                                    <option value="${carlos:forHtmlAttribute(mode)}" ${mode eq model.values['defaultSearchMode'] ? 'selected' : ''}><fmt:message key="dhdr.settings.mode.${mode}"/></option>
                                </c:forEach>
                            </select>
                            <c:if test="${not empty model.fieldErrors['defaultSearchMode']}">
                                <div class="invalid-feedback"><carlos:encode value="${model.fieldErrors['defaultSearchMode']}"/></div>
                            </c:if>
                            <div class="form-text"><fmt:message key="dhdr.settings.hint.defaultSearchMode"/></div>
                        </div>
                        <c:set var="fieldType" value="number"/><c:set var="fieldWidth" value="col-md-4"/>
                        <c:set var="field" value="defaultSearchDays"/>
                        <%@ include file="settingsField.jspf" %>
                        <div class="col-md-4"></div>
                        <c:set var="field" value="defaultRangeFromDaysAgo"/>
                        <%@ include file="settingsField.jspf" %>
                        <c:set var="field" value="defaultRangeToDaysAgo"/>
                        <%@ include file="settingsField.jspf" %>
                        <c:set var="fieldType" value="date"/>
                        <c:set var="field" value="allEventsFromDate"/>
                        <%@ include file="settingsField.jspf" %>
                        <c:set var="fieldType" value="number"/>
                        <c:set var="field" value="pageSize"/>
                        <%@ include file="settingsField.jspf" %>
                        <c:set var="field" value="maxEvents"/>
                        <%@ include file="settingsField.jspf" %>
                        <c:set var="field" value="searchDeadlineSeconds"/>
                        <%@ include file="settingsField.jspf" %>
                    </div>
                </section>

                <section class="card mb-3" aria-labelledby="dhdrConsentHeading">
                    <div class="card-header"><h2 id="dhdrConsentHeading" class="h6 mb-0"><fmt:message key="dhdr.settings.consentHeading"/></h2></div>
                    <div class="card-body row g-3">
                        <div class="col-md-8">
                            <label class="form-label small mb-1" for="dhdr-consentTargets"><fmt:message key="dhdr.settings.label.consentTargets"/></label>
                            <%-- No white space may sit between the tag and its content: a textarea keeps it. --%>
                            <textarea id="dhdr-consentTargets" name="consentTargets" rows="3" spellcheck="false"
                                      class="form-control form-control-sm font-monospace${empty model.fieldErrors['consentTargets'] ? '' : ' is-invalid'}"
                                      aria-describedby="dhdr-consentTargets-help"><carlos:encode value="${model.values['consentTargets']}"/></textarea>
                            <c:if test="${not empty model.fieldErrors['consentTargets']}">
                                <div class="invalid-feedback"><carlos:encode value="${model.fieldErrors['consentTargets']}"/></div>
                            </c:if>
                            <div id="dhdr-consentTargets-help" class="form-text"><carlos:encode value="${model.hints['consentTargets']}"/></div>
                        </div>
                        <c:set var="fieldType" value="number"/><c:set var="fieldWidth" value="col-md-4"/>
                        <c:set var="field" value="minTokenSecondsForOverride"/>
                        <%@ include file="settingsField.jspf" %>
                    </div>
                </section>

                <section class="card mb-3" aria-labelledby="dhdrLinksHeading">
                    <div class="card-header"><h2 id="dhdrLinksHeading" class="h6 mb-0"><fmt:message key="dhdr.settings.linksHeading"/></h2></div>
                    <div class="card-body row g-3">
                        <c:set var="fieldType" value="url"/><c:set var="fieldWidth" value="col-md-12"/>
                        <c:set var="field" value="disclaimerInfoUrl"/>
                        <%@ include file="settingsField.jspf" %>
                        <c:set var="field" value="odbFormularyUrl"/>
                        <%@ include file="settingsField.jspf" %>
                        <c:set var="field" value="eapUrl"/>
                        <%@ include file="settingsField.jspf" %>
                    </div>
                </section>
                </fieldset>

                <c:if test="${model.canWrite}">
                    <button id="dhdrSettingsSave" type="submit" class="btn btn-primary btn-sm">
                        <i class="fa-solid fa-floppy-disk me-1" aria-hidden="true"></i><fmt:message key="dhdr.settings.save"/>
                    </button>
                </c:if>
            </form>
        </c:otherwise>
    </c:choose>
</main>
</body>
</html>
