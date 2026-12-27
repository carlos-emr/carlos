/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

(function () {
    'use strict';

    /**
     * Opens the print preview with a POST. The list has no paging and offers Select All, and the
     * server refuses an address over 16 KB, so the selection is sent in the body.
     *
     * @param {string} previewUrl base Struts preview endpoint URL
     * @param {string} billIds JSON array of statement references
     * @param {boolean} billToClinic whether to override payee with clinic info
     * @param {string} providerId provider whose bills are printed, '%' for all
     */
    function postStatementPreview(previewUrl, billIds, billToClinic, providerId) {
        // share/javascript/carlosCsrfForm.js: adds the session's CSRF token, or tells the user why not.
        window.carlosPostForm(previewUrl, {
            billIds: billIds,
            billToClinic: String(Boolean(billToClinic)),
            providerId: providerId
        });
    }

    /**
     * Opens the statement list for one provider.
     *
     * @param {string} listUrl base Struts list endpoint URL
     * @param {string} providerId provider number, '%' for all
     */
    function openStatementList(listUrl, providerId) {
        const params = new URLSearchParams();
        params.set('providerId', providerId || '%');
        window.location.assign(listUrl + '?' + params.toString());
    }

    /**
     * Opens the print preview for the selected statements.
     *
     * @param {string} previewUrl base Struts preview endpoint URL
     * @param {Array<{demographicNumber: number, recipientId: string}>} selections selected statements
     * @param {boolean} billToClinic whether to override payee with clinic info
     * @param {string} providerId provider whose bills are printed, '%' for all
     */
    function openStatementPreview(previewUrl, selections, billToClinic, providerId) {
        if (!previewUrl || !selections || selections.length === 0) {
            return;
        }
        postStatementPreview(previewUrl, JSON.stringify(selections), billToClinic, providerId);
    }

    /**
     * Reads a single statement reference payload from an element's data attributes.
     *
     * @param {HTMLElement} element DOM element carrying data-demographic-no and data-recipient-id
     * @returns {{demographicNumber: number, recipientId: string} | null}
     */
    function readStatementRef(element) {
        if (!element || !element.dataset) {
            return null;
        }
        const demographicNumber = Number(element.dataset.demographicNo);
        if (!Number.isSafeInteger(demographicNumber) || demographicNumber <= 0) {
            return null;
        }
        const recipientId = element.dataset.recipientId ? String(element.dataset.recipientId).trim() : '';
        return {
            demographicNumber: demographicNumber,
            recipientId: recipientId
        };
    }

    /**
     * Initializes controls on the BC private billing statement list view.
     */
    function initStatementListView() {
        const container = document.getElementById('carlos-bc-private-billing-container');
        if (!container) {
            return;
        }

        const listUrl = container.dataset.listUrl || '';
        const previewUrl = container.dataset.previewUrl || '';
        // The provider the rows are for. The select can differ: a browser that returns to this page puts back the
        // choice that led away from it.
        const listedProviderId = container.dataset.providerId || '%';
        const providerFilter = document.getElementById('carlos-bc-provider-filter');
        const billToClinicToggle = document.getElementById('carlos-bc-bill-to-clinic');
        const printSelectedBtn = document.getElementById('carlos-bc-print-selected');
        const selectAllCheckbox = document.getElementById('carlos-bc-select-all');
        const rowCheckboxes = Array.from(document.querySelectorAll('.carlos-bc-statement-checkbox'));
        const rowPrintButtons = Array.from(document.querySelectorAll('.carlos-bc-print-row'));

        function updateSelectionState() {
            const checkedCount = rowCheckboxes.filter((cb) => cb.checked).length;
            if (printSelectedBtn) {
                printSelectedBtn.disabled = checkedCount === 0;
            }
            if (selectAllCheckbox) {
                if (rowCheckboxes.length === 0) {
                    selectAllCheckbox.checked = false;
                    selectAllCheckbox.indeterminate = false;
                } else {
                    selectAllCheckbox.checked = checkedCount === rowCheckboxes.length;
                    selectAllCheckbox.indeterminate = checkedCount > 0 && checkedCount < rowCheckboxes.length;
                }
            }
        }

        if (providerFilter) {
            providerFilter.addEventListener('change', function () {
                if (!listUrl) {
                    return;
                }
                openStatementList(listUrl, providerFilter.value);
            });
        }

        if (selectAllCheckbox) {
            selectAllCheckbox.addEventListener('change', function () {
                const targetChecked = Boolean(selectAllCheckbox.checked);
                rowCheckboxes.forEach((cb) => {
                    cb.checked = targetChecked;
                });
                updateSelectionState();
            });
        }

        rowCheckboxes.forEach((cb) => {
            cb.addEventListener('change', updateSelectionState);
        });

        if (printSelectedBtn) {
            printSelectedBtn.addEventListener('click', function () {
                const selectedRefs = rowCheckboxes
                    .filter((cb) => cb.checked)
                    .map(readStatementRef)
                    .filter((ref) => ref !== null);
                openStatementPreview(
                    previewUrl,
                    selectedRefs,
                    Boolean(billToClinicToggle && billToClinicToggle.checked),
                    listedProviderId
                );
            });
        }

        rowPrintButtons.forEach((btn) => {
            btn.addEventListener('click', function () {
                const ref = readStatementRef(btn);
                if (ref !== null) {
                    openStatementPreview(
                        previewUrl,
                        [ref],
                        Boolean(billToClinicToggle && billToClinicToggle.checked),
                        listedProviderId
                    );
                }
            });
        });

        updateSelectionState();
    }

    /**
     * Initializes toolbar controls on the BC private billing printable preview view.
     */
    function initStatementPreviewView() {
        const toolbar = document.getElementById('bcPrivateBillingPreviewToolbar');
        if (!toolbar) {
            return;
        }

        const listUrl = toolbar.dataset.listUrl || '';
        const previewUrl = toolbar.dataset.previewUrl || '';
        const billIds = toolbar.dataset.billIds || '';
        const providerId = toolbar.dataset.providerId || '%';
        const printBtn = document.getElementById('btnPrintStatements');
        const backBtn = document.getElementById('btnBackToStatements');
        const billToClinicToggle = document.getElementById('cbPreviewBillToClinic');

        if (printBtn) {
            printBtn.addEventListener('click', function () {
                window.print();
            });
        }

        if (backBtn) {
            backBtn.addEventListener('click', function () {
                if (listUrl) {
                    openStatementList(listUrl, providerId);
                }
            });
        }

        if (billToClinicToggle) {
            billToClinicToggle.addEventListener('change', function () {
                if (!previewUrl || !billIds) {
                    return;
                }
                postStatementPreview(previewUrl, billIds, billToClinicToggle.checked, providerId);
            });
        }
    }

    function init() {
        initStatementListView();
        initStatementPreviewView();
    }

    if (typeof document !== 'undefined') {
        if (document.readyState === 'loading') {
            document.addEventListener('DOMContentLoaded', init);
        } else {
            init();
        }
    }
})();
