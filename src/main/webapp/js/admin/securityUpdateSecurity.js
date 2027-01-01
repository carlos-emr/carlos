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
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/admin/securityupdatesecurity.jsp and js/checkPassword.js.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let settings;

    function focusField(form, name) {
        window.focus();
        const field = form.elements.namedItem(name);
        if (field && typeof field.focus === 'function') {
            field.focus();
            if (typeof field.select === 'function') {
                field.select();
            }
        }
    }

    function validatePassword(pwd) {
        if (settings.ignorePasswordRequirements) {
            return true;
        }
        const m = settings.messages;
        if (pwd.length < settings.passwordMinLength) {
            window.alert(m.passwordLengthError + ' ' + settings.passwordMinLength + ' ' + m.symbols);
            return false;
        }
        let lower = false;
        let upper = false;
        let digits = false;
        let special = false;
        for (let i = 0; i < pwd.length; i++) {
            const s = pwd.charAt(i);
            if (!lower && settings.lowerChars.indexOf(s) > -1) {
                lower = true;
            }
            if (!upper && settings.upperChars.indexOf(s) > -1) {
                upper = true;
            }
            if (!digits && settings.digitChars.indexOf(s) > -1) {
                digits = true;
            }
            if (!special && settings.specialChars.indexOf(s) > -1) {
                special = true;
            }
        }
        const groupsUsed = (lower ? 1 : 0) + (upper ? 1 : 0) + (digits ? 1 : 0) + (special ? 1 : 0);
        if (groupsUsed < settings.passwordMinGroups) {
            window.alert(m.passwordStrengthError + ' ' + settings.passwordMinGroups + ' ' + m.passwordGroups);
            return false;
        }
        return true;
    }

    function validatePin(pin) {
        const m = settings.messages;
        if (pin.length < settings.pinMinLength) {
            window.alert(m.pinLengthError + ' ' + settings.pinMinLength + ' ' + m.digits);
            return false;
        }
        for (let i = 0; i < pin.length; i++) {
            if (settings.digitChars.indexOf(pin.charAt(i)) === -1) {
                window.alert(m.pinGroups);
                return false;
            }
        }
        return true;
    }

    function validateForm(form) {
        const m = settings.messages;
        const userName = form.elements.namedItem('user_name');
        if (userName.value === '') {
            window.alert(m.userNameLabel + ' ' + m.isRequired);
            focusField(form, 'user_name');
            return false;
        }
        if (userName.value.length > 30) {
            window.alert(m.userNameLabel + ': ' + m.atMost + ' 30 ' + m.alphaNumeric);
            focusField(form, 'user_name');
            return false;
        }
        const password = form.elements.namedItem('password');
        if (password.value === '') {
            window.alert(m.passwordLabel + ' ' + m.isRequired);
            focusField(form, 'password');
            return false;
        }
        if (password.value.length > settings.maxPasswordLength) {
            window.alert(m.passwordTooLong);
            focusField(form, 'password');
            return false;
        }
        if (new TextEncoder().encode(password.value).length > settings.maxPasswordBytes) {
            window.alert(m.passwordEncodingTooLong);
            focusField(form, 'password');
            return false;
        }
        if (password.value !== '*********' && !validatePassword(password.value)) {
            focusField(form, 'password');
            return false;
        }
        const conPassword = form.elements.namedItem('conPassword');
        if (password.value !== conPassword.value) {
            window.alert(m.passwordNotConfirmed);
            focusField(form, 'conPassword');
            return false;
        }
        const providerNo = form.elements.namedItem('provider_no');
        if (providerNo.value === '') {
            return false;
        }
        const expireSet = form.elements.namedItem('b_ExpireSet');
        const expireDate = form.elements.namedItem('date_ExpireDate');
        if (expireSet && expireSet.checked && expireDate.value.length < 10) {
            window.alert(m.dateLabel + ' ' + m.isRequired);
            focusField(form, 'date_ExpireDate');
            return false;
        }
        if (settings.legacyPinEnabled) {
            const remoteLock = form.elements.namedItem('b_RemoteLockSet');
            const localLock = form.elements.namedItem('b_LocalLockSet');
            const pin = form.elements.namedItem('pin');
            const conPin = form.elements.namedItem('conPin');
            if ((remoteLock && remoteLock.checked) || (localLock && localLock.checked)) {
                if (pin.value === '') {
                    window.alert(m.pinLabel + ' ' + m.isRequired);
                    focusField(form, 'pin');
                    return false;
                }
            }
            if (pin.value !== '****' && !validatePin(pin.value)) {
                focusField(form, 'pin');
                return false;
            }
            if (pin.value !== conPin.value) {
                window.alert(m.pinNotConfirmed);
                focusField(form, 'conPin');
                return false;
            }
        }
        return true;
    }

    function updateMfaElementsVisibility(showMfaNote, showResetMfaLink) {
        const mfaNote = document.getElementById('mfaNote');
        const resetMfa = document.getElementById('resetMfaLink');
        if (resetMfa !== null) {
            resetMfa.style.display = showResetMfaLink ? 'inline' : 'none';
        }
        if (mfaNote !== null) {
            mfaNote.style.display = showMfaNote ? 'inline' : 'none';
        }
    }

    function updatePinComponentsAccess(checked) {
        ['lockFlagsEditable', 'b_RemoteLockSet', 'b_LocalLockSet', 'pin', 'conPin'].forEach((name) => {
            const el = document.getElementsByName(name)[0];
            if (el) {
                el.disabled = checked;
            }
        });
    }

    async function handleResetMfa(securityId) {
        if (!window.confirm(settings.messages.mfaResetConfirm)) {
            return;
        }
        if (!window.CarlosCsrf || typeof window.CarlosCsrf.token !== 'function') {
            window.alert(settings.messages.mfaResetFailed);
            return;
        }
        let csrfToken;
        try {
            csrfToken = await window.CarlosCsrf.token();
        } catch (_err) {
            window.alert(settings.messages.mfaResetFailed);
            return;
        }
        if (!csrfToken) {
            window.alert(settings.messages.mfaResetFailed);
            return;
        }
        const url = settings.mfaResetUrl;
        const params = 'securityId=' + encodeURIComponent(securityId);
        fetch(url, {
            method: 'POST',
            credentials: 'same-origin',
            headers: {
                'Content-Type': 'application/x-www-form-urlencoded',
                'X-Requested-With': 'XMLHttpRequest',
                'CSRF-TOKEN': csrfToken
            },
            body: params
        }).then((response) => {
            if (response.ok) {
                updateMfaElementsVisibility(true, false);
            } else {
                window.alert(settings.messages.mfaResetFailed);
            }
        }).catch(() => {
            window.alert(settings.messages.mfaResetFailed);
        });
    }

    carlosPage.start('admin.securityUpdateSecurity', (form) => {
        settings = JSON.parse(form.dataset.settings);
        if (form.elements.namedItem('user_name')) {
            focusField(form, 'user_name');
        }
        if (window.Calendar && document.getElementById('date_ExpireDate')) {
            window.Calendar.setup({
                inputField: 'date_ExpireDate',
                ifFormat: '%Y-%m-%d',
                showsTime: false,
                button: 'date_ExpireDate_cal'
            });
        }
    });

    carlosPage.on('change', {
        'admin.securityUpdateSecurity.mfaChange': (checkbox) => {
            updateMfaElementsVisibility(checkbox.checked, checkbox.checked);
            if (settings && settings.legacyPinEnabled) {
                updatePinComponentsAccess(checkbox.checked);
            }
        }
    });

    carlosPage.on('click', {
        'admin.securityUpdateSecurity.resetMfa': (link, event) => {
            event.preventDefault();
            if (settings) {
                handleResetMfa(link.dataset.securityId);
            }
        },
        'admin.securityUpdateSecurity.delete': () => {
            const deleteForm = document.getElementById('deleteSecurityForm');
            if (deleteForm) {
                deleteForm.submit();
            }
        }
    });

    carlosPage.on('submit', {
        'admin.securityUpdateSecurity.submit': (form, event) => {
            if (!settings || !validateForm(form)) {
                event.preventDefault();
            }
        }
    });
}());
