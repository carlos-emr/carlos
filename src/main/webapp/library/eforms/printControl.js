/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; version 2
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */

/**
 * Injects PDF and Submit-and-PDF toolbar buttons adjacent to an eForm's submit
 * control and normalizes the Print-and-Save button label.
 *
 * @since 2026-12-19
 */
var printControl = {
    initialize: function () {
        if (typeof jQuery === "undefined") {
            return;
        }
        var submitButton = jQuery("input[name='SubmitButton']");
        if (submitButton.length > 0) {
            var pdfButton = jQuery("<input/>", {
                type: "button",
                name: "pdfButton",
                value: "PDF"
            }).on("click", function () {
                submitPrintButton(false);
            });

            var pdfSaveButton = jQuery("<input/>", {
                type: "button",
                name: "pdfSaveButton",
                value: "Submit & PDF"
            }).on("click", function () {
                submitPrintButton(true);
            });

            submitButton.after(pdfButton, pdfSaveButton);
        }

        var printSaveButton = jQuery("input[name='PrintSaveButton']");
        if (printSaveButton.length > 0) {
            printSaveButton.val("Submit & Print");
        }
    }
};

/**
 * Prepares hidden print/save control fields, synchronizes Rich Text Letter
 * content when present, and submits the eForm for PDF generation.
 *
 * @param {boolean} save True to persist the eForm before PDF generation, false to skip saving
 * @since 2026-12-19
 */
function submitPrintButton(save) {
    if (typeof jQuery === "undefined") {
        return;
    }

    var forms = jQuery("form");
    var targetForm = forms.eq(0);

    if (jQuery("#printHolder").length === 0) {
        targetForm.append(jQuery("<input/>", {
            type: "hidden",
            id: "printHolder",
            name: "print",
            value: "false"
        }));
    }
    if (jQuery("#saveHolder").length === 0) {
        targetForm.append(jQuery("<input/>", {
            type: "hidden",
            id: "saveHolder",
            name: "skipSave",
            value: "false"
        }));
    }

    jQuery("#printHolder").val("true");
    jQuery("#saveHolder").val(String(!save));

    needToConfirm = false;

    var letterField = jQuery("#Letter");
    if (letterField.length > 0) {
        if (typeof saveRTL === "function") {
            saveRTL();
        } else if (typeof editControlContents === "function") {
            letterField.val(editControlContents("edit"));
        }
    }

    try {
        var rawForm = forms[0];
        if (rawForm && typeof rawForm.submit === "function") {
            rawForm.submit();
        }
    } finally {
        jQuery("#printHolder").val("false");
        jQuery("#saveHolder").val("false");
    }
}

if (typeof jQuery !== "undefined") {
    jQuery(document).ready(function () {
        printControl.initialize();
    });
}
