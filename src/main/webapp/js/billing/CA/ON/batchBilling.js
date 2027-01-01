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
 * Modifications by CARLOS Contributors, 2026: derived from billing/CA/ON/batchBilling.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    var listUrl = '';
    var selected = false;

    // Ticks every row, or unticks every row. A row the last Generate refused (marked data-refused) is not ticked
    // by it: ticked again, it would make the next Generate refuse the whole batch once more and bill nothing.
    // It can still be ticked by hand.
    function selectAll() {
        var checkboxes = document.getElementsByName('bill');

        for (var idx = 0; idx < checkboxes.length; ++idx) {
            if (selected) {
                checkboxes[idx].checked = false;
            } else if (!checkboxes[idx].hasAttribute('data-refused')) {
                checkboxes[idx].checked = true;
            }
        }

        selected = !selected;
    }

    function showProvider(provider) {
        var serviceCode = document.getElementById('service_code').value;

        if (provider !== '#') {
            window.location = listUrl + '?provider_no=' + encodeURIComponent(provider)
                + '&service_code=' + encodeURIComponent(serviceCode);
        }
    }

    carlosPage.start('billing.batch', function (container) {
        listUrl = container.dataset.listUrl || '';
        if (container.dataset.flatpickr === 'true' && typeof flatpickr === 'function') {
            flatpickr('#BillDate', { dateFormat: 'Y-m-d', allowInput: true });
        }
        // Guard for standalone loads where the EMR-chrome resizeIframe
        // wrapper isn't on parent.parent — see billingONCorrection.jsp
        // for the same pattern.
        try {
            if (window.parent && window.parent.parent
                    && typeof window.parent.parent.resizeIframe === 'function') {
                window.parent.parent.resizeIframe(document.documentElement.scrollHeight + 300);
            }
        } catch (e) {
            // Cross-origin or detached frame — nothing to size.
        }
    });

    carlosPage.on('change', {
        'billing.batch.showProvider': function (select) {
            showProvider(select.value);
        }
    });

    carlosPage.on('keydown', {
        'billing.batch.blockEnter': function (container, event) {
            if (event.key === 'Enter' && event.target.tagName === 'INPUT'
                    && !['submit', 'button', 'image', 'reset', 'file'].includes(event.target.type)) {
                event.preventDefault();
            }
        }
    });

    carlosPage.on('click', {
        'billing.batch.selectAll': function () {
            selectAll();
        },
        'billing.batch.confirmRemove': function (button, event) {
            if (!window.confirm(button.dataset.confirmMessage || '')) {
                event.preventDefault();
            }
        }
    });
}());
