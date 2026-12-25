/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
(function (config) {
    "use strict";

    const manageFaxesSearchFailed = config.searchFailed;
    const manageFaxesExtensionNotice = config.extensionNotice;
    const manageFaxesResendPrompt = config.resendPrompt;
    const manageFaxesResendFailed = config.resendFailed;
    const manageFaxesResendUnconfirmed = config.resendUnconfirmed;
    const manageFaxesFaxNumbersInvalid = config.faxNumbersInvalid;
    const manageFaxesCancelConfirm = config.cancelConfirm;
    const manageFaxesLocalCancelConfirm = config.localCancelConfirm;
    const manageFaxesCancelFailed = config.cancelFailed;
    const manageFaxesCompleteConfirm = config.completeConfirm;
    const manageFaxesCompleteUnconfirmed = config.completeUnconfirmed;
    const manageFaxesResentLabel = config.resentLabel;
    const manageFaxesErrorLabel = config.errorLabel;
    const manageFaxesResentStatusLabel = config.resentStatusLabel;
    const manageFaxesCancelledStatusLabel = config.cancelledStatusLabel;
    const manageFaxesResolvedStatusLabel = config.resolvedStatusLabel;

    $(document).ready(function () {
        flatpickr("#dateBegin", {dateFormat: "Y-m-d", allowInput: true});
        flatpickr("#dateEnd", {dateFormat: "Y-m-d", allowInput: true});
        $("#resetFaxes").on("click", resetForm);
        $("#results").on("click", "button[data-fax-action]", function () {
            const {jobId, status} = this.closest("[data-job-id]").dataset;
            switch (this.dataset.faxAction) {
                case "view": view(jobId); break;
                case "resend": resend(jobId, this.dataset.destination, status); break;
                case "complete": complete(jobId, status); break;
                case "cancel": cancel(jobId, status); break;
                case "delivered":
                case "notDelivered": verifyDelivery(jobId, this.dataset.faxAction); break;
            }
        });

        var searchDemoUrl = config.contextPath + "/demographic/SearchDemographic";

        // The search is limited to the patient the box names. A changed box names nobody until a
        // patient is picked from the list again.
        const forgetPatient = () => $("#demographic_no").val("");
        $("#autocompletedemo").on("input", forgetPatient);
        $("#autocompletedemo").autocomplete({
            source: function (req, res) {
                $.ajax({
                    url: searchDemoUrl,
                    type: 'POST',
                    data: { jqueryJSON: 'true', activeOnly: 'true', term: req.term },
                    success: function (data) { res(data); },
                    error: function () { res([]); }
                });
            },
            minLength: 2,

            focus: function (event, ui) {
                forgetPatient();
                $("#autocompletedemo").val(ui.item.label);
                return false;
            },
            select: function (event, ui) {
                $("#autocompletedemo").val(ui.item.label);
                $("#demographic_no").val(ui.item.value);
                return false;
            }
        });

        $("#reportForm").submit(function (event) {
            // Stop form from submitting normally
            event.preventDefault();
            ShowSpin(true);
            // Get some values from elements on the page:
            var data = $(this).serialize();
            var url = $(this).attr("action");

            var post = $.post(url, data);

            post.done(function (resultdata) {
                $("#results").empty().append($.parseHTML(resultdata));
            }).fail(function () {
                // Rows of an earlier search would be read as the answer to this one.
                $("#results").empty().append(
                    $("<div />").addClass("alert alert-danger").attr("role", "alert").text(manageFaxesSearchFailed));
            }).always(function () {
                HideSpin(true);
            });

            return false;
        });
    });

    // The server may have done the work although its answer was lost. The buttons stay off until the
    // reloaded list, or the notice that it failed to load, replaces them.
    function reportUnconfirmed(message) {
        alert(message);
        $("#reportForm").trigger("submit");
    }

    function getPageCount(id, callback) {
        var url = config.contextPath + "/admin/ManageFaxes?method=getPageCount&jobId=" + id;
        var post = $.post(url, function (resultdata) {
            if (id == resultdata.jobId && typeof callback == "function") {
                callback(resultdata.pageCount);
            }
        });
    }

    function view(id) {

        getPageCount(id, function (pageCount) {

            var url = config.contextPath + "/admin/ManageFaxes?method=viewFax&showAs=image&jobId=" + id;
            var imageContainer = $("<ul />")
                .css("list-style-type", "none")
                .css("padding", "0px")
                .css("margin", "0px");

            // run loop for number of pages in PDF
            for (var i = 0; i < pageCount; i++) {
                var imageItem = $("<li />");
                var loadingBadge = $("<span />")
                    .addClass("spinner-border spinner-border-sm text-secondary")
                    .attr({role: "status", "aria-label": "Loading fax page"})
                    .css("display", "inline-block");
                var image = $("<img />")
                    .attr("src", url + "&pageNumber=" + (i + 1))
                    .css("background-color", "#f8f9fa")
                    .on("load error", function () {
                        $(this).siblings(".spinner-border").remove();
                    });

                loadingBadge.appendTo(imageItem);
                image.appendTo(imageItem);
                imageItem.appendTo(imageContainer);
            }

            var modal = $("<div />")
                .attr("id", "viewFaxModal")
                .html(imageContainer);

            const documentTitle = $("#faxType_" + id).text() + ": " + $("#patientName_" + id).text();

            modal.dialog({
                title: documentTitle,
                height: 600,
                modal: true,
                draggable: false,
                resizable: false,
                width: 750
            });

            modal.dialog("open");

        });
    }

    function resend(id, faxNumber, status, previousAnswer) {

        let answer = prompt(manageFaxesResendPrompt, previousAnswer == null ? faxNumber : previousAnswer);
        while (answer !== null) {
            const reading = window.carlosPhoneInput ? window.carlosPhoneInput.read(answer, 'fax') : null;
            const unchanged = answer !== '' && answer === faxNumber;
            // An empty replacement would reuse the stored destination on the server.
            if (!unchanged && (!answer.trim() || reading?.outcome === 'empty' || reading?.outcome === 'flagged')) {
                alert((reading && window.carlosPhoneInput.messageText(reading)) || manageFaxesFaxNumbersInvalid);
                answer = prompt(manageFaxesResendPrompt, answer);
                continue;
            }
            if (reading?.ext) alert(manageFaxesExtensionNotice);
            // An untouched default reuses the stored queue destination on the server.
            const replacement = unchanged ? null : (reading?.shown ?? answer);
            var url = $("#reportForm").attr("action");
            // Let jQuery encode '+' as %2B; concatenating a form body turns it into a space.
            var data = { method: 'ResendFax', jobId: id, faxNumber: replacement };

            // disable the action buttons
            $(".btn-link").prop("disabled", true);

            $.ajax({
                url: url,
                method: 'POST',
                data: data,
                dataType: "json",
                success: function (data) {
                    $(".btn-link").prop("disabled", false);
                    if (data.success) {
                        $("#resend_" + id).prop("disabled", true).css("color", "green").css("font-weight", "bold").text(manageFaxesResentLabel);
                        $("#cancel_" + id).remove();
                        $("#complete_" + id).remove();
                        $('#' + status).text(manageFaxesResentStatusLabel);
                    } else {
                        $("#resend_" + id).prop("disabled", !data.message).css("color", "red").css("font-weight", "bold").text(manageFaxesErrorLabel);
                        alert(data.message || manageFaxesResendFailed);
                        if (data.messageKey) resend(id, faxNumber, status, answer);
                    }
                },
                error: function () {
                    reportUnconfirmed(manageFaxesResendUnconfirmed);
                }
            });
            break;
        }

        return false;

    }

    function cancel(jobId, status) {

        const localOnly = $("#cancel_" + jobId).attr("data-local-only") === "true";
        var answer = confirm(localOnly ? manageFaxesLocalCancelConfirm : manageFaxesCancelConfirm);

        if (answer == null || !answer) {
            return false;
        }

        // disable the action buttons
        $(".btn-link").prop("disabled", true);

        var url = $("#reportForm").attr("action");
        var data = "method=CancelFax&jobId=" + jobId + (localOnly ? "&localOnly=true" : "");

        $.ajax({
            url: url,
            method: 'POST',
            data: data,
            dataType: "json",
            success: function (data) {
                $(".btn-link").prop("disabled", false);
                if (data.success) {
                    $("#cancel_" + jobId).remove();
                    const statusCell = $('#' + status).text(manageFaxesCancelledStatusLabel);
                    if (localOnly && data.message) {
                        statusCell.next('td').attr('title', data.message).text(data.message);
                    }
                } else {
                    $("#cancel_" + jobId).prop("disabled", true).css("color", "red").css("font-weight", "bold").text(manageFaxesErrorLabel);
                    alert(manageFaxesCancelFailed);
                }
            },
            error: function () {
                $(".btn-link").prop("disabled", false);
                alert(manageFaxesCancelFailed);
            }
        });

        return false;
    }

    function verifyDelivery(id, outcome) {
        const decision = outcome === 'delivered' ? 'delivered' : 'neither delivered nor queued';
        if (!confirm('Confirm that sending has stopped and you checked with the fax service. '
                + 'Fax ' + id + ' was ' + decision + '. This records the result without sending a fax.')) return;
        const buttons = $('#results button:enabled').prop('disabled', true);
        $.post($('#reportForm').attr('action'), {method: 'VerifyDelivery', jobId: id, outcome: outcome})
            .done(function (data) {
                if (data?.success !== true) alert('The fax may still be sending or its status has changed. Check its status again.');
                $('#reportForm').trigger('submit');
            })
            .fail(function () {
                alert('Could not confirm the update. Check the fax status before trying again.');
            })
            .always(function () { buttons.prop('disabled', false); });
    }

    function complete(id, status) {

        var answer = confirm(manageFaxesCompleteConfirm);

        if (answer == null || !answer) {
            return false;
        }

        // disable the action buttons
        $(".btn-link").prop("disabled", true);

        var url = $("#reportForm").attr("action");
        var data = "method=SetCompleted&jobId=" + id;

        $.ajax({
            url: url,
            method: 'POST',
            data: data,
            success: function (data) {
                $(".btn-link").prop("disabled", false);
                $("#complete_" + id).remove();
                $('#' + status).text(manageFaxesResolvedStatusLabel);
            },
            error: function () {
                reportUnconfirmed(manageFaxesCompleteUnconfirmed);
            }
        });
    }

    function resetForm() {
        $("#demographic_no").val("");
        $("#reportForm").trigger("reset");
        $("#results").empty();
        return false;
    }
})(document.currentScript.dataset);
