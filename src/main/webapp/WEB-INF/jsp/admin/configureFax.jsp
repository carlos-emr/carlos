<%--

    Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
    Copyright (c) 2017-2024. Juno EMR. All Rights Reserved.
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.

    This software is published under the GPL GNU General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU General Public License
    as published by the Free Software Foundation; either version 3
    of the License, or (at your option) any later version.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
    GNU General Public License for more details.

    You should have received a copy of the GNU General Public License
    along with this program; if not, write to the Free Software
    Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.

    Originally written for the Department of Family Medicine, McMaster University.
    Portions contributed by Juno EMR.
    Now maintained by the CARLOS EMR Project.
    https://github.com/carlos-emr/carlos

--%>

<%--
/**
 * Fax Gateway Configuration Administration Interface
 *
 * <p><strong>Purpose:</strong> Provides admin UI for configuring fax provider accounts,
 * scheduler health monitoring, and gateway enable/disable controls.</p>
 *
 * <p><strong>Features:</strong></p>
 * <ul>
 *   <li>SRFax direct API account setup with per-field guidance (account number vs. login
 *       email, sender/notification email, 10-digit fax number, password mask sentinel)</li>
 *   <li>"Test SRFax connection" probe (read-only inbox call with the values as entered) so a
 *       wrong account number or password is reported before saving</li>
 *   <li>Real-time scheduler health status polling</li>
 *   <li>Encrypted credential storage with auto-migration from legacy plain text</li>
 *   <li>Only SRFax accounts are editable</li>
 *   <li>Unsaved changes warning on page navigation</li>
 * </ul>
 *
 * <p><strong>Security:</strong> Requires `_admin.fax` write privilege for configuration;
 * `_admin.fax.restart` read/write for scheduler controls.</p>
 *
 * <p><strong>Parameters:</strong> {@code faxAccountId}, see {@code ConfigureFaxController.show}. The page draws a
 * {@code FaxAccountsViewModel}.</p>
 *
 * @since 2014-08-29 (original), 2026-02-11 (multi-provider refactor), 2026-09-03 (SRFax setup clarity + connection test)
 */
--%>

