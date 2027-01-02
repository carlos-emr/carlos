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
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let settings = {
        findVaccineLotsUrl: '',
        isCvc: false,
        foundByLotNumber: false,
        initialBrandSnomedId: ''
    };
    let warnOnWindowClose = true;
    let lookupExpiry = '';
    let cvcLookupSequence = 0;

    function isHidden(el) {
        return !el || el.style.display === 'none' || el.classList.contains('prevention-hidden');
    }

    function showItem(id) {
        const el = document.getElementById(id);
        if (el) {
            el.classList.remove('prevention-hidden');
            el.style.display = '';
        }
    }

    function hideItem(id) {
        const el = document.getElementById(id);
        if (el) {
            el.classList.remove('prevention-block');
            el.classList.add('prevention-hidden');
            el.style.display = 'none';
        }
    }

    function showHideNextDate(id, nextDate, neverWarn) {
        const container = document.getElementById(id);
        if (!container) {
            return;
        }
        if (isHidden(container)) {
            showItem(id);
        } else {
            hideItem(id);
            const nextDateField = document.getElementById(nextDate);
            if (nextDateField) {
                nextDateField.value = '';
            }
            const neverWarnBox = document.getElementById(neverWarn);
            if (neverWarnBox) {
                neverWarnBox.checked = false;
            }
        }
    }

    function disableifchecked(ele, nextDate) {
        const nextDateField = document.getElementById(nextDate);
        if (!nextDateField) {
            return;
        }
        nextDateField.disabled = !!(ele && ele.checked);
    }

    function hideExtraName(ele) {
        if (!ele || !ele.options || ele.selectedIndex < 0) {
            return;
        }
        if (ele.options[ele.selectedIndex].value != -1) {
            hideItem('providerName');
        } else {
            showItem('providerName');
            const providerName = document.getElementById('providerName');
            if (providerName) {
                providerName.focus();
            }
        }
    }

    function updateLotNr(elem) {
        if (!elem || !elem.options || elem.selectedIndex < 0) {
            return;
        }
        if (elem.options[elem.selectedIndex].value != -1) {
            hideItem('lot');
        } else {
            const lot = document.getElementById('lot');
            if (lot) {
                lot.value = '';
                showItem('lot');
                lot.focus();
            }
        }
    }

    function hideLotDrop(elem) {
        if (!elem) {
            return;
        }
        let bFound = 0;
        const lotEl = document.getElementById('lot');
        const lotNr = lotEl ? lotEl.value : '';
        const summary = document.getElementById('summary');
        if (typeof summary !== 'undefined' && summary !== null) {
            if (lotNr.length === 0) {
                if (elem.options[0].value != -1) {
                    elem.options[elem.options.length - 1].selected = true;
                    return;
                }
                hideItem('lotDrop');
                showItem('lot');
                return;
            }
        }
        if (lotNr.length > 0) {
            for (let i = 0; i < elem.length; i++) {
                if (elem.options[i].value === lotNr) {
                    bFound = 1;
                    break;
                }
            }
        }
        if (elem.options[0].value == -1) {
            hideItem('lotDrop');
            showItem('lot');
        } else if (!bFound && lotNr.length > 0) {
            elem.options[elem.options.length - 1].selected = true;
        } else if (elem.options[elem.selectedIndex].value != -1) {
            hideItem('lot');
        }
    }

    function copyLot() {
        var cvcNameEl = document.getElementById('cvcName');
        var selectedOption = cvcNameEl ? cvcNameEl.options[cvcNameEl.selectedIndex] : null;
        var cvcNameVal = selectedOption ? selectedOption.value : undefined;
        var cvcLot = document.getElementById('cvcLot');
        if (cvcNameVal !== undefined && cvcNameVal !== '-1') {
            document.getElementById('name').value = selectedOption.text;
            if (cvcLot && cvcLot.style.display !== 'none') {
                document.getElementById('lot').value = cvcLot.value;
            }
        }
    }

    function cancelCloseWarning() {
        warnOnWindowClose = false;
    }

    function displayCloseWarning(event) {
        if (warnOnWindowClose) {
            event.preventDefault();
            event.returnValue = 'Are you sure you want to close this window?';
            return event.returnValue;
        }
    }

    function checkCvcLots() {
        const picker = document.getElementById('cvcLot');
        if (!picker) {
            return true;
        }
        const date = document.getElementById('prevDate');
        const warning = document.getElementById('cvcLotWarning');
        if (isHidden(picker)) {
            const lot = document.getElementById('lot');
            warning.hidden = !(lookupExpiry && lot.value.trim() === lot.defaultValue.trim() && lookupExpiry < date.value);
            return warning.hidden;
        }
        for (const option of picker.options) {
            const expiry = option.getAttribute('expiryDate');
            const unchanged = option.dataset.recorded && date.value === date.defaultValue;
            // ISO dates sort chronologically. Blank and undated lots remain available.
            option.disabled = !!expiry && expiry < date.value && !unchanged;
            option.text = option.disabled ? option.value + ' (' + expiry + ')' : option.value;
        }
        // A date change or lot-number lookup can leave a disabled option selected.
        // Retain it visibly for correction rather than saving a different (or empty) lot.
        const valid = !picker.options[picker.selectedIndex]?.disabled;
        warning.hidden = valid;
        return valid;
    }

    function updateCvcLot() {
        const cvcLot = document.getElementById('cvcLot');
        const selected = cvcLot ? cvcLot.options[cvcLot.selectedIndex] : null;
        const field = document.getElementById('expiryDate');
        // Re-selecting the recorded lot must not replace its expiry after a catalogue correction.
        field.value = selected?.dataset.recorded ? field.defaultValue : (selected?.getAttribute('expiryDate') || '');
        checkCvcLots();
    }

    function updateManualCvcLot() {
        if (!lookupExpiry) {
            return;
        }
        const lot = document.getElementById('lot');
        document.getElementById('expiryDate').value = lot.value.trim() === lot.defaultValue.trim() ? lookupExpiry : '';
        checkCvcLots();
    }

    function changeCVCName(source) {
        const cvcName = document.getElementById('cvcName');
        const expiryField = document.getElementById('expiryDate');
        // A lot-number lookup can resolve to a generic with no brand picker.
        // Check its known expiry even while waiting for (or without) a lot list.
        lookupExpiry = source === 'lookup' && expiryField ? expiryField.defaultValue : '';
        if (!cvcName) {
            checkCvcLots();
            return;
        }
        const lookupSequence = ++cvcLookupSequence;
        document.getElementById('cvcLotWarning').hidden = true;

        const snomedId = cvcName.value;
        const lot = document.getElementById('lot');
        const cvcLot = document.getElementById('cvcLot');
        const unknownName = document.getElementById('unknownName');
        const name = document.getElementById('name');

        if (snomedId === '-1') {
            if (!source) {
                lot.value = '';
                expiryField.value = '';
            }
            showItem('lot');
            hideItem('cvcLot');
            checkCvcLots();
            if (unknownName) {
                showItem('unknownName');
            }
        } else if (snomedId === '0') {
            if (name) {
                showItem('name');
            }
        } else {
            if (unknownName) {
                hideItem('unknownName');
            }
            // Capture restoration state for this request. A later vaccine change must
            // neither reuse the previous vaccine's lot nor consume its pending response.
            const initialLot = source ? lot.defaultValue : '';
            lot.value = initialLot;
            expiryField.value = source ? expiryField.defaultValue : '';
            hideItem('cvcLot');
            cvcLot.innerHTML = '';
            showItem('lot');
            checkCvcLots();

            carlosPage.send(settings.findVaccineLotsUrl, {snomedConceptId: snomedId})
                .then((response) => response.json())
                .then((data) => {
                    if (lookupSequence !== cvcLookupSequence) {
                        return;
                    }
                    if (data !== null && Array.isArray(data) && data.length > 0) {
                        hideItem('lot');
                        showItem('cvcLot');
                        cvcLot.innerHTML = '';
                        cvcLot.appendChild(new Option('', ''));

                        for (let x = 0; x < data.length; x++) {
                            const item = data[x];
                            // Use the clinic's calendar day, not the browser's local time.
                            const output = item.expiryDate?.date || '';
                            const opt = document.createElement('option');
                            opt.value = item.lotNumber;
                            opt.setAttribute('expiryDate', output);
                            opt.text = item.lotNumber;

                            if (item.lotNumber === initialLot) {
                                opt.selected = true;
                                if (source === 'edit') {
                                    opt.dataset.recorded = 'true';
                                }
                            }
                            cvcLot.appendChild(opt);
                        }
                        if (initialLot && cvcLot.value !== initialLot) {
                            // A recorded historical lot can disappear from the refreshed
                            // catalogue. Keep its stored value instead of erasing it on save.
                            hideItem('cvcLot');
                            showItem('lot');
                        } else {
                            updateCvcLot();
                        }
                    } else {
                        hideItem('cvcLot');
                        cvcLot.innerHTML = '';
                        showItem('lot');
                    }
                }).catch((error) => {
                    if (lookupSequence !== cvcLookupSequence) {
                        return;
                    }
                    hideItem('cvcLot');
                    cvcLot.innerHTML = '';
                    showItem('lot');
                    console.error(error.message);
                });
        }
    }

    function validatePreventionDate() {
        const prevDateInput = document.getElementById('prevDate');
        if (!prevDateInput) {
            return true;
        }
        if (!prevDateInput.value) {
            prevDateInput.setCustomValidity('Date is required');
            return false;
        }
        prevDateInput.setCustomValidity('');
        return true;
    }

    function handleFormSubmission(event) {
        if (!validatePreventionDate()) {
            return false;
        }
        if (event.submitter?.id !== 'deletePrevention' && !checkCvcLots()) {
            const picker = document.getElementById('cvcLot');
            (isHidden(picker) ? document.getElementById('lot') : picker).focus();
            return false;
        }
        copyLot();
        cancelCloseWarning();
        return true;
    }

    function changeSite(el) {
        const val = el.options[el.selectedIndex].value;
        const location2 = document.getElementById('location2');
        if (val === 'Other') {
            showItem('locationDiv');
        } else {
            hideItem('locationDiv');
            if (location2) {
                location2.value = '';
            }
        }
    }

    function installLogoutListener() {
        function handleLogoutSignal() {
            cancelCloseWarning();
            try {
                window.close();
            } catch (ignored) {
                // Closing may be blocked by browser policy.
            }
        }
        try {
            const logoutChannel = new BroadcastChannel('carlos_logout');
            logoutChannel.onmessage = (e) => {
                if (e.data === 'logout') {
                    handleLogoutSignal();
                }
            };
        } catch (ignored) {
            // BroadcastChannel may be unavailable in restricted contexts.
        }
        window.addEventListener('storage', (e) => {
            if (e.key === 'carlos_logout_signal' && e.newValue !== null) {
                handleLogoutSignal();
            }
        });
    }

    window.addEventListener('beforeunload', displayCloseWarning);

    carlosPage.start('prevention.addData', (root) => {
        if (root.dataset.settings) {
            settings = JSON.parse(root.dataset.settings);
        }
        disableifchecked(document.getElementById('neverWarn'), 'nextDate');
        hideExtraName(document.getElementById('providerDrop'));
        hideLotDrop(document.getElementById('lotDrop'));
        if (settings.foundByLotNumber) {
            changeCVCName('lookup');
        } else if (settings.initialBrandSnomedId) {
            const cvcName = document.getElementById('cvcName');
            if (cvcName) {
                cvcName.value = settings.initialBrandSnomedId;
                changeCVCName('edit');
            }
        }
        installLogoutListener();
    });

    carlosPage.on('click', {
        'prevention.setCompleted': (radio) => {
            const drop = document.getElementById('providerDrop');
            if (drop) {
                drop.value = radio.dataset.providerNo || '';
                hideExtraName(drop);
            }
        },
        'prevention.setCompletedExternal': () => {
            const drop = document.getElementById('providerDrop');
            if (drop) {
                drop.value = '-1';
                hideExtraName(drop);
            }
        },
        'prevention.toggleNextDate': () => {
            showHideNextDate('nextDateDiv', 'nextDate', 'neverWarn');
        }
    });

    carlosPage.on('change', {
        'prevention.providerChange': (select) => {
            hideExtraName(select);
        },
        'prevention.cvcNameChange': () => {
            changeCVCName();
        },
        'prevention.siteChange': (select) => {
            changeSite(select);
        },
        'prevention.cvcLotChange': () => {
            updateCvcLot();
        },
        'prevention.lotDropChange': (select) => {
            updateLotNr(select);
        },
        'prevention.neverWarnChange': (checkbox) => {
            disableifchecked(checkbox, 'nextDate');
        },
        'prevention.prevDateInput': () => {
            checkCvcLots();
        }
    });

    carlosPage.on('input', {
        'prevention.prevDateInput': () => {
            checkCvcLots();
        },
        'prevention.manualLotInput': () => {
            updateManualCvcLot();
        },
        'prevention.doseInput': (field) => {
            if (window.RxInputValidation && typeof window.RxInputValidation.showDoseNotation === 'function') {
                window.RxInputValidation.showDoseNotation(field, field.dataset.target);
            }
        }
    });

    carlosPage.on('submit', {
        'prevention.submit': (form, event) => {
            if (!handleFormSubmission(event)) {
                event.preventDefault();
            }
        }
    });
}());
