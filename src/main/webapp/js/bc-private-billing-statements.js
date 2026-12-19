/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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

(function () {
    'use strict';

    function navigateToPreview(previewUrl, refs, billToClinic) {
        const params = new URLSearchParams();
        params.set('billIds', JSON.stringify(refs));
        params.set('billToClinic', String(Boolean(billToClinic)));
        window.location.href = previewUrl + '?' + params.toString();
    }

    function initStatementList() {
        const container = document.getElementById('bcPrivateBillingListApp');
        if (!container) {
            return;
        }
        const listUrl = container.dataset.listUrl || '';
        const previewUrl = container.dataset.previewUrl || '';
        const providerSelect = document.getElementById('providerList');
        const billToClinicCheckbox = document.getElementById('cbBillToClinic');
        const masterCheckbox = document.getElementById('master');
        const printSelectedButton = document.getElementById('btnPrintSelected');

        if (providerSelect) {
            providerSelect.addEventListener('change', function () {
                const params = new URLSearchParams();
                params.set('providerId', providerSelect.value);
                window.location.href = listUrl + '?' + params.toString();
            });
        }

        const rowCheckboxes = Array.from(container.querySelectorAll('input.case[type="checkbox"]'));

        function syncSelectionControls() {
            const checkedCount = rowCheckboxes.filter(function (cb) {
                return cb.checked;
            }).length;
            if (printSelectedButton) {
                printSelectedButton.disabled = checkedCount === 0;
            }
            if (masterCheckbox && rowCheckboxes.length > 0) {
                masterCheckbox.checked = checkedCount === rowCheckboxes.length;
                masterCheckbox.indeterminate = checkedCount > 0 && checkedCount < rowCheckboxes.length;
            }
        }

        if (masterCheckbox) {
            masterCheckbox.addEventListener('change', function () {
                const checked = masterCheckbox.checked;
                rowCheckboxes.forEach(function (cb) {
                    cb.checked = checked;
                });
                syncSelectionControls();
            });
        }

        rowCheckboxes.forEach(function (cb) {
            cb.addEventListener('change', syncSelectionControls);
        });

        if (printSelectedButton) {
            printSelectedButton.addEventListener('click', function () {
                const selected = rowCheckboxes
                    .filter(function (cb) {
                        return cb.checked;
                    })
                    .map(function (cb) {
                        return {
                            demographicNumber: Number.parseInt(cb.dataset.demographicNo || '0', 10),
                            recipientId: cb.dataset.recipientId || ''
                        };
                    })
                    .filter(function (item) {
                        return Number.isSafeInteger(item.demographicNumber) && item.demographicNumber > 0;
                    });
                if (selected.length === 0) {
                    return;
                }
                const billToClinic = Boolean(billToClinicCheckbox && billToClinicCheckbox.checked);
                navigateToPreview(previewUrl, selected, billToClinic);
            });
        }

        container.querySelectorAll('.btn-print-single').forEach(function (btn) {
            btn.addEventListener('click', function () {
                const demoNo = Number.parseInt(btn.dataset.demographicNo || '0', 10);
                if (!Number.isSafeInteger(demoNo) || demoNo <= 0) {
                    return;
                }
                const billToClinic = Boolean(billToClinicCheckbox && billToClinicCheckbox.checked);
                navigateToPreview(
                    previewUrl,
                    [{ demographicNumber: demoNo, recipientId: btn.dataset.recipientId || '' }],
                    billToClinic
                );
            });
        });

        syncSelectionControls();
    }

    function initPrintPreview() {
        const toolbar = document.getElementById('bcPrivateBillingPreviewToolbar');
        if (!toolbar) {
            return;
        }
        const previewUrl = toolbar.dataset.previewUrl || '';
        const listUrl = toolbar.dataset.listUrl || '';
        const rawBillIds = toolbar.dataset.billIds || '[]';

        const printBtn = document.getElementById('btnPrintStatements');
        if (printBtn) {
            printBtn.addEventListener('click', function () {
                window.print();
            });
        }

        const backBtn = document.getElementById('btnBackToStatements');
        if (backBtn) {
            backBtn.addEventListener('click', function () {
                window.location.href = listUrl;
            });
        }

        const billToClinicToggle = document.getElementById('cbPreviewBillToClinic');
        if (billToClinicToggle) {
            billToClinicToggle.addEventListener('change', function () {
                const params = new URLSearchParams();
                params.set('billIds', rawBillIds);
                params.set('billToClinic', String(billToClinicToggle.checked));
                window.location.href = previewUrl + '?' + params.toString();
            });
        }
    }

    document.addEventListener('DOMContentLoaded', function () {
        initStatementList();
        initPrintPreview();
    });
})();