<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<c:set var="ctx" value="${carlos:forHtmlAttribute(pageContext.request.contextPath)}"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${ctx}/images/favicon.ico"/>
    <title><fmt:message key="admin.configureFax.title"/></title>

    <meta name="viewport" content="width=device-width,initial-scale=1.0">

    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:stylesheet href="/css/fontawesome-all.min.css"/>

    <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery-compat.js" defer="defer"/>

    <style>
        body {
            background: #f8f9fc;
            color: #1f2937;
        }

        .fax-page {
            max-width: 1200px;
            margin: 24px auto;
            background: #ffffff;
            border: 1px solid #e5e7eb;
            border-radius: 12px;
            box-shadow: 0 8px 24px rgba(15, 23, 42, 0.08);
            padding: 20px 20px 12px;
        }

        .fax-section-title {
            color: #0d6efd;
            font-size: 1.15rem;
            font-weight: 600;
            border-bottom: 1px solid #e5e7eb;
            padding-bottom: 8px;
            margin-bottom: 16px;
        }

        .fax-card {
            border: 1px solid #e6e9ef;
            border-radius: 10px;
            background: #fbfcfe;
            padding: 14px;
            margin-bottom: 14px;
        }

        .fax-muted {
            color: #6b7280;
            font-size: 12px;
        }

        #submit.btn {
            background: #0d6efd;
            color: #fff;
            border-color: #0d6efd;
        }

        #submit.btn:disabled {
            background: #9ec5fe;
            border-color: #9ec5fe;
            color: #fff;
        }

        #msg.alert {
            margin-top: 14px;
            border-radius: 8px;
            font-weight: 500;
        }

        .status-label {
            font-weight: 600;
            min-width: 175px;
            display: inline-block;
        }
    </style>

    <fmt:message key="admin.configureFax.saved" var="configureFaxSaved"/>
    <fmt:message key="admin.configureFax.saveProblem" var="configureFaxSaveProblem"/>
    <fmt:message key="admin.configureFax.saveFailed" var="configureFaxSaveFailed"/>
    <fmt:message key="admin.configureFax.never" var="configureFaxNever"/>
    <fmt:message key="admin.configureFax.none" var="configureFaxNone"/>
    <fmt:message key="admin.configureFax.unknown" var="configureFaxUnknown"/>
    <fmt:message key="admin.configureFax.unableRetrieve" var="configureFaxUnableRetrieve"/>
    <fmt:message key="admin.configureFax.restartFailed" var="configureFaxRestartFailed"/>
    <fmt:message key="admin.configureFax.unsavedChangesPrompt" var="configureFaxUnsavedChanges"/>
    <fmt:message key="admin.configureFax.testConnectionTesting" var="configureFaxTestConnectionTesting"/>
    <fmt:message key="admin.configureFax.testConnectionFailed" var="configureFaxTestConnectionFailed"/>
    <carlos:script src="/js/configureFax.js" defer="defer"
            data-test-url="${pageContext.request.contextPath}/admin/TestFaxConnection"
            data-status-url="${pageContext.request.contextPath}/admin/FaxSchedulerStatus"
            data-restart-url="${pageContext.request.contextPath}/admin/RestartFaxScheduler"
            data-pending-url="${pageContext.request.contextPath}/admin/PendingIncomingFaxes"
            data-saved="${configureFaxSaved}"
            data-save-problem="${configureFaxSaveProblem}"
            data-save-failed="${configureFaxSaveFailed}"
            data-never="${configureFaxNever}"
            data-none="${configureFaxNone}"
            data-unknown="${configureFaxUnknown}"
            data-unable-retrieve="${configureFaxUnableRetrieve}"
            data-restart-failed="${configureFaxRestartFailed}"
            data-unsaved-changes-prompt="${configureFaxUnsavedChanges}"
            data-test-connection-testing="${configureFaxTestConnectionTesting}"
            data-test-connection-failed="${configureFaxTestConnectionFailed}"/>

</head>


