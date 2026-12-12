<%--

    Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
    Copyright (c) 2017-2024. Juno EMR. All Rights Reserved.
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.

    This software is published under the GPL GNU General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU General Public License
    as published by the Free Software Foundation; either version 2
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
 * <p><strong>Parameters:</strong> None (uses session-based LoggedInInfo)</p>
 *
 * @since 2014-08-29 (original), 2026-02-11 (multi-provider refactor), 2026-09-03 (SRFax setup clarity + connection test)
 */
--%>

<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>

<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_admin.fax" rights="w" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_admin.fax");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>

<%@page import="io.github.carlos_emr.carlos.commn.model.FaxConfig" %>
<%@page import="io.github.carlos_emr.carlos.commn.dao.QueueDao" %>
<%@page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>

<%@page import="java.util.List" %>
<%@page import="java.util.HashMap" %>
<%@page import="java.util.Map" %>
<%@page import="org.apache.commons.lang3.StringUtils" %>
<%@ page import="io.github.carlos_emr.carlos.managers.FaxManager" %>
<%@ page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@ page import="io.github.carlos_emr.carlos.fax.provider.SRFaxProviderClient" %>
<%@ page import="io.github.carlos_emr.carlos.fax.admin.ConfigureFax2Action" %>
<%@ page import="io.github.carlos_emr.carlos.fax.core.FaxImporter" %>

<%
    // Declare Java variables at page scope before any HTML/JavaScript
    LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
    FaxManager faxManager = SpringUtils.getBean(FaxManager.class);
    List<FaxConfig> allAccounts = faxManager.getFaxConfigurationAccounts(loggedInInfo);
    List<FaxConfig> faxConfigList = io.github.carlos_emr.carlos.fax.provider.FaxRouting.supportedAccounts(allAccounts);

    String requestedAccount = request.getParameter("faxAccountId");
    FaxConfig selectedAccount = null;
    if (requestedAccount == null) {
        if (!faxConfigList.isEmpty()) selectedAccount = faxConfigList.get(0);
    } else if (!"-1".equals(requestedAccount)) {
        for (FaxConfig available : faxConfigList) {
            if (String.valueOf(available.getId()).equals(requestedAccount)) selectedAccount = available;
        }
        if (selectedAccount == null) {
            response.sendError(400);
            return;
        }
    }

    QueueDao queueDao = SpringUtils.getBean(QueueDao.class);
    HashMap<Integer,String> queueMap = queueDao.getHashMapOfQueues();
    // Default to the first available queue (typically "default", id=1)
    Integer defaultQueueId = queueMap.isEmpty() ? 1 : queueMap.keySet().iterator().next();
%>

