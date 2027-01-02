/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
(function () {
    'use strict';

    let settings = {};
    let pharmacySaving = false;
    let routeMatcher = null;

    function escapePattern(text) {
        return text.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
    }

    function showPharmacyPhoneErrors(errors) {
        let first;
        for (const name of ['pharmacyPhone1', 'pharmacyPhone2', 'pharmacyFax']) {
            const message = typeof errors[name] === 'string' ? errors[name] : '';
            if (!message) {
                continue;
            }
            const input = document.getElementById(name);
            const notice = document.getElementById(name + 'Error');
            if (!notice.textContent) {
                const priorInvalid = input.getAttribute('aria-invalid');
                input.addEventListener('input', () => {
                    notice.textContent = '';
                    if (priorInvalid === null) {
                        input.removeAttribute('aria-invalid');
                    } else {
                        input.setAttribute('aria-invalid', priorInvalid);
                    }
                }, {once: true});
            }
            notice.textContent = message;
            input.setAttribute('aria-invalid', 'true');
            if (!first) {
                first = input;
            }
        }
        if (first) {
            first.focus();
        }
        return Boolean(first);
    }

    function reportPharmacyFailure(_event, transport, ajaxSettings) {
        if (!ajaxSettings || !routeMatcher || !routeMatcher.test(ajaxSettings.url || '')) {
            return;
        }
        if (typeof window.HideSpin === 'function') {
            window.HideSpin(true);
        }
        if (transport && transport.status === 400 && transport.responseJSON && transport.responseJSON.errors
            && showPharmacyPhoneErrors(transport.responseJSON.errors)) {
            return;
        }
        const adding = /\/addPharmacy(?:\?|$)/.test(ajaxSettings.url || '');
        const saving = /\/savePharmacy(?:\?|$)/.test(ajaxSettings.url || '');
        const uncertainAdd = adding && (!transport || !transport.status
            || (transport.status >= 200 && transport.status < 300) || transport.status >= 500);
        if (uncertainAdd || (saving && transport && transport.status >= 500)) {
            alert(settings.incompleteMessage);
        } else {
            alert(settings.refusedMessage);
        }
    }

    function savePharmacy() {
        const $ = window.jQuery;
        const form = document.getElementById('pharmacyForm');
        const submit = document.getElementById('savePharmacyButton');
        if (!form || !submit || pharmacySaving || submit.disabled) {
            return false;
        }
        const editingPharmacy = Boolean(settings.editing);
        const requestedPharmacy = settings.requestedId || '';
        if (editingPharmacy && (!requestedPharmacy || form.elements.pharmacyId.value !== requestedPharmacy)) {
            alert(settings.refusedMessage);
            return false;
        }
        if (window.carlosPhoneInput && !window.carlosPhoneInput.check(form)) {
            return false;
        }
        if (typeof window.sanitizeAllElements === 'function') {
            window.sanitizeAllElements();
        }
        if (!form.elements.pharmacyFax.value.trim()) {
            alert(settings.faxRequiredMessage);
            form.elements.pharmacyFax.focus();
            return false;
        }
        if (editingPharmacy) {
            const saveWarningStr = "WARNING - you are about to edit a pharmacy's entry in the clinic's database. Any changes will automatically apply to all patients who already have this pharmacy as a preferred pharmacy.\n\nOnly proceed if you are absolutely sure. Type \"yes\" in the box below to proceed.";
            const userInput = prompt(saveWarningStr);
            if (userInput == null || userInput.toLowerCase() !== 'yes') {
                alert('This pharmacy\'s entry has not been edited because you did not type "yes" in the previous box.');
                return false;
            }
        }
        if (!($('#pharmacyName').val() || '').trim()) {
            alert('Please fill in the name of a pharmacy');
            return false;
        }

        const data = $('#pharmacyForm').serialize();
        pharmacySaving = true;
        submit.disabled = true;

        function allowRetry() {
            pharmacySaving = false;
            submit.disabled = false;
        }

        const targetUrl = editingPharmacy ? settings.saveUrl : settings.addUrl;
        $.post(targetUrl, data, (result) => {
            if (result && result.id) {
                window.top.location.reload();
            } else if (editingPharmacy || (result && result.success === false && result.errors)) {
                allowRetry();
                alert(settings.refusedMessage);
            } else {
                alert(settings.incompleteMessage);
            }
        }, 'json').fail((transport) => {
            // An add may already have committed. Only a validation refusal is safe to resubmit.
            if (editingPharmacy || (transport && transport.status === 400
                && transport.responseJSON && transport.responseJSON.errors)) {
                allowRetry();
            }
        });
        return false;
    }

    carlosPage.start('rx.managePharmacy', (root) => {
        const $ = window.jQuery;
        settings = JSON.parse(root.dataset.settings || '{}');
        routeMatcher = new RegExp(escapePattern(settings.basePath || '/rx') + '/\\w*[Pp]harmac');
        $(document).ajaxError(reportPharmacyFailure);

        if (settings.shouldLoadDetails && settings.requestedId) {
            $.post(settings.detailsUrl, {pharmacyId: settings.requestedId}, (data) => {
                if (data && data.name) {
                    $('#pharmacyId').val(settings.requestedId);
                    $('#pharmacyName').val(data.name);
                    $('#pharmacyAddress').val(data.address);
                    $('#pharmacyCity').val(data.city);
                    $('#pharmacyProvince').val(data.province);
                    $('#pharmacyPostalCode').val(data.postalCode);
                    $('#pharmacyPhone1').val(data.phone1);
                    $('#pharmacyPhone2').val(data.phone2);
                    $('#pharmacyFax').val(data.fax);
                    $('#pharmacyEmail').val(data.email);
                    $('#pharmacyServiceLocationId').val(data.serviceLocationIdentifier);
                    $('#pharmacyNotes').val(data.notes);
                    const submit = document.getElementById('savePharmacyButton');
                    if (submit) {
                        submit.disabled = false;
                    }
                } else {
                    alert('Unable to retrieve pharmacy information');
                }
            }, 'json');
        }
    });

    carlosPage.on('click', {
        'rx.managePharmacy.save': () => {
            savePharmacy();
        }
    });
}());