<body>
<jsp:include page="/WEB-INF/jsp/includes/spinner.jspf" flush="true"/>
<div class="container-fluid fax-page">
    <%-- A real action URL is required for CSRFGuard to inject the CSRF-TOKEN input into this
         form (action-less forms are skipped; see CLAUDE.md "CSRF Token Bootstrapping"). The
         form is submitted via $.ajax serialize(), never natively. --%>
    <form id="configFrm" method="post" action="${ctx}/admin/ConfigureFax">

        <!-- Scheduler Health Status - Top of Page -->
        <c:if test="${page.maySeeScheduler}">
            <div class="row">
                <div class="col-md-12">
                    <legend class="fax-section-title"><i class="fas fa-heartbeat"></i> <fmt:message key="admin.configureFax.schedulerHealth"/></legend>
                    <small class="fax-muted" style="display: block; margin-bottom: 12px;">
                        <fmt:message key="admin.configureFax.schedulerHealthHelp"/>
                    </small>
                </div>
                <div class="col-md-12" style="display: inline-flex; gap: 6px; align-items: baseline;">
                    <label class="status-label"><i class="fas fa-heartbeat"></i> <fmt:message key="admin.configureFax.schedulerStatus"/>:</label><label id="faxStatusDetails"></label>
                </div>
                <div class="col-md-12" style="display: inline-flex; gap: 6px; align-items: baseline;">
                    <label class="status-label"><i class="fas fa-clock"></i> <fmt:message key="admin.configureFax.lastPollCycle"/>:</label><label id="faxLastRunDetails"><fmt:message key="admin.configureFax.never"/></label>
                    <small class="fax-muted" style="margin-left: 8px;"><fmt:message key="admin.configureFax.schedulerRanHelp"/></small>
                </div>
                <div class="col-md-12" style="display: inline-flex; gap: 6px; align-items: baseline;">
                    <label class="status-label"><i class="fas fa-exclamation-triangle"></i> <fmt:message key="admin.configureFax.lastSchedulerError"/>:</label><label id="faxLastErrorDetails"><fmt:message key="admin.configureFax.none"/></label>
                </div>
                <div class="col-md-12" style="margin-bottom: 20px;">
                    <button id="restartFaxSchedulerBtn" class="btn btn-warning" type="button" disabled>
                        <i class="fas fa-sync-alt"></i> <fmt:message key="admin.configureFax.restartScheduler"/>
                    </button>
                </div>
            </div>
        </c:if>

        <!-- Pending Incoming Faxes -->
            <div id="pendingFaxesSection" class="row" style="display:none;">
                <div class="col-md-12">
                    <legend class="fax-section-title">
                        <i class="fas fa-inbox"></i> <fmt:message key="admin.configureFax.pendingIncomingFaxes"/>
                        <span id="pendingFaxBadge" class="badge bg-warning text-dark" style="display:none; font-size: 12px; vertical-align: middle; margin-left: 8px;"></span>
                    </legend>
                    <small class="fax-muted" style="display: block; margin-bottom: 12px;">
                        <fmt:message key="admin.configureFax.pendingIncomingHelp"/>
                    </small>
                </div>
                <div class="col-md-12">
                    <div id="pendingFaxesUnavailable" class="alert alert-warning" role="status" style="display:none;">
                        <fmt:message key="admin.configureFax.pendingIncomingUnavailable"/>
                    </div>
                    <div id="pendingFaxesNone" style="display:none; margin-bottom: 14px;">
                        <span style="color: #059669;"><i class="fas fa-check-circle"></i> <fmt:message key="admin.configureFax.allImported"/></span>
                    </div>
                    <table id="pendingFaxesTable" class="table table-striped table-sm" style="display:none; margin-bottom: 14px;">
                        <thead>
                            <tr>
                                <th><fmt:message key="admin.configureFax.table.filename"/></th>
                                <th><fmt:message key="admin.configureFax.table.size"/></th>
                                <th><fmt:message key="admin.configureFax.table.downloaded"/></th>
                                <th><fmt:message key="admin.configureFax.table.account"/></th>
                            </tr>
                        </thead>
                        <tbody id="pendingFaxesTableBody"></tbody>
                    </table>
                </div>
            </div>

        <c:if test="${not empty page.retired}">
            <section class="alert alert-warning" id="faxMigration" aria-labelledby="faxMigrationTitle">
                <h5 id="faxMigrationTitle"><fmt:message key="admin.configureFax.migration.title"/></h5>
                <p><fmt:message key="admin.configureFax.migration.help"/></p>
                <table class="table table-sm">
                    <thead><tr>
                        <th scope="col"><fmt:message key="admin.configureFax.migration.id"/></th>
                        <th scope="col"><fmt:message key="admin.configureFax.migration.waiting"/></th>
                        <th scope="col"><fmt:message key="admin.configureFax.migration.unconfirmed"/></th>
                        <th scope="col"><fmt:message key="admin.configureFax.migration.errors"/></th>
                        <th scope="col"><fmt:message key="admin.configureFax.migration.unknownDirection"/></th>
                        <th scope="col"><fmt:message key="admin.configureFax.migration.files"/></th>
                    </tr></thead>
                    <tbody>
                    <c:forEach items="${page.retired}" var="retired">
                        <tr data-account-id="${carlos:forHtmlAttribute(retired.accountId)}">
                            <th scope="row"><carlos:encode value="${retired.accountId}"/></th>
                            <td><carlos:encode value="${retired.work.waiting}"/></td>
                            <td><carlos:encode value="${retired.work.unconfirmed}"/></td>
                            <td><carlos:encode value="${retired.work.errors}"/></td>
                            <td><carlos:encode value="${retired.work.unknownDirectionErrors}"/></td>
                            <td><c:choose><c:when test="${retired.pendingFiles eq null}"><fmt:message key="admin.configureFax.migration.unavailable"/></c:when><c:otherwise><carlos:encode value="${retired.pendingFiles}"/></c:otherwise></c:choose></td>
                        </tr>
                    </c:forEach>
                    </tbody>
                </table>
            </section>
        </c:if>

        <c:if test="${not empty page.accounts}">
        <div class="d-flex flex-wrap gap-2 mb-3" id="faxAccountPicker">
            <c:forEach items="${page.accounts}" var="choice">
                <a class="btn btn-outline-secondary" href="?faxAccountId=${carlos:forUriComponent(choice.id)}">
                    <carlos:encode value="${choice.name}"/>
                    (<carlos:encode value="${choice.faxNumber}"/>)
                </a>
            </c:forEach>
            <a id="addFaxAccount" class="btn btn-outline-primary" href="?faxAccountId=-1"><fmt:message key="admin.configureFax.addAccount"/></a>
        </div>
        </c:if>

        <!-- Fax Gateway Configuration -->
        <div class="row">
            <div class="col-md-12">
                <legend class="fax-section-title"><i class="fas fa-satellite-dish"></i> <fmt:message key="admin.configureFax.gatewayConfiguration"/></legend>

                <c:forEach items="${page.failures}" var="failure">
                <div class="alert alert-warning fax-poll-failure" role="status" data-account-id="${carlos:forHtmlAttribute(failure.accountId)}">
                    <fmt:message key="admin.configureFax.pollingFailed" var="pollingFailureMessage">
                        <fmt:param value="${failure.account}"/>
                    </fmt:message>
                    <strong><carlos:encode value="${pollingFailureMessage}"/></strong>
                    <p class="mb-1"><fmt:message key="admin.configureFax.pollingFailureHelp"/></p>
                    <dl class="mb-0">
                        <dt><fmt:message key="admin.configureFax.pollingFailureAttempts"/></dt>
                        <dd class="fax-poll-attempts"><carlos:encode value="${failure.attempts}"/></dd>
                        <dt><fmt:message key="admin.configureFax.pollingFailureSince"/></dt>
                        <dd><fmt:formatDate value="${failure.since}" type="both"/></dd>
                        <dt><fmt:message key="admin.configureFax.pollingNextRetry"/></dt>
                        <dd class="fax-poll-next-retry"><fmt:formatDate value="${failure.nextRetry}" type="both"/></dd>
                    </dl>
                </div>
                </c:forEach>

                <div class="row fax-card">
                    <div class="col-md-12">
                        <input type="hidden" name="providerType" value="SRFAX"/>
                        <div id="srfaxUrlInfo">
                            <div class="row">
                                <div class="col-md-12">
                                    <h6 style="color: #0d6efd; margin-top: 12px; margin-bottom: 8px;"><fmt:message key="admin.configureFax.srfaxApiEndpoint"/></h6>
                                    <label><i class="fas fa-link"></i> <fmt:message key="admin.configureFax.apiUrl"/></label>
                                    <input class="form-control" type="text" readonly
                                           value="${carlos:forHtmlAttribute(page.apiUrl)}"
                                           style="background: #f3f4f6; color: #6b7280; cursor: not-allowed;"/>
                                    <small class="fax-muted"><i class="fas fa-lock"></i> <fmt:message key="admin.configureFax.defaultEndpointHelp"/></small>
                                </div>
                            </div>
                        </div>

                        <!-- SRFax Account Credentials (always shown). Field names/ids are a stable
                             contract for scripts/e2e/fax/lib.js and the Playwright checks: do not
                             rename faxUser / faxPassword / faxNumber / senderEmail / accountName. -->
                        <div class="row">
                            <div class="col-md-12">
                                <h6 style="color: #0d6efd; margin-top: 12px; margin-bottom: 8px;"><fmt:message key="admin.configureFax.srfaxAccountCredentials"/></h6>
                                <div id="srfaxWhatYouNeed" class="fax-muted" style="margin-bottom: 12px;">
                                    <div style="margin-bottom: 4px;"><fmt:message key="admin.configureFax.srfaxAccountCredentialsHelp"/></div>
                                    <div><i class="fas fa-info-circle"></i> <strong><fmt:message key="admin.configureFax.whatYouNeedTitle"/></strong></div>
                                    <ul style="margin: 4px 0 6px 18px; padding-left: 0;">
                                        <li><fmt:message key="admin.configureFax.whatYouNeedAccountNumber"/></li>
                                        <li><fmt:message key="admin.configureFax.whatYouNeedPassword"/></li>
                                        <li><fmt:message key="admin.configureFax.whatYouNeedFaxNumber"/></li>
                                    </ul>
                                    <div><i class="fas fa-envelope"></i> <fmt:message key="admin.configureFax.whatYouNeedEmailNote"/></div>
                                </div>
                            </div>
                            <div class="col-md-6">
                                <label for="faxUser"><i class="fas fa-hashtag"></i> <fmt:message key="admin.configureFax.srfaxAccountNumber"/></label>
                                <input class="form-control" type="text" id="faxUser" name="faxUser"
                                       inputmode="numeric" autocomplete="off"
                                       placeholder="<fmt:message key='admin.configureFax.srfaxAccountNumberPlaceholder'/>"
                                       value="${carlos:forHtmlAttribute(page.account.faxUser)}"/>
                                <small class="fax-muted"><fmt:message key="admin.configureFax.srfaxAccountNumberHelp"/></small>
                                <input type="hidden" id="id" name="id" value="${carlos:forHtmlAttribute(page.account.id)}"/>
                            </div>
                            <div class="col-md-6">
                                <label for="faxPasswd"><i class="fas fa-key"></i> <fmt:message key="admin.configureFax.srfaxPassword"/></label>
                                <input class="form-control" type="password" id="faxPasswd" name="faxPassword"
                                       autocomplete="new-password"
                                       value="${carlos:forHtmlAttribute(page.account.password)}"/>
                                <small class="fax-muted"><fmt:message key="admin.configureFax.srfaxPasswordHelp"/></small>
                            </div>
                        </div>

                        <!-- Account Details -->
                        <div class="row">
                            <div class="col-md-6">
                                <label for="faxNumber"><i class="fas fa-fax"></i> <fmt:message key="admin.configureFax.faxNumber"/></label>
                                <input class="form-control" type="text" id="faxNumber" name="faxNumber"
                                       inputmode="tel" autocomplete="off"
                                       placeholder="<fmt:message key='admin.configureFax.faxNumberPlaceholder'/>"
                                       value="${carlos:forHtmlAttribute(page.account.faxNumber)}"/>
                                <small class="fax-muted"><fmt:message key="admin.configureFax.faxNumberHelp"/></small>
                            </div>
                            <div class="col-md-6">
                                <label for="senderEmail"><i class="fas fa-envelope"></i> <fmt:message key="admin.configureFax.senderEmail"/></label>
                                <input class="form-control" type="email" id="senderEmail" name="senderEmail"
                                       placeholder="<fmt:message key='admin.configureFax.senderEmailPlaceholder'/>"
                                       value="${carlos:forHtmlAttribute(page.account.senderEmail)}"/>
                                <small class="fax-muted"><fmt:message key="admin.configureFax.senderEmailHelp"/></small>
                            </div>
                        </div>
                        <div class="row">
                            <div class="col-md-6">
                                <label><fmt:message key="admin.configureFax.inboxQueue"/></label>
                                <input class="form-control" type="text" readonly
                                       value="${carlos:forHtmlAttribute(page.account.queueName)}"
                                       style="background: #f3f4f6; color: #6b7280; cursor: not-allowed;"/>
                                <input type="hidden" name="inboxQueue" value="${carlos:forHtmlAttribute(page.account.queue)}"/>
                                <small class="fax-muted"><fmt:message key="admin.configureFax.inboxQueueHelp"/></small>
                            </div>
                            <div class="col-md-6">
                                <label for="accountName"><fmt:message key="admin.configureFax.accountName"/></label>
                                <input class="form-control" type="text" name="accountName" id="accountName"
                                       placeholder="<fmt:message key='admin.configureFax.accountNamePlaceholder'/>"
                                       value="${carlos:forHtmlAttribute(page.account.name)}"/>
                                <small class="fax-muted"><fmt:message key="admin.configureFax.accountNameHelp"/></small>
                            </div>
                        </div>

                        <!-- Enable/Disable Toggle -->
                        <div class="row">
                            <div class="col-md-6">
                                <label><fmt:message key="admin.configureFax.enableFaxGateway"/></label>
                                <div class="form-check form-check-inline">
                                    <input class="form-check-input" type="radio" id="on" name="active" value="true" ${page.account.active ? 'checked' : ''} />
                                    <label class="form-check-label" for="on"><fmt:message key="admin.configureFax.enabled"/></label>
                                </div>
                                <div class="form-check form-check-inline">
                                    <input class="form-check-input" type="radio" id="of" name="active" value="false" ${page.account.active ? '' : 'checked'} />
                                    <label class="form-check-label" for="of"><fmt:message key="admin.configureFax.disabled"/></label>
                                </div>
                                <input type="hidden" id="activeState" name="activeState" value="${carlos:forHtmlAttribute(page.account.active)}"/>
                                <br/>
                                <small class="fax-muted"><i class="fas fa-info-circle"></i> <fmt:message key="admin.configureFax.toggleGatewayHelp"/></small>
                            </div>
                            <div class="col-md-6">
                                <label>
                                    <input type="checkbox" id="downloadCheckbox" ${page.account.download ? 'checked' : ''} />
                                    <fmt:message key="admin.configureFax.pollIncomingFaxes"/>
                                </label>
                                <input type="radio" id="download_on" name="download" value="true" style="display:none;" ${page.account.download ? 'checked' : ''} />
                                <input type="radio" id="download_of" name="download" value="false" style="display:none;" ${page.account.download ? '' : 'checked'} />
                                <input type="hidden" id="downloadState" name="downloadState" value="${carlos:forHtmlAttribute(page.account.download)}"/>
                                <br/>
                                <small class="fax-muted"><i class="fas fa-info-circle"></i> <fmt:message key="admin.configureFax.downloadHelp"/></small>
                            </div>
                        </div>

                    </div>
                </div>
            </div>
        </div>

        <div class="row" style="align-items: center; gap: 12px; padding-left: 12px;">
            <button id="testSrfaxConnectionBtn" class="btn btn-outline-primary" type="button" style="width: auto;">
                <i class="fas fa-plug"></i> <fmt:message key="admin.configureFax.testConnection"/>
            </button>
            <input class="btn btn-primary" id="submit" type="submit" disabled style="width: auto;" value="<fmt:message key='admin.configureFax.saveConfiguration'/>"/>
            <small class="fax-muted" style="display: inline-block; line-height: 30px; width: auto;">
                <i class="fas fa-info-circle"></i> <fmt:message key="admin.configureFax.unsavedChanges"/>
            </small>
        </div>
        <div class="row" style="padding-left: 12px;">
            <div id="testConnectionResult" role="status" aria-live="polite" style="display:none; margin-top: 8px; font-weight: 500;"></div>
            <small class="fax-muted"><fmt:message key="admin.configureFax.testConnectionHelp"/></small>
        </div>
    </form>

    <div id="msg" class="row alert" role="alert" style="display:none;">
    </div>
</div>    <!-- end container -->


</body>
</html>