<!DOCTYPE html>
<html>
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="admin.configureFax.title"/></title>

    <meta name="viewport" content="width=device-width,initial-scale=1.0">

    <link rel="stylesheet" href="<%=request.getContextPath() %>/library/bootstrap/5.3.8/css/bootstrap.min.css" type="text/css">
    <link rel="stylesheet" href="<%=request.getContextPath() %>/css/fontawesome-all.min.css" type="text/css">

    <script type="text/javascript" src="<%=request.getContextPath() %>/library/jquery/jquery-3.7.1.min.js"></script>
    <script src="<%=request.getContextPath() %>/library/jquery/jquery-compat.js"></script>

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

    <script type="text/javascript">
        const configureFaxSaved = "<fmt:message key='admin.configureFax.saved'/>";
        const configureFaxSaveProblem = "<fmt:message key='admin.configureFax.saveProblem'/>";
        const configureFaxSaveFailed = "<fmt:message key='admin.configureFax.saveFailed'/>";
        const configureFaxNever = "<fmt:message key='admin.configureFax.never'/>";
        const configureFaxNone = "<fmt:message key='admin.configureFax.none'/>";
        const configureFaxUnknown = "<fmt:message key='admin.configureFax.unknown'/>";
        const configureFaxUnableRetrieve = "<fmt:message key='admin.configureFax.unableRetrieve'/>";
        const configureFaxRestartFailed = "<fmt:message key='admin.configureFax.restartFailed'/>";
        const configureFaxUnsavedChanges = "<fmt:message key='admin.configureFax.unsavedChangesPrompt'/>";
        const configureFaxTestConnectionTesting = "<fmt:message key='admin.configureFax.testConnectionTesting'/>";
        const configureFaxTestConnectionFailed = "<fmt:message key='admin.configureFax.testConnectionFailed'/>";
        // Warn user if they try to leave with unsaved changes
        window.addEventListener('beforeunload', function (e) {
            if (!$("#submit").prop("disabled")) {
                e.preventDefault();
                e.returnValue = ''; // Chrome requires returnValue to be set
                return configureFaxUnsavedChanges;
            }
        });

        // Clear the unsaved changes flag after successful save
        var originalAjaxSuccess = function(data) {
            if (data.success) {
                $("#submit").prop("disabled", true); // Re-disable submit button after save
                if (data.accountId && $("#id").val() === "-1") {
                    // Further edits target the newly created row, even after a reload.
                    $("#id").val(String(data.accountId));
                    const target = new URL(window.location.href);
                    target.searchParams.set("faxAccountId", String(data.accountId));
                    history.replaceState(null, "", target);
                }
                $("#msg").text(data.message || configureFaxSaved);
                $("#msg").removeClass('alert-danger');
                $("#msg").addClass('alert-success');
                $("#msg").show();
            } else {
                $("#msg").text(data.message || configureFaxSaveProblem);
                $("#msg").removeClass('alert-success');
                $("#msg").addClass('alert-danger');
                $("#msg").show();
            }
        };

        $(document).ready(function () {
            // Track every edit, including paste and edits after the first successful save.
            $("#configFrm").on("input change", "input:not([type=submit]), select", function () {
                $("#submit").prop("disabled", false);
            });

            $("#submit").click(function (e) {
                e.preventDefault();

                var url = "<carlos:encode value='<%= request.getContextPath() %>' context="javaScript"/>/admin/ManageFax?method=configure";
                var data = $("#configFrm").serialize();

                $.ajax({
                    url: url,
                    method: 'POST',
                    data: data,
                    dataType: "json",
                    success: originalAjaxSuccess,
                    error: function(jqXHR, textStatus, errorThrown) {
                        $("#msg").text(configureFaxSaveFailed + " " + (errorThrown || textStatus));
                        $("#msg").removeClass('alert-success');
                        $("#msg").addClass('alert-danger');
                        $("#msg").show();
                    }
                });

            });

            $("input[type='radio']").click(function () {
                $("#submit").prop("disabled", false);
                setState(this);
            });

            // Any edit to the credentials makes a displayed connection-test result stale.
            $("#faxUser, #faxPasswd").on("input change", invalidateTestConnectionResult);

            getFaxSchedularStatus();
            getPendingIncomingFaxes();

        });

        // "Test SRFax connection": POSTs the form values as entered (nothing is saved) to a
        // read-only provider probe so a wrong account number/password is reported right away
        // instead of surfacing later as a scheduler error. The form's hidden method=configure
        // entry is dropped before appending method=testConnection: with two "method" values
        // the server would read the first one and save instead of test.
        // A result is only meaningful for the exact credentials that were tested. Each click
        // takes a new sequence number; editing the account number or password bumps it and
        // hides the result, so a late callback for superseded values is dropped and a green
        // "successful" line can never sit beside credentials that were never verified.
        var testConnectionSeq = 0;

        function invalidateTestConnectionResult() {
            testConnectionSeq++;
            $("#testConnectionResult").hide().text("").removeClass("text-success text-danger text-muted");
            $("#testSrfaxConnectionBtn").prop("disabled", false);
        }

        function testSrfaxConnection() {
            var fields = $("#configFrm").serializeArray().filter(function (field) {
                return field.name !== "method";
            });
            fields.push({ name: "method", value: "testConnection" });

            var seq = ++testConnectionSeq;
            var resultEl = $("#testConnectionResult");
            // Show the aria-live region before writing to it so screen readers announce the
            // "Testing" text and the result that replaces it.
            resultEl.removeClass("text-success text-danger").addClass("text-muted")
                    .show().text(configureFaxTestConnectionTesting);
            $("#testSrfaxConnectionBtn").prop("disabled", true);

            $.ajax({
                url: "<carlos:encode value='<%= request.getContextPath() %>' context="javaScript"/>/admin/ManageFax",
                method: 'POST',
                data: $.param(fields),
                dataType: "json",
                success: function (data) {
                    if (seq !== testConnectionSeq) { return; } // credentials changed meanwhile
                    resultEl.removeClass("text-muted text-success text-danger")
                            .addClass(data.success ? "text-success" : "text-danger")
                            .text(data.message || (data.success ? "OK" : configureFaxTestConnectionFailed));
                },
                error: function (jqXHR, textStatus, errorThrown) {
                    if (seq !== testConnectionSeq) { return; }
                    resultEl.removeClass("text-muted text-success").addClass("text-danger")
                            .text(configureFaxTestConnectionFailed + " " + (errorThrown || textStatus));
                },
                complete: function () {
                    if (seq !== testConnectionSeq) { return; }
                    $("#testSrfaxConnectionBtn").prop("disabled", false);
                }
            });
        }

        function setState(elem) {
            // Update hidden state fields when radio buttons change
            if (elem.id.startsWith("download")) {
                $("#downloadState").val($(elem).val());
            } else {
                $("#activeState").val($(elem).val());
            }
        }

        function getFaxSchedularStatus() {
            $.ajax({
                url: "<carlos:encode value='<%= request.getContextPath() %>' context="javaScript"/>/admin/ManageFax",
                method: 'POST',
                data: 'method=getFaxSchedularStatus',
                success: function (data) {
                    $('#restartFaxSchedulerBtn').prop('disabled', data.isRunning);
                    $("#faxStatusDetails").text(data.faxSchedularStatus || configureFaxUnknown).css("color", data.isRunning ? "black" : "red");

                    var lastRunText = configureFaxNever;
                    if (data.lastSuccessfulRunEpochMs && data.lastSuccessfulRunEpochMs > 0) {
                        lastRunText = new Date(data.lastSuccessfulRunEpochMs).toLocaleString();
                    }
                    $("#faxLastRunDetails").text(lastRunText);
                    $("#faxLastErrorDetails").text(data.lastError && data.lastError.length > 0 ? data.lastError : configureFaxNone);
                    HideSpin();
                },
                error: function(jqXHR, textStatus, errorThrown) {
                    $("#faxStatusDetails").text(configureFaxUnableRetrieve).css("color", "red");
                    HideSpin();
                }
            });
        }

        function rebootFaxSchedular() {
            $.ajax({
                url: "<carlos:encode value='<%= request.getContextPath() %>' context="javaScript"/>/admin/ManageFax",
                method: 'POST',
                data: 'method=restartFaxScheduler',
                success: function (data) {
                    console.log("Fax scheduler restarted successfully");
                    ShowSpin(true);
                    setTimeout(getFaxSchedularStatus, 3000);
                },
                error: function(jqXHR, textStatus, errorThrown) {
                    $("#faxStatusDetails").text(configureFaxRestartFailed + " " + (errorThrown || textStatus)).css("color", "red");
                }
            });
        }

        function showPendingIncomingFaxes(data) {
            const hasFileList = data != null && Array.isArray(data.faxes);
            const files = hasFileList ? data.faxes : [];
            const complete = hasFileList && data.success === true && data.count === files.length;
            $("#pendingFaxesUnavailable").toggle(!complete);
            $("#pendingFaxesNone").toggle(complete && files.length === 0);
            $("#pendingFaxBadge").text(complete ? files.length : "").toggle(complete && files.length > 0);

            const tbody = $("#pendingFaxesTableBody").empty();
            $.each(files, function(i, fax) {
                const sizeKb = Math.round((fax.sizeBytes || 0) / 1024);
                const dateStr = fax.lastModifiedMs > 0 ? new Date(fax.lastModifiedMs).toLocaleString() : "Unknown";
                const row = $("<tr></tr>");
                row.append($("<td></td>").text(fax.fileName));
                row.append($("<td></td>").text(sizeKb + " KB"));
                row.append($("<td></td>").text(dateStr));
                row.append($("<td></td>").text("Config #" + fax.configId));
                tbody.append(row);
            });
            $("#pendingFaxesTable").toggle(files.length > 0);
            $("#pendingFaxesSection").show();
        }

        function getPendingIncomingFaxes() {
            $.ajax({
                url: "<carlos:encode value='<%= request.getContextPath() %>' context="javaScript"/>/admin/ManageFax",
                method: 'POST',
                data: 'method=getPendingIncomingFaxes',
                dataType: 'json',
                success: showPendingIncomingFaxes,
                error: function() { showPendingIncomingFaxes(null); }
            });
        }


    </script>

