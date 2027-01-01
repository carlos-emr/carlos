/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 *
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
 * Modifications by CARLOS Contributors, 2026: derived from editBillingPaymentType.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
'use strict';

function paymentTypeConfig() {
    const element = document.getElementById("editPaymentTypeConfig");
    return (element && element.dataset) ? element.dataset : {};
}

function check() {
    if (document.getElementById("paymentType").value.length < 1) {
        alert("Payment type can not be empty!");
        return false;
    }
    return true;
}

async function createType() {
    if (!check()) {
        return;
    }
    const token = await paymentTypeBeginRequest();
    if (!token) return;
    const config = paymentTypeConfig();
    $.ajax({
        type: "POST",
        async: true,
        timeout: 30000,
        data: {"CSRF-TOKEN": token, paymentType: document.getElementById("paymentType").value},
        url: config.createUrl || "",
        dataType: "json",
        complete: paymentTypeRequestComplete,
        success: paymentTypeSaveResult,
        error: paymentTypeRequestFailed
    });
}

async function saveType() {
    if (!check()) {
        return;
    }
    const token = await paymentTypeBeginRequest();
    if (!token) return;
    const config = paymentTypeConfig();
    $.ajax({
        type: "POST",
        async: true,
        timeout: 30000,
        data: {
            "CSRF-TOKEN": token,
            id: config.id || "",
            oldPaymentType: config.oldType || "",
            paymentType: document.getElementById("paymentType").value
        },
        url: config.updateUrl || "",
        dataType: "json",
        complete: paymentTypeRequestComplete,
        success: paymentTypeSaveResult,
        error: paymentTypeRequestFailed
    });
}

if (typeof carlosPage !== "undefined") {
    carlosPage.on("click", {
        "billing.editPaymentType.create": function () {
            createType();
        },
        "billing.editPaymentType.save": function () {
            saveType();
        }
    });
}
