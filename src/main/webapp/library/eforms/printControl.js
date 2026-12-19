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
 * Clean-room eForm print/PDF button controller coordinating hidden print/skipSave inputs with
 * AddEForm2Action.
 */
/* global jQuery, saveRTL, editControlContents */
/* eslint-disable no-unused-vars */

var printControl = {
    initialize: function () {
        if (typeof jQuery === "undefined") {
            return;
        }
        var $ = jQuery;
        var $submitButton = $("input[name='SubmitButton']");
        if ($submitButton.length > 0) {
            var $pdfSaveButton = $("<input type=\"button\" name=\"pdfSaveButton\" value=\"Submit & PDF\"/>");
            $pdfSaveButton.removeAttr("onclick");
            $pdfSaveButton.on("click", function () {
                submitPrintButton(true);
            });

            var $pdfButton = $("<input type=\"button\" name=\"pdfButton\" value=\"PDF\"/>");
            $pdfButton.removeAttr("onclick");
            $pdfButton.on("click", function () {
                submitPrintButton(false);
            });

            $submitButton.after($pdfSaveButton);
            $submitButton.after($pdfButton);
        }

        var $printSaveButton = $("input[name='PrintSaveButton']");
        if ($printSaveButton.length > 0) {
            $printSaveButton.val("Submit & Print");
        }
    }
};

function submitPrintButton(save) {
    if (typeof jQuery === "undefined") {
        return;
    }
    var $ = jQuery;
    var $forms = $("form");
    if ($forms.length === 0) {
        return;
    }
    var $form = $forms.first();

    if ($("#printHolder").length === 0) {
        $form.append("<input id=\"printHolder\" type=\"hidden\" name=\"print\" value=\"true\"/>");
    }
    $("#printHolder").val("true");

    if ($("#saveHolder").length === 0) {
        $form.append("<input id=\"saveHolder\" type=\"hidden\" name=\"skipSave\" value=\"" + String(!save) + "\"/>");
    }
    $("#saveHolder").val(String(!save));

    if (typeof window !== "undefined") {
        window.needToConfirm = false;
    }
    needToConfirm = false;

    try {
        var $letter = $("#Letter");
        if ($letter.length > 0) {
            if (typeof saveRTL === "function") {
                saveRTL();
            } else if (typeof editControlContents === "function") {
                $letter.val(editControlContents("edit"));
            }
        }
        $forms[0].submit();
    } finally {
        $("#printHolder").val("false");
        $("#saveHolder").val("false");
    }
}

if (typeof jQuery !== "undefined") {
    jQuery(document).ready(function () {
        printControl.initialize();
    });
}