</head>


<body>
<jsp:include page="/WEB-INF/jsp/includes/spinner.jspf" flush="true"/>
<div class="container-fluid fax-page">
    <%-- A real action URL is required for CSRFGuard to inject the CSRF-TOKEN input into this
         form (action-less forms are skipped; see CLAUDE.md "CSRF Token Bootstrapping"). The
         form is submitted via $.ajax serialize(), never natively. --%>
    <form id="configFrm" method="post" action="<%= request.getContextPath() %>/admin/ManageFax">
        <input type="hidden" name="method" value="configure"/>

        <!-- Scheduler Health Status - Top of Page -->
        <security:oscarSec roleName="<%=roleName$%>" objectName="_admin.fax.restart" rights="r" reverse="<%=false%>">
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
                    <button id="restartFaxSchedulerBtn" class="btn btn-warning" type="button" onclick="rebootFaxSchedular()" disabled>
                        <i class="fas fa-sync-alt"></i> <fmt:message key="admin.configureFax.restartScheduler"/>
                    </button>
                </div>
            </div>
        </security:oscarSec>

        <!-- Pending Incoming Faxes -->
        <security:oscarSec roleName="<%=roleName$%>" objectName="_admin.fax" rights="r" reverse="<%=false%>">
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

        <%
            List<FaxImporter.BlockedAccount> blockedAccounts = SpringUtils.getBean(FaxImporter.class).blockedAccounts(allAccounts);
            if (!blockedAccounts.isEmpty()) {
        %>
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
                    <% for (FaxImporter.BlockedAccount blocked : blockedAccounts) { %>
                        <tr data-account-id="<carlos:encode value='<%= String.valueOf(blocked.accountId()) %>' context="htmlAttribute"/>">
                            <th scope="row"><carlos:encode value='<%= String.valueOf(blocked.accountId()) %>' context="html"/></th>
                            <td><carlos:encode value='<%= String.valueOf(blocked.work().waiting()) %>' context="html"/></td>
                            <td><carlos:encode value='<%= String.valueOf(blocked.work().unconfirmed()) %>' context="html"/></td>
                            <td><carlos:encode value='<%= String.valueOf(blocked.work().errors()) %>' context="html"/></td>
                            <td><carlos:encode value='<%= String.valueOf(blocked.work().unknownDirectionErrors()) %>' context="html"/></td>
                            <td><% if (blocked.pendingFiles() == null) { %><fmt:message key="admin.configureFax.migration.unavailable"/><% } else { %><carlos:encode value='<%= String.valueOf(blocked.pendingFiles()) %>' context="html"/><% } %></td>
                        </tr>
                    <% } %>
                    </tbody>
                </table>
            </section>
        <% } %>
        </security:oscarSec>

        <% if (!faxConfigList.isEmpty()) { %>
        <div class="d-flex flex-wrap gap-2 mb-3" id="faxAccountPicker">
            <% for (FaxConfig available : faxConfigList) { %>
                <a class="btn btn-outline-secondary" href="?faxAccountId=<carlos:encode value='<%= String.valueOf(available.getId()) %>' context="htmlAttribute"/>">
                    <carlos:encode value='<%= available.getAccountName() %>' context="html"/>
                    (<carlos:encode value='<%= available.getFaxNumber() %>' context="html"/>)
                </a>
            <% } %>
            <a id="addFaxAccount" class="btn btn-outline-primary" href="?faxAccountId=-1"><fmt:message key="admin.configureFax.addAccount"/></a>
        </div>
        <% } %>

        <!-- Fax Gateway Configuration -->
        <div class="row">
            <div class="col-md-12">
                <legend class="fax-section-title"><i class="fas fa-satellite-dish"></i> <fmt:message key="admin.configureFax.gatewayConfiguration"/></legend>

                <%
                    Map<Integer, FaxImporter.PollingFailure> pollingFailures = SpringUtils.getBean(FaxImporter.class).getPollingFailures();
                    for (FaxConfig account : faxConfigList) {
                        FaxImporter.PollingFailure failure = pollingFailures.get(account.getId());
                        if (account.isActive() && account.isDownload() && failure != null) {
                            String pollingAccountLabel = StringUtils.defaultIfBlank(account.getAccountName(), account.getFaxUser());
                            pollingAccountLabel = StringUtils.defaultIfBlank(pollingAccountLabel, String.valueOf(account.getId()));
                %>
                <div class="alert alert-warning fax-poll-failure" role="status" data-account-id="<%= account.getId() %>">
                    <fmt:message key="admin.configureFax.pollingFailed" var="pollingFailureMessage">
                        <fmt:param value="<%= pollingAccountLabel %>"/>
                    </fmt:message>
                    <strong><carlos:encode value="${pollingFailureMessage}"/></strong>
                    <p class="mb-1"><fmt:message key="admin.configureFax.pollingFailureHelp"/></p>
                    <dl class="mb-0">
                        <dt><fmt:message key="admin.configureFax.pollingFailureAttempts"/></dt>
                        <dd class="fax-poll-attempts"><%= failure.attempts() %></dd>
                        <dt><fmt:message key="admin.configureFax.pollingFailureSince"/></dt>
                        <dd><fmt:formatDate value="<%= java.util.Date.from(failure.firstFailure()) %>" type="both"/></dd>
                        <dt><fmt:message key="admin.configureFax.pollingNextRetry"/></dt>
                        <dd class="fax-poll-next-retry"><fmt:formatDate value="<%= java.util.Date.from(failure.nextRetry()) %>" type="both"/></dd>
                    </dl>
                </div>
                <%
                        }
                    }
                %>

                <div class="row fax-card">
                    <div class="col-md-12">
                        <%
                            // Current UI supports configuring one fax account at a time.
                            // Backend array-based save infrastructure is preserved for potential future multi-account support.

                            // Load only the selected SRFax account. New accounts start blank.
                            // Note: "config" is a JSP implicit object (ServletConfig), so use "faxCfg" instead
                            FaxConfig faxCfg = selectedAccount;
                            String configId = faxCfg != null ? String.valueOf(faxCfg.getId()) : "-1";
                            String faxUser = faxCfg != null ? faxCfg.getFaxUser() : "";
                            String faxPassword = faxCfg != null ? ConfigureFax2Action.maskPasswordForDisplay(faxCfg.getFaxPasswd()) : "";
                            String faxNumber = faxCfg != null ? faxCfg.getFaxNumber() : "";
                            String senderEmail = faxCfg != null ? faxCfg.getSenderEmail() : "";
                            String accountName = faxCfg != null ? faxCfg.getAccountName() : "";
                            Integer queueId = (faxCfg != null && faxCfg.getQueue() != null && faxCfg.getQueue() > 0) ? faxCfg.getQueue() : defaultQueueId;
                            // SRFax is the supported provider; new/blank configurations default to it.
                            boolean isActive = faxCfg != null && faxCfg.isActive();
                            boolean isDownload = faxCfg != null && faxCfg.isDownload();
                        %>
                        <input type="hidden" name="providerType" value="SRFAX"/>
                        <div id="srfaxUrlInfo">
                            <div class="row">
                                <div class="col-md-12">
                                    <h6 style="color: #0d6efd; margin-top: 12px; margin-bottom: 8px;"><fmt:message key="admin.configureFax.srfaxApiEndpoint"/></h6>
                                    <label><i class="fas fa-link"></i> <fmt:message key="admin.configureFax.apiUrl"/></label>
                                    <input class="form-control" type="text" readonly
                                           value="<carlos:encode value='<%= SRFaxProviderClient.DEFAULT_SRFAX_API_URL %>' context="htmlAttribute"/>"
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
                                       value="<carlos:encode value='<%= faxUser %>' context="htmlAttribute"/>"/>
                                <small class="fax-muted"><fmt:message key="admin.configureFax.srfaxAccountNumberHelp"/></small>
                                <input type="hidden" id="id" name="id" value="<carlos:encode value='<%= configId %>' context="htmlAttribute"/>"/>
                            </div>
                            <div class="col-md-6">
                                <label for="faxPasswd"><i class="fas fa-key"></i> <fmt:message key="admin.configureFax.srfaxPassword"/></label>
                                <input class="form-control" type="password" id="faxPasswd" name="faxPassword"
                                       autocomplete="new-password"
                                       value="<carlos:encode value='<%= faxPassword %>' context="htmlAttribute"/>"/>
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
                                       value="<carlos:encode value='<%= faxNumber %>' context="htmlAttribute"/>"/>
                                <small class="fax-muted"><fmt:message key="admin.configureFax.faxNumberHelp"/></small>
                            </div>
                            <div class="col-md-6">
                                <label for="senderEmail"><i class="fas fa-envelope"></i> <fmt:message key="admin.configureFax.senderEmail"/></label>
                                <input class="form-control" type="email" id="senderEmail" name="senderEmail"
                                       placeholder="<fmt:message key='admin.configureFax.senderEmailPlaceholder'/>"
                                       value="<carlos:encode value='<%= senderEmail %>' context="htmlAttribute"/>"/>
                                <small class="fax-muted"><fmt:message key="admin.configureFax.senderEmailHelp"/></small>
                            </div>
                        </div>
                        <div class="row">
                            <div class="col-md-6">
                                <label><fmt:message key="admin.configureFax.inboxQueue"/></label>
                                <input class="form-control" type="text" readonly
                                       value="<carlos:encode value='<%= queueMap.getOrDefault(queueId, "default") %>' context="htmlAttribute"/>"
                                       style="background: #f3f4f6; color: #6b7280; cursor: not-allowed;"/>
                                <input type="hidden" name="inboxQueue" value="<%=queueId%>"/>
                                <small class="fax-muted"><fmt:message key="admin.configureFax.inboxQueueHelp"/></small>
                            </div>
                            <div class="col-md-6">
                                <label for="accountName"><fmt:message key="admin.configureFax.accountName"/></label>
                                <input class="form-control" type="text" name="accountName" id="accountName"
                                       placeholder="<fmt:message key='admin.configureFax.accountNamePlaceholder'/>"
                                       value="<carlos:encode value='<%= accountName %>' context="htmlAttribute"/>"/>
                                <small class="fax-muted"><fmt:message key="admin.configureFax.accountNameHelp"/></small>
                            </div>
                        </div>

                        <!-- Enable/Disable Toggle -->
                        <div class="row">
                            <div class="col-md-6">
                                <label><fmt:message key="admin.configureFax.enableFaxGateway"/></label>
                                <div class="form-check form-check-inline">
                                    <input class="form-check-input" type="radio" id="on" name="active" value="true" <%=isActive ? "checked" : ""%> />
                                    <label class="form-check-label" for="on"><fmt:message key="admin.configureFax.enabled"/></label>
                                </div>
                                <div class="form-check form-check-inline">
                                    <input class="form-check-input" type="radio" id="of" name="active" value="false" <%=!isActive ? "checked" : ""%> />
                                    <label class="form-check-label" for="of"><fmt:message key="admin.configureFax.disabled"/></label>
                                </div>
                                <input type="hidden" id="activeState" name="activeState" value="<%=isActive%>"/>
                                <br/>
                                <small class="fax-muted"><i class="fas fa-info-circle"></i> <fmt:message key="admin.configureFax.toggleGatewayHelp"/></small>
                            </div>
                            <div class="col-md-6">
                                <label>
                                    <input type="checkbox" id="downloadCheckbox" <%=isDownload ? "checked" : ""%> onchange="$('#download_on').prop('checked', this.checked); $('#download_of').prop('checked', !this.checked); $('#downloadState').val(this.checked); $('#submit').prop('disabled', false);" />
                                    <fmt:message key="admin.configureFax.pollIncomingFaxes"/>
                                </label>
                                <input type="radio" id="download_on" name="download" value="true" style="display:none;" <%=isDownload ? "checked" : ""%> />
                                <input type="radio" id="download_of" name="download" value="false" style="display:none;" <%=!isDownload ? "checked" : ""%> />
                                <input type="hidden" id="downloadState" name="downloadState" value="<%=isDownload%>"/>
                                <br/>
                                <small class="fax-muted"><i class="fas fa-info-circle"></i> <fmt:message key="admin.configureFax.downloadHelp"/></small>
                            </div>
                        </div>

                    </div>
                </div>
            </div>
        </div>

        <div class="row" style="align-items: center; gap: 12px; padding-left: 12px;">
            <button id="testSrfaxConnectionBtn" class="btn btn-outline-primary" type="button" style="width: auto;" onclick="testSrfaxConnection()">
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
