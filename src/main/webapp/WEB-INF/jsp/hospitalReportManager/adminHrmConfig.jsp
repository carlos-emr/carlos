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
        OntarioMD HRM v4.3 SFTP transport configuration, encrypted credential vault status,
        manual poll trigger, poll execution history, and outage/host-key alert management.

    Parameters:
        Reads only the "hrmAdminConfig" request attribute (HrmAdminConfigViewModel) populated by
        ViewHrmConfigController or SaveHrmConfigController after Ontario and RBAC checks.

    Security:
        Zero scriptlets. Every dynamic output is encoded with <carlos:encode> or
        ${carlos:forHtmlAttribute(...)}. Stored SSH private keys, passphrases, and AES keys
        are never transmitted to the browser; write-only inputs leave stored secrets untouched
        when submitted blank. All state-changing forms use HTTP POST with CSRFGuard tokens.

    @since 2026-12-20
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ page errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<c:set var="ctx" value="${pageContext.request.contextPath}"/>
<c:set var="model" value="${requestScope.hrmAdminConfig}"/>
<c:set var="vault" value="${model.vaultStatus()}"/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
<head>
    <meta charset="UTF-8"/>
    <title><fmt:message key="hrm.admin.config.title"/></title>
    <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
</head>
<body class="bg-light">
<main class="container py-3" style="max-width: 1140px;">
    <div class="d-flex flex-wrap justify-content-between align-items-center mb-3 gap-2">
        <h1 class="h4 mb-0">
            <i class="fa-solid fa-hospital me-2" aria-hidden="true"></i><fmt:message key="hrm.admin.config.heading"/>
        </h1>
        <a href="${carlos:forHtmlAttribute(ctx)}/admin/ViewHrmCategories" class="btn btn-sm btn-outline-secondary">
            <fmt:message key="hrm.admin.nav.categories"/>
        </a>
    </div>

    <c:if test="${not empty model.outcomeCode()}">
        <c:choose>
            <c:when test="${model.outcomeCode() eq 'SAVED'}">
                <div id="hrmConfigOutcome" class="alert alert-success" role="status">
                    <fmt:message key="hrm.admin.config.outcome.saved"/>
                </div>
            </c:when>
            <c:when test="${model.outcomeCode() eq 'POLL_COMPLETED'}">
                <div id="hrmConfigOutcome" class="alert alert-info" role="status">
                    <fmt:message key="hrm.admin.config.outcome.pollCompleted"/>
                    <c:if test="${not empty model.pollStatusCode()}">
                        (<carlos:encode value="${model.pollStatusCode()}"/>)
                    </c:if>
                </div>
            </c:when>
            <c:when test="${model.outcomeCode() eq 'ALERT_ACKED'}">
                <div id="hrmConfigOutcome" class="alert alert-success" role="status">
                    <fmt:message key="hrm.admin.config.outcome.alertAcked"/>
                </div>
            </c:when>
            <c:when test="${model.outcomeCode() eq 'ALERT_NOT_FOUND' or model.outcomeCode() eq 'INVALID_ALERT'}">
                <div id="hrmConfigOutcome" class="alert alert-warning" role="alert">
                    <fmt:message key="hrm.admin.config.outcome.alertNotFound"/>
                </div>
            </c:when>
        </c:choose>
    </c:if>

    <c:if test="${not empty model.errors()}">
        <div id="hrmConfigErrors" class="alert alert-danger" role="alert">
            <ul class="mb-0">
                <c:forEach var="err" items="${model.errors()}">
                    <li><carlos:encode value="${err}"/></li>
                </c:forEach>
            </ul>
        </div>
    </c:if>

    <c:choose>
        <c:when test="${not model.schemaReadable()}">
            <div id="hrmConfigSchemaUnavailable" class="alert alert-danger" role="alert">
                <fmt:message key="hrm.admin.config.schemaUnavailable"/>
            </div>
        </c:when>
        <c:otherwise>
            <section class="card mb-3" aria-labelledby="hrmVaultStatusHeading">
                <div class="card-header d-flex justify-content-between align-items-center">
                    <h2 id="hrmVaultStatusHeading" class="h6 mb-0"><fmt:message key="hrm.admin.config.statusHeading"/></h2>
                    <c:if test="${model.canWrite()}">
                        <form id="hrmManualPollForm" method="post" action="${carlos:forHtmlAttribute(ctx)}/admin/TriggerHrmPoll" class="mb-0">
                            <button type="submit" class="btn btn-sm btn-primary">
                                <fmt:message key="hrm.admin.config.triggerPoll"/>
                            </button>
                        </form>
                    </c:if>
                </div>
                <div class="card-body small">
                    <div class="d-flex flex-wrap gap-2 mb-2">
                        <span class="badge ${vault.enabled() ? 'text-bg-success' : 'text-bg-secondary'}">
                            <c:choose>
                                <c:when test="${vault.enabled()}"><fmt:message key="hrm.admin.config.state.enabled"/></c:when>
                                <c:otherwise><fmt:message key="hrm.admin.config.state.disabled"/></c:otherwise>
                            </c:choose>
                        </span>
                        <span class="badge ${vault.sshPrivateKeyUnreadable() ? 'text-bg-danger' : vault.sshPrivateKeyConfigured() ? 'text-bg-success' : 'text-bg-warning'}">
                            <fmt:message key="hrm.admin.config.vault.sshKey"/>:
                            <c:choose>
                                <c:when test="${vault.sshPrivateKeyUnreadable()}"><fmt:message key="hrm.admin.config.vault.unreadable"/></c:when>
                                <c:when test="${vault.sshPrivateKeyConfigured()}"><fmt:message key="hrm.admin.config.vault.configured"/></c:when>
                                <c:otherwise><fmt:message key="hrm.admin.config.vault.missing"/></c:otherwise>
                            </c:choose>
                        </span>
                        <c:if test="${vault.sshPassphraseUnreadable()}">
                            <span class="badge text-bg-danger">
                                <fmt:message key="hrm.admin.config.label.sshPassphrase"/>:
                                <fmt:message key="hrm.admin.config.vault.unreadable"/>
                            </span>
                        </c:if>
                        <span class="badge ${vault.aesDecryptionKeyUnreadable() ? 'text-bg-danger' : vault.aesDecryptionKeyConfigured() ? 'text-bg-success' : 'text-bg-warning'}">
                            <fmt:message key="hrm.admin.config.vault.aesKey"/>:
                            <c:choose>
                                <c:when test="${vault.aesDecryptionKeyUnreadable()}"><fmt:message key="hrm.admin.config.vault.unreadable"/></c:when>
                                <c:when test="${vault.aesDecryptionKeyConfigured()}"><fmt:message key="hrm.admin.config.vault.configured"/></c:when>
                                <c:otherwise><fmt:message key="hrm.admin.config.vault.missing"/></c:otherwise>
                            </c:choose>
                        </span>
                        <span class="badge ${vault.knownHostsConfigured() ? 'text-bg-success' : 'text-bg-warning'}">
                            <fmt:message key="hrm.admin.config.vault.knownHosts"/>:
                            <c:choose>
                                <c:when test="${vault.knownHostsConfigured()}"><fmt:message key="hrm.admin.config.vault.configured"/></c:when>
                                <c:otherwise><fmt:message key="hrm.admin.config.vault.missing"/></c:otherwise>
                            </c:choose>
                        </span>
                    </div>
                    <div class="text-muted">
                        <fmt:message key="hrm.admin.config.consecutiveFailures"/>:
                        <strong><carlos:encode value="${vault.consecutiveFailureCount()}"/></strong>
                        <c:if test="${not empty vault.lastFailureCategory()}">
                            | <fmt:message key="hrm.admin.config.lastFailure"/>:
                            <carlos:encode value="${vault.lastFailureCategory()}"/>
                        </c:if>
                    </div>
                    <c:if test="${vault.skippedFileCount() gt 0}">
                        <div id="hrmSkippedFiles" class="alert alert-warning d-flex flex-wrap justify-content-between align-items-center gap-2 mt-2 mb-0">
                            <span>
                                <fmt:message key="hrm.admin.config.skippedFiles" var="skippedFiles">
                                    <fmt:param value="${vault.skippedFileCount()}"/>
                                </fmt:message>
                                <carlos:encode value="${skippedFiles}"/>
                            </span>
                            <c:if test="${model.canWrite()}">
                                <form id="hrmRetrySkippedForm" method="post" action="${carlos:forHtmlAttribute(ctx)}/admin/TriggerHrmPoll" class="mb-0">
                                    <input type="hidden" name="retrySkipped" value="true"/>
                                    <button type="submit" class="btn btn-sm btn-warning">
                                        <fmt:message key="hrm.admin.config.retrySkipped"/>
                                    </button>
                                </form>
                            </c:if>
                        </div>
                    </c:if>
                </div>
            </section>

            <c:if test="${not empty model.openAlerts()}">
                <section class="card mb-3 border-danger" aria-labelledby="hrmAlertsHeading">
                    <div class="card-header bg-danger text-white d-flex flex-wrap justify-content-between align-items-center gap-2">
                        <h2 id="hrmAlertsHeading" class="h6 mb-0"><fmt:message key="hrm.admin.config.alertsHeading"/></h2>
                        <span id="hrmAlertsShown">
                            <fmt:message key="dhdr.audit.pager.summary" var="alertsShown">
                                <fmt:param value="${model.firstAlertShown()}"/>
                                <fmt:param value="${model.lastAlertShown()}"/>
                                <fmt:param value="${model.openAlertCount()}"/>
                            </fmt:message>
                            <carlos:encode value="${alertsShown}"/>
                        </span>
                    </div>
                    <div class="card-body p-0">
                        <div class="table-responsive">
                            <table class="table table-sm table-striped mb-0">
                                <thead>
                                    <tr>
                                        <th><fmt:message key="hrm.admin.config.alert.type"/></th>
                                        <th><fmt:message key="hrm.admin.config.alert.severity"/></th>
                                        <th><fmt:message key="hrm.admin.config.alert.summary"/></th>
                                        <th><fmt:message key="hrm.admin.config.alert.createdAt"/></th>
                                        <th><fmt:message key="hrm.admin.config.alert.action"/></th>
                                    </tr>
                                </thead>
                                <tbody>
                                    <c:forEach var="alert" items="${model.openAlerts()}">
                                        <tr>
                                            <td><carlos:encode value="${alert.alertType()}"/></td>
                                            <td><span class="badge ${alert.severity() eq 'INFO' ? 'text-bg-info' : 'text-bg-danger'}"><carlos:encode value="${alert.severity()}"/></span></td>
                                            <td><carlos:encode value="${alert.summary()}"/></td>
                                            <td><carlos:encode value="${alert.createdAtDisplay()}"/></td>
                                            <td>
                                                <c:if test="${model.canWrite()}">
                                                    <form method="post" action="${carlos:forHtmlAttribute(ctx)}/admin/AcknowledgeHrmAlert" class="d-inline">
                                                        <input type="hidden" name="alertId" value="${carlos:forHtmlAttribute(alert.id())}"/>
                                                        <input type="hidden" name="alertsPage" value="${carlos:forHtmlAttribute(model.alertsPage())}"/>
                                                        <button type="submit" class="btn btn-xs btn-sm btn-outline-danger">
                                                            <fmt:message key="hrm.admin.config.alert.acknowledge"/>
                                                        </button>
                                                    </form>
                                                </c:if>
                                            </td>
                                        </tr>
                                    </c:forEach>
                                </tbody>
                            </table>
                        </div>
                    </div>
                    <c:if test="${model.openAlertCount() gt model.openAlerts().size()}">
                        <nav id="hrmAlertsPager" class="card-footer d-flex gap-2" aria-label="<fmt:message key='dhdr.audit.pager.label'/>">
                            <c:if test="${model.alertsPage() gt 1}">
                                <a class="btn btn-sm btn-outline-secondary" rel="prev" href="${carlos:forHtmlAttribute(ctx)}/admin/ViewHrmConfig?alertsPage=${carlos:forUriComponent(model.alertsPage() - 1)}">
                                    <fmt:message key="dhdr.audit.pager.previous"/>
                                </a>
                            </c:if>
                            <c:if test="${model.lastAlertShown() lt model.openAlertCount()}">
                                <a class="btn btn-sm btn-outline-secondary" rel="next" href="${carlos:forHtmlAttribute(ctx)}/admin/ViewHrmConfig?alertsPage=${carlos:forUriComponent(model.alertsPage() + 1)}">
                                    <fmt:message key="dhdr.audit.pager.next"/>
                                </a>
                            </c:if>
                        </nav>
                    </c:if>
                </section>
            </c:if>

            <form id="hrmSftpConfigForm" method="post" action="${carlos:forHtmlAttribute(ctx)}/admin/SaveHrmConfig" autocomplete="off">
                <fieldset ${model.canWrite() ? '' : 'disabled'}>
                    <section class="card mb-3" aria-labelledby="hrmSftpEndpointHeading">
                        <div class="card-header">
                            <h2 id="hrmSftpEndpointHeading" class="h6 mb-0"><fmt:message key="hrm.admin.config.sftpHeading"/></h2>
                        </div>
                        <div class="card-body row g-3">
                            <div class="col-12">
                                <div class="form-check form-switch">
                                    <input id="hrm-enabled" name="enabled" value="true" type="checkbox" role="switch"
                                           class="form-check-input" ${vault.enabled() ? 'checked' : ''}/>
                                    <label class="form-check-label" for="hrm-enabled"><fmt:message key="hrm.admin.config.label.enabled"/></label>
                                </div>
                            </div>
                            <div class="col-md-6">
                                <label class="form-label" for="hrm-sftp-host"><fmt:message key="hrm.admin.config.label.sftpHost"/></label>
                                <input id="hrm-sftp-host" name="sftpHost" type="text" class="form-control form-control-sm"
                                       value="${carlos:forHtmlAttribute(vault.sftpHost())}" maxlength="255"/>
                            </div>
                            <div class="col-md-2">
                                <label class="form-label" for="hrm-sftp-port"><fmt:message key="hrm.admin.config.label.sftpPort"/></label>
                                <input id="hrm-sftp-port" name="sftpPort" type="number" min="1" max="65535" class="form-control form-control-sm"
                                       value="${carlos:forHtmlAttribute(vault.sftpPort())}"/>
                            </div>
                            <div class="col-md-4">
                                <label class="form-label" for="hrm-sftp-username"><fmt:message key="hrm.admin.config.label.sftpUsername"/></label>
                                <input id="hrm-sftp-username" name="sftpUsername" type="text" class="form-control form-control-sm"
                                       value="${carlos:forHtmlAttribute(vault.sftpUsername())}" maxlength="128"/>
                            </div>
                            <div class="col-md-4">
                                <label class="form-label" for="hrm-remote-dir"><fmt:message key="hrm.admin.config.label.remoteDirectory"/></label>
                                <input id="hrm-remote-dir" name="remoteDirectory" type="text" class="form-control form-control-sm"
                                       value="${carlos:forHtmlAttribute(vault.remoteDirectory())}" maxlength="255"/>
                            </div>
                            <div class="col-md-4">
                                <label class="form-label" for="hrm-poll-interval"><fmt:message key="hrm.admin.config.label.pollInterval"/></label>
                                <input id="hrm-poll-interval" name="pollIntervalMinutes" type="number" min="30" max="1440"
                                       class="form-control form-control-sm" value="${carlos:forHtmlAttribute(vault.pollIntervalMinutes())}"/>
                            </div>
                            <div class="col-md-4">
                                <label class="form-label" for="hrm-demo-mode"><fmt:message key="hrm.admin.config.label.demoMatchingMode"/></label>
                                <select id="hrm-demo-mode" name="demoMatchingMode" class="form-select form-select-sm">
                                    <option value="FOUR_WAY" ${vault.demoMatchingMode() eq 'FOUR_WAY' ? 'selected' : ''}>
                                        <fmt:message key="hrm.admin.config.matchingMode.fourWay"/>
                                    </option>
                                    <option value="TWO_WAY" ${vault.demoMatchingMode() eq 'TWO_WAY' ? 'selected' : ''}>
                                        <fmt:message key="hrm.admin.config.matchingMode.twoWay"/>
                                    </option>
                                </select>
                            </div>
                            <div class="col-md-4">
                                <label class="form-label" for="hrm-outage-threshold"><fmt:message key="hrm.admin.config.label.outageThreshold"/></label>
                                <input id="hrm-outage-threshold" name="outageAlertThreshold" type="number" min="1" max="100"
                                       class="form-control form-control-sm" value="${carlos:forHtmlAttribute(vault.outageAlertThreshold())}"/>
                            </div>
                            <div class="col-md-4">
                                <label class="form-label" for="hrm-max-size"><fmt:message key="hrm.admin.config.label.maxFileSizeBytes"/></label>
                                <input id="hrm-max-size" name="maxFileSizeBytes" type="number" min="1048576" max="26214400"
                                       class="form-control form-control-sm" value="${carlos:forHtmlAttribute(vault.maxFileSizeBytes())}"/>
                            </div>
                            <div class="col-md-4 d-flex align-items-end">
                                <div class="form-check">
                                    <input id="hrm-delete-remote" name="deleteRemoteAfterCommit" value="true" type="checkbox"
                                           class="form-check-input" aria-describedby="hrm-delete-remote-help"
                                           ${vault.deleteRemoteAfterCommit() ? 'checked' : ''}/>
                                    <label class="form-check-label" for="hrm-delete-remote"><fmt:message key="hrm.admin.config.label.deleteRemote"/></label>
                                    <div id="hrm-delete-remote-help" class="form-text"><fmt:message key="hrm.admin.config.help.deleteRemote"/></div>
                                </div>
                            </div>
                            <div class="col-md-6">
                                <label class="form-label" for="hrm-host-fp"><fmt:message key="hrm.admin.config.label.hostKeyFingerprint"/></label>
                                <input id="hrm-host-fp" name="hostKeyFingerprint" type="text" class="form-control form-control-sm"
                                       value="${carlos:forHtmlAttribute(vault.hostKeyFingerprint())}" maxlength="128"/>
                            </div>
                            <div class="col-md-6">
                                <label class="form-label" for="hrm-known-hosts"><fmt:message key="hrm.admin.config.label.knownHostsEntry"/></label>
                                <textarea id="hrm-known-hosts" name="knownHostsEntry" rows="2" class="form-control form-control-sm"
                                          placeholder="host ssh-ed25519 AAAA..."></textarea>
                                <div class="form-check mt-1">
                                    <input id="hrm-clear-known-hosts" name="clearKnownHosts" value="true" type="checkbox" class="form-check-input"/>
                                    <label class="form-check-label small" for="hrm-clear-known-hosts"><fmt:message key="hrm.admin.config.label.clearKnownHosts"/></label>
                                </div>
                            </div>
                        </div>
                    </section>

                    <section class="card mb-3" aria-labelledby="hrmSecretsHeading">
                        <div class="card-header">
                            <h2 id="hrmSecretsHeading" class="h6 mb-0"><fmt:message key="hrm.admin.config.secretsHeading"/></h2>
                        </div>
                        <div class="card-body row g-3">
                            <p class="small text-muted mb-0"><fmt:message key="hrm.admin.config.secretsHelp"/></p>
                            <div class="col-12">
                                <label class="form-label" for="hrm-ssh-key"><fmt:message key="hrm.admin.config.label.sshPrivateKey"/></label>
                                <textarea id="hrm-ssh-key" name="sshPrivateKeyPem" rows="4" class="form-control form-control-sm font-monospace"
                                          autocomplete="off"></textarea>
                            </div>
                            <div class="col-md-6">
                                <label class="form-label" for="hrm-ssh-pass"><fmt:message key="hrm.admin.config.label.sshPassphrase"/></label>
                                <input id="hrm-ssh-pass" name="sshPassphrase" type="password" class="form-control form-control-sm"
                                       value="" autocomplete="new-password"/>
                                <div class="form-check mt-1">
                                    <input id="hrm-clear-pass" name="clearSshPassphrase" value="true" type="checkbox" class="form-check-input"/>
                                    <label class="form-check-label small" for="hrm-clear-pass"><fmt:message key="hrm.admin.config.label.clearPassphrase"/></label>
                                </div>
                            </div>
                            <div class="col-md-6">
                                <label class="form-label" for="hrm-aes-key"><fmt:message key="hrm.admin.config.label.aesKey"/></label>
                                <input id="hrm-aes-key" name="aesDecryptionKeyHex" type="password" class="form-control form-control-sm font-monospace"
                                       value="" maxlength="32" autocomplete="new-password"/>
                            </div>
                        </div>
                    </section>

                    <c:if test="${model.canWrite()}">
                        <div class="mb-4">
                            <button type="submit" class="btn btn-primary btn-sm">
                                <fmt:message key="hrm.admin.config.saveButton"/>
                            </button>
                        </div>
                    </c:if>
                </fieldset>
            </form>

            <section class="card mb-3" aria-labelledby="hrmPollHistoryHeading">
                <div class="card-header">
                    <h2 id="hrmPollHistoryHeading" class="h6 mb-0"><fmt:message key="hrm.admin.config.pollHistoryHeading"/></h2>
                </div>
                <div class="card-body p-0">
                    <c:choose>
                        <c:when test="${empty model.recentRuns()}">
                            <p class="small text-muted p-3 mb-0"><fmt:message key="hrm.admin.config.noPollRuns"/></p>
                        </c:when>
                        <c:otherwise>
                            <div class="table-responsive">
                                <table class="table table-sm table-striped mb-0">
                                    <thead>
                                        <tr>
                                            <th>ID</th>
                                            <th><fmt:message key="hrm.admin.config.run.trigger"/></th>
                                            <th><fmt:message key="hrm.admin.config.run.startedAt"/></th>
                                            <th><fmt:message key="hrm.admin.config.run.status"/></th>
                                            <th><fmt:message key="hrm.admin.config.run.counts"/></th>
                                            <th><fmt:message key="hrm.admin.config.run.error"/></th>
                                        </tr>
                                    </thead>
                                    <tbody>
                                        <c:forEach var="run" items="${model.recentRuns()}">
                                            <tr>
                                                <td><carlos:encode value="${run.id()}"/></td>
                                                <td><carlos:encode value="${run.triggerType()}"/></td>
                                                <td><carlos:encode value="${run.startedAtDisplay()}"/></td>
                                                <td><carlos:encode value="${run.status()}"/></td>
                                                <td>
                                                    <carlos:encode value="${run.filesDiscovered()}"/> /
                                                    <carlos:encode value="${run.filesIngested()}"/> /
                                                    <carlos:encode value="${run.filesDuplicate()}"/> /
                                                    <carlos:encode value="${run.filesFailed()}"/>
                                                </td>
                                                <td><carlos:encode value="${run.errorCategory()}"/></td>
                                            </tr>
                                        </c:forEach>
                                    </tbody>
                                </table>
                            </div>
                        </c:otherwise>
                    </c:choose>
                </div>
            </section>
        </c:otherwise>
    </c:choose>
</main>
</body>
</html>
