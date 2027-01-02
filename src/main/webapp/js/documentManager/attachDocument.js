/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Modifications by CARLOS Contributors, 2026: derived from attachDocument.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    "use strict";

    // Cache and object URL live on window so reopening the dialog via jQuery .load()
    // can reuse cached previews and revoke the previous object URL.
    if (typeof window.pdfCache === "undefined") {
        window.pdfCache = [];
    }
    if (typeof window.previewBlobUrl === "undefined") {
        window.previewBlobUrl = null;
    }

    function formSettings() {
        var owner = document.getElementById("attachDocumentsForm");
        return owner ? owner.dataset : {};
    }

    function cancelAttachmentPreview() {
        if (window.attachmentPreviewController) {
            window.attachmentPreviewController.cancel();
        }
        if (typeof window.HideSpin === "function") {
            window.HideSpin();
        }
        var waiting = document.getElementById("preview-waiting");
        if (waiting) {
            waiting.classList.add("d-none");
        }
    }

    function toggleLabVersionList(collapseBtn) {
        var arrow = jQuery(collapseBtn).is("button")
            ? jQuery(collapseBtn).find(".collapse-arrow")
            : jQuery(collapseBtn);
        arrow.toggleClass("caret-down");
        arrow.closest("li").children(".collapsible-content").slideToggle(100);
        arrow.closest("li").children(".hrm-version-toggle")
            .attr("aria-expanded", String(arrow.hasClass("caret-down")));
    }

    function expandLabVersionList(collapseBtn) {
        var arrow = jQuery(collapseBtn).is("button")
            ? jQuery(collapseBtn).find(".collapse-arrow")
            : jQuery(collapseBtn);
        arrow.addClass("caret-down");
        arrow.closest("li").children(".collapsible-content").slideDown(100);
        arrow.closest("li").children(".hrm-version-toggle").attr("aria-expanded", "true");
    }

    function toggleSelectAll(element, startClassName) {
        var checked = jQuery(element).prop("checked");
        // Selecting every report must not add its older HRM versions as extra attachments.
        var currentVersionsOnly = startClassName === "hrm_" && checked ? ":not([data-version])" : "";
        jQuery("[class^='" + startClassName + "']:not(input[disabled='disabled'])" + currentVersionsOnly)
            .prop("checked", checked);
    }

    // advisoryIssues is cached with the PDF: a re-preview is served from here without another
    // request, so storing only the bytes would silently drop the "this form reported a script
    // error" notice the second time the same document is opened.
    function addPdfAttachment(attachmentName, attachmentId, base64Data, advisoryIssues) {
        window.pdfCache.push({
            attachmentName: attachmentName,
            attachmentId: attachmentId,
            base64Data: base64Data,
            advisoryIssues: advisoryIssues
        });
    }

    function getPdfAttachment(attachmentName, attachmentId) {
        var foundAttachment = window.pdfCache.find(function (attachment) {
            return attachment.attachmentName === attachmentName
                && attachment.attachmentId === attachmentId;
        });
        return foundAttachment ? foundAttachment : null;
    }

    function showError(errorMessage) {
        var failed = formSettings().msgPreviewFailed || "";
        if (errorMessage) {
            alert(failed + "\n\n" + errorMessage);
        } else {
            alert(failed);
        }
        if (typeof window.HideSpin === "function") {
            window.HideSpin();
        }
    }

    function showPDF(base64Data) {
        if (!base64Data) {
            showError();
            return;
        }
        var previewFiller = document.getElementById("preview-filler");
        previewFiller.classList.add("d-none");
        // Render via a blob: URL in the iframe. A data:application/pdf <object> was silently
        // blocked by the eForm pages' CSP (object-src 'none'); iframes fall under frame-src,
        // which those pages permit for blob:. Revoke the previous preview's URL so repeated
        // previews do not leak object URLs.
        var previewUrl;
        try {
            var bytes = Uint8Array.from(atob(base64Data), function (c) { return c.charCodeAt(0); });
            var blob = new Blob([bytes], { type: "application/pdf" });
            previewUrl = URL.createObjectURL(blob);
        } catch (_e) {
            previewFiller.classList.remove("d-none");
            showError("The preview data could not be decoded.");
            return;
        }
        if (window.previewBlobUrl) {
            URL.revokeObjectURL(window.previewBlobUrl);
        }
        window.previewBlobUrl = previewUrl;
        var pdfFrame = document.getElementById("pdfObject");
        pdfFrame.classList.remove("d-none");
        pdfFrame.src = window.previewBlobUrl;
        if (typeof window.HideSpin === "function") {
            window.HideSpin();
        }
    }

    // Advisory conditions never withhold the document, so this is a banner rather than the
    // confirm() dialog the blocking path uses. Cleared on every preview so a clean render does
    // not inherit the previous document's notice.
    function showAdvisory(advisoryIssues) {
        var advisory = document.getElementById("preview-advisory");
        if (!advisory) {
            return;
        }
        var count = Number(advisoryIssues) || 0;
        if (count < 1) {
            advisory.classList.add("d-none");
            advisory.textContent = "";
            return;
        }
        // textContent, not innerHTML: the count is server-generated, but this element sits in a
        // page that renders clinical documents and must never become an HTML sink.
        advisory.textContent = (formSettings().msgAdvisoryScriptErrors || "").replace("{0}", count);
        advisory.classList.remove("d-none");
    }
    window.showAdvisory = showAdvisory;

    function getPdf(attachmentName, attachmentId, preview) {
        cancelAttachmentPreview();
        if (typeof window.ShowSpin === "function") {
            window.ShowSpin(true);
        }
        var cached = getPdfAttachment(attachmentName, attachmentId);
        if (cached !== null) {
            showPDF(cached.base64Data);
            showAdvisory(cached.advisoryIssues);
            return;
        }
        var settings = formSettings();
        window.attachmentPreviewController.start(preview, {
            waiting: function (message) {
                if (typeof window.HideSpin === "function") {
                    window.HideSpin();
                }
                if (typeof message === "string" && message.trim() !== "") {
                    document.getElementById("preview-waiting-text").textContent = message;
                }
                document.getElementById("preview-waiting").classList.remove("d-none");
            },
            success: function (data, currentPreview) {
                document.getElementById("preview-waiting").classList.add("d-none");
                if (data.base64Data) {
                    addPdfAttachment(attachmentName, attachmentId, data.base64Data, data.advisoryIssues);
                    showPDF(data.base64Data);
                    showAdvisory(data.advisoryIssues);
                } else if (data.missingContent) {
                    if (typeof window.HideSpin === "function") {
                        window.HideSpin();
                    }
                    var yesNo = function (value) {
                        return value ? (settings.lblYes || "") : (settings.lblNo || "");
                    };
                    var details = "\n\n" + (settings.lblFailedContentResources || "") + ": " + data.failedContentResources
                        + "\n" + (settings.lblExcludedContentElements || "") + ": " + data.excludedContentElements
                        + "\n" + (settings.lblSignatureMissing || "") + ": " + yesNo(data.signatureMissing)
                        + "\n" + (settings.lblProviderStampMissing || "") + ": " + yesNo(data.providerStampMissing)
                        + "\n" + (settings.lblTimerCompatibilityFailure || "") + ": " + yesNo(data.timerCompatibilityFailure)
                        + "\n" + (settings.lblSevereConsoleErrors || "") + ": " + data.severeConsoleErrors
                        + "\n" + (settings.lblContainedInteractions || "") + ": " + data.containedInteractions
                        + "\n" + (settings.lblDecorativeExcludedElements || "") + ": " + data.decorativeExcludedElements
                        + "\n" + (settings.lblStabilizationCapped || "") + ": " + yesNo(data.stabilizationCapped)
                        + "\n" + (settings.lblLabDecisionSupportStubbed || "") + ": " + yesNo(data.labDecisionSupportStubbed);
                    var severeConsoleDetailText = "";
                    if (Array.isArray(data.severeConsoleErrorDetails) && data.severeConsoleErrorDetails.length) {
                        severeConsoleDetailText = "\n" + (settings.lblSevereConsoleErrorDetails || "") + ":";
                        data.severeConsoleErrorDetails.forEach(function (severeConsoleErrorDetail) {
                            severeConsoleDetailText += "\n  \u2022 " + severeConsoleErrorDetail;
                        });
                        var severeConsoleErrorsMore =
                            Number(data.severeConsoleErrors) - data.severeConsoleErrorDetails.length;
                        if (data.severeConsoleErrorDetails.length >= 10 && severeConsoleErrorsMore > 0) {
                            severeConsoleDetailText += "\n  \u2022 "
                                + (settings.lblSevereConsoleErrorsMore || "").replace("{0}", severeConsoleErrorsMore);
                        }
                    }
                    if (data.renderApproval
                            && confirm(data.errorMessage + details + severeConsoleDetailText
                                + "\n\n" + (settings.msgConfirmApprove || ""))) {
                        getPdf(attachmentName, attachmentId,
                            CarlosDocumentPreviewRetry.replaceApproval(currentPreview, data.renderApproval));
                    }
                } else {
                    showError(data.errorMessage);
                }
            },
            error: function (xhr, status) {
                document.getElementById("preview-waiting").classList.add("d-none");
                if (xhr.responseJSON && xhr.responseJSON.errorMessage) {
                    showError(xhr.responseJSON.errorMessage);
                } else if (xhr.status === 0 || xhr.status === 401 || xhr.status === 403 || status === "parsererror") {
                    showError("Your session may have expired. Reload the page and sign in again.");
                } else {
                    showError("");
                }
            }
        });
    }

    function showAll(showButton, attachmentType) {
        var hiddenAttachments = document.getElementsByClassName(attachmentType);
        Array.from(hiddenAttachments).forEach(function (attachment) {
            attachment.classList.remove("d-none");
        });
        showButton.classList.add("d-none");
        showButton.parentNode.classList.remove("flex");
    }

    // Preserve global hooks expected by host dialogs (consultations, eForms, ticklers).
    window.cancelAttachmentPreview = cancelAttachmentPreview;
    window.toggleLabVersionList = toggleLabVersionList;
    window.expandLabVersionList = expandLabVersionList;
    window.toggleSelectAll = toggleSelectAll;
    window.getPdf = getPdf;
    window.showAll = showAll;

    carlosPage.start("documentManager.attachDocument", function (owner) {
        if (typeof window.attachmentPreviewController !== "undefined") {
            window.attachmentPreviewController.cancel();
        }
        var contextPath = owner.dataset.contextPath || "";
        window.attachmentPreviewController = CarlosDocumentPreviewRetry.create({
            beforeStart: function () {
                window.previewBlobUrl = CarlosDocumentPreviewRetry.clearDisplay(
                    document, URL.revokeObjectURL.bind(URL), window.previewBlobUrl);
            },
            send: function (address, parameters, callbacks) {
                return jQuery.ajax({
                    type: "POST",
                    url: contextPath + "/" + address,
                    data: parameters,
                    dataType: "json",
                    success: callbacks.success,
                    error: callbacks.error
                });
            },
            isCurrent: function () {
                return owner.isConnected && jQuery(owner).is(":visible");
            }
        });

        // Namespace and replace handlers so reopening does not accumulate listeners or retain old controllers.
        jQuery(document).off(".carlosDocumentPreview").on(
            "dialogclose.carlosDocumentPreview hidden.bs.modal.carlosDocumentPreview",
            function (event) {
                var currentOwner = document.getElementById("attachDocumentsForm");
                if (currentOwner && event.target.contains(currentOwner)) {
                    cancelAttachmentPreview();
                }
            });
        jQuery(window).off("pagehide.carlosDocumentPreview").on(
            "pagehide.carlosDocumentPreview", cancelAttachmentPreview);
    });

    carlosPage.on("click", {
        "documentManager.attachDocument.toggleSelectAll": function (control) {
            toggleSelectAll(control, control.dataset.prefix || "");
        },
        "documentManager.attachDocument.showAll": function (control) {
            showAll(control, control.dataset.attachmentType || "");
        },
        "documentManager.attachDocument.preview": function (control) {
            getPdf(control.dataset.attachmentName || "", control.dataset.attachmentId || "",
                control.dataset.previewUrl || "");
        },
        "documentManager.attachDocument.toggleVersions": function (control) {
            toggleLabVersionList(control);
        },
        "documentManager.attachDocument.cancelPreview": function () {
            cancelAttachmentPreview();
        }
    });
}());
