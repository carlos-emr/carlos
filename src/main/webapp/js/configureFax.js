/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
(function (config) {
    'use strict';

    // Warn user if they try to leave with unsaved changes
    window.addEventListener('beforeunload', function (e) {
        if (!$("#submit").prop("disabled")) {
            e.preventDefault();
            e.returnValue = ''; // Chrome requires returnValue to be set
            return config.unsavedChangesPrompt;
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
            $("#msg").text(data.message || config.saved);
            $("#msg").removeClass('alert-danger');
            $("#msg").addClass('alert-success');
            $("#msg").show();
        } else {
            $("#msg").text(data.message || config.saveProblem);
            $("#msg").removeClass('alert-success');
            $("#msg").addClass('alert-danger');
            $("#msg").show();
        }
    };

    $(document).ready(function () {
        $("#restartFaxSchedulerBtn").on("click", rebootFaxSchedular);
        $("#testSrfaxConnectionBtn").on("click", testSrfaxConnection);
        $("#downloadCheckbox").on("change", function () {
            $("#download_on").prop("checked", this.checked);
            $("#download_of").prop("checked", !this.checked);
            $("#downloadState").val(this.checked);
        });

        // Track every edit, including paste and edits after the first successful save.
        $("#configFrm").on("input change", "input:not([type=submit]), select", function () {
            $("#submit").prop("disabled", false);
        });

        $("#submit").click(function (e) {
            e.preventDefault();

            var url = config.url + "?method=configure";
            var data = $("#configFrm").serialize();

            $.ajax({
                url: url,
                method: 'POST',
                data: data,
                dataType: "json",
                success: originalAjaxSuccess,
                error: function(jqXHR, textStatus, errorThrown) {
                    $("#msg").text(config.saveFailed + " " + (errorThrown || textStatus));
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
                .show().text(config.testConnectionTesting);
        $("#testSrfaxConnectionBtn").prop("disabled", true);

        $.ajax({
            url: config.url,
            method: 'POST',
            data: $.param(fields),
            dataType: "json",
            success: function (data) {
                if (seq !== testConnectionSeq) { return; } // credentials changed meanwhile
                resultEl.removeClass("text-muted text-success text-danger")
                        .addClass(data.success ? "text-success" : "text-danger")
                        .text(data.message || (data.success ? "OK" : config.testConnectionFailed));
            },
            error: function (jqXHR, textStatus, errorThrown) {
                if (seq !== testConnectionSeq) { return; }
                resultEl.removeClass("text-muted text-success").addClass("text-danger")
                        .text(config.testConnectionFailed + " " + (errorThrown || textStatus));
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
            url: config.url,
            method: 'POST',
            data: 'method=getFaxSchedularStatus',
            success: function (data) {
                $('#restartFaxSchedulerBtn').prop('disabled', data.isRunning);
                $("#faxStatusDetails").text(data.faxSchedularStatus || config.unknown).css("color", data.isRunning ? "black" : "red");

                var lastRunText = config.never;
                if (data.lastSuccessfulRunEpochMs && data.lastSuccessfulRunEpochMs > 0) {
                    lastRunText = new Date(data.lastSuccessfulRunEpochMs).toLocaleString();
                }
                $("#faxLastRunDetails").text(lastRunText);
                $("#faxLastErrorDetails").text(data.lastError && data.lastError.length > 0 ? data.lastError : config.none);
                HideSpin();
            },
            error: function(jqXHR, textStatus, errorThrown) {
                $("#faxStatusDetails").text(config.unableRetrieve).css("color", "red");
                HideSpin();
            }
        });
    }

    function rebootFaxSchedular() {
        $.ajax({
            url: config.url,
            method: 'POST',
            data: 'method=restartFaxScheduler',
            success: function (data) {
                console.log("Fax scheduler restarted successfully");
                ShowSpin(true);
                setTimeout(getFaxSchedularStatus, 3000);
            },
            error: function(jqXHR, textStatus, errorThrown) {
                $("#faxStatusDetails").text(config.restartFailed + " " + (errorThrown || textStatus)).css("color", "red");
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
            url: config.url,
            method: 'POST',
            data: 'method=getPendingIncomingFaxes',
            dataType: 'json',
            success: showPendingIncomingFaxes,
            error: function() { showPendingIncomingFaxes(null); }
        });
    }

    // Preserve the fax console's public callbacks when moving configuration into this closure.
    Object.assign(window, {
        getFaxSchedularStatus,
        getPendingIncomingFaxes,
        showPendingIncomingFaxes,
        originalAjaxSuccess
    });
})(document.currentScript.dataset);
