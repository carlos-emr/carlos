/**
 * Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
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
 * Modifications by CARLOS Contributors, 2026: derived from billingONfavourite.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    function upCaseCtrl(ctrl) {
        ctrl.value = ctrl.value.toUpperCase();
    }

    function isServiceCode(s) {
        if (s.length === 0) return true;
        if (s.length !== 5) return false;
        if (s.charAt(0) < 'A' || s.charAt(0) > 'Z') return false;
        if (s.charAt(4) < 'A' || s.charAt(4) > 'Z') return false;
        for (let i = 1; i < 4; i++) {
            const c = s.charAt(i);
            if (c < '0' || c > '9') return false;
        }
        return true;
    }

    function isNumber(s) {
        for (let i = 0; i < s.length; i++) {
            const c = s.charAt(i);
            if (c !== '.' && (c < '0' || c > '9')) return false;
        }
        return true;
    }

    function checkAllFields(i18n) {
        const form = document.forms['baseurl'];
        for (const code of form.querySelectorAll('input[name="serviceCode"]')) {
            if (!isServiceCode(code.value)) {
                alert(i18n.alertCode);
                return false;
            }
        }
        for (const number of form.querySelectorAll('input[name="serviceUnit"], input[name="serviceAt"]')) {
            if (!isNumber(number.value)) {
                alert(i18n.alertNum);
                return false;
            }
        }
        const dx = form.elements['dx'];
        if (dx && dx.value.length > 0 && (!isNumber(dx.value) || dx.value.length !== 3)) {
            alert(i18n.alertDx);
            return false;
        }
        return true;
    }

    function renderCodeItem(ul, item) {
        const li = jQuery('<li>').addClass('ui-menu-item');
        const inner = jQuery('<div>').addClass('billing-ac-item');
        inner.append(
            jQuery('<strong>').text(item.code || ''),
            document.createTextNode(' \u2013 ' + (item.description || item.label || ''))
        );
        li.append(inner).appendTo(ul);
        return li;
    }

    // maxCodeLength (optional): the dx inputs double as the saved favourite value, whose
    // maxlength is widened so description searches (e.g. "hypertension") fit; a term left
    // behind without picking a suggestion must never be saved as a code, so anything
    // longer than a real code is cleared on blur.
    function initCodeAutocomplete(ctx, $inputs, ajaxUrl, maxCodeLength) {
        $inputs.each(function () {
            const $input = jQuery(this);
            const inst = $input.autocomplete({
                source: function (request, response) {
                    jQuery.getJSON(ctx + ajaxUrl, { term: request.term }, response);
                },
                minLength: 2,
                delay: 250,
                select: function (event, ui) {
                    this.value = ui.item.code.toUpperCase();
                    return false;
                },
                change: function (event, ui) {
                    if (maxCodeLength && !ui.item && this.value.length > maxCodeLength) {
                        this.value = '';
                    }
                }
            }).data('ui-autocomplete');
            if (inst) {
                inst._renderItem = renderCodeItem;
            }
        });
    }

    function focusFavouriteName() {
        const form = document.forms['baseurl'];
        if (form && form.elements['name']) {
            form.elements['name'].focus();
            form.elements['name'].select();
        }
    }

    carlosPage.on('blur', {
        'billing.favourite.upperCase': function (control) {
            upCaseCtrl(control);
        }
    });

    carlosPage.start('billing.favourite', function (config) {
        const i18n = {
            confirmDelete: config.dataset.confirmDelete || '',
            confirmSave: config.dataset.confirmSave || '',
            alertCode: config.dataset.alertCode || '',
            alertNum: config.dataset.alertNum || '',
            alertDx: config.dataset.alertDx || ''
        };
        const ctx = config.dataset.contextPath || '';

        const btnDelete = document.getElementById('btnDelete');
        if (btnDelete) {
            btnDelete.addEventListener('click', function (e) {
                if (!confirm(i18n.confirmDelete)) {
                    e.preventDefault();
                }
            });
        }

        const btnSave = document.getElementById('btnSave');
        if (btnSave) {
            btnSave.addEventListener('click', function (e) {
                if (!checkAllFields(i18n) || !confirm(i18n.confirmSave)) {
                    e.preventDefault();
                }
            });
        }

        if (document.readyState === 'complete') {
            focusFavouriteName();
        } else {
            window.addEventListener('load', focusFavouriteName, { once: true });
        }

        jQuery(function () {
            initCodeAutocomplete(
                ctx,
                jQuery("input[name='serviceCode']"),
                '/billing/CA/ON/ViewBillingCodeSearchAjax'
            );
            // Favourite dx codes remain capped at 4 characters when saved.
            initCodeAutocomplete(
                ctx,
                jQuery("input[name='dx'], input[name='dx1'], input[name='dx2']"),
                '/billing/CA/ON/ViewBillingDigSearchAjax',
                4
            );
        });
    });
}());
