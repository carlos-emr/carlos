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
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/admin/securityaddarecord.jsp and js/checkPassword.js.jsp.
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
        const providerSelect = document.getElementById('provider_no');
        const selectedOption = providerSelect && providerSelect.options[providerSelect.selectedIndex];
        if (selectedOption && selectedOption.className === 'providerSecurity1') {
            window.alert(m.providerHasSecurityRecord);
            return false;
        }

        const userName = form.elements.namedItem('user_name');
        if (userName.value === '') {
            window.alert(m.userNameLabel + ' ' + m.isRequired);
            focusField(form, 'user_name');
            return false;
        }
        const password = form.elements.namedItem('password');
        if (password.value === '') {
            window.alert(m.passwordLabel + ' ' + m.isRequired);
            focusField(form, 'password');
            return false;
        }
        if (!settings.ignorePasswordRequirements && !validatePassword(password.value)) {
            focusField(form, 'password');
            return false;
        }
        const conPassword = form.elements.namedItem('conPassword');
        if (password.value !== conPassword.value) {
            window.alert(m.passwordNotConfirmed);
            focusField(form, 'conPassword');
            return false;
        }
        if (form.elements.namedItem('provider_no').value === '') {
            window.alert(m.providerNoLabel + ' ' + m.isRequired);
            return false;
        }
        const roleName = form.elements.namedItem('role_name');
        if (roleName.value === '') {
            window.alert(m.roleLabel + ' ' + m.isRequired);
            roleName.focus();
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
            const pinIsRequired = form.elements.namedItem('pinIsRequired');
            const remoteLock = form.elements.namedItem('b_RemoteLockSet');
            const localLock = form.elements.namedItem('b_LocalLockSet');
            const pin = form.elements.namedItem('pin');
            const conPin = form.elements.namedItem('conPin');
            const pinRequired = (pinIsRequired && pinIsRequired.value === '1')
                || (remoteLock && remoteLock.checked)
                || (localLock && localLock.checked);
            if (pinRequired && pin.value === '') {
                window.alert(m.pinLabel + ' ' + m.isRequired);
                focusField(form, 'pin');
                return false;
            }
            if (pin.value !== '' && !validatePin(pin.value)) {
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

    function handleMfaChange(checkbox) {
        const mfaNote = document.getElementById('mfaNote');
        if (mfaNote) {
            mfaNote.style.display = checkbox.checked ? 'inline' : 'none';
        }
        if (settings && settings.legacyPinEnabled) {
            const checked = checkbox.checked;
            ['b_RemoteLockSet', 'b_LocalLockSet', 'pin', 'conPin'].forEach((name) => {
                const el = document.getElementsByName(name)[0];
                if (el) {
                    el.disabled = checked;
                }
            });
        }
    }

    carlosPage.start('admin.securityAddRecord', (form) => {
        settings = JSON.parse(form.dataset.settings);
        focusField(form, 'user_name');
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
        'admin.securityAddRecord.mfaChange': (checkbox) => {
            handleMfaChange(checkbox);
        }
    });

    carlosPage.on('submit', {
        'admin.securityAddRecord.submit': (form, event) => {
            if (!settings || !validateForm(form)) {
                event.preventDefault();
            }
        }
    });
}());
