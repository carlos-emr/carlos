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
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/provider/providerchangepassword.jsp and js/checkPassword.js.jsp.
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

    function isPasswordValid(password) {
        if (settings.ignorePasswordRequirements) {
            return true;
        }
        const messages = settings.messages;
        if (password.length < settings.passwordMinLength) {
            window.alert(messages.passwordLengthError + ' ' + settings.passwordMinLength + ' ' + messages.symbols);
            return false;
        }
        let hasLower = false;
        let hasUpper = false;
        let hasDigit = false;
        let hasSpecial = false;
        for (let i = 0; i < password.length; i++) {
            const ch = password.charAt(i);
            if (!hasLower && settings.lowerChars.indexOf(ch) > -1) {
                hasLower = true;
            }
            if (!hasUpper && settings.upperChars.indexOf(ch) > -1) {
                hasUpper = true;
            }
            if (!hasDigit && settings.digitChars.indexOf(ch) > -1) {
                hasDigit = true;
            }
            if (!hasSpecial && settings.specialChars.indexOf(ch) > -1) {
                hasSpecial = true;
            }
        }
        const groupsUsed = (hasLower ? 1 : 0) + (hasUpper ? 1 : 0) + (hasDigit ? 1 : 0) + (hasSpecial ? 1 : 0);
        if (groupsUsed < settings.passwordMinGroups) {
            window.alert(messages.passwordStrengthError + ' ' + settings.passwordMinGroups + ' ' + messages.passwordGroups);
            return false;
        }
        return true;
    }

    function checkPolicy(form) {
        const messages = settings.messages;
        const pwd1 = form.elements.namedItem('mypassword').value;
        const pwd2 = form.elements.namedItem('confirmpassword').value;
        const pin1 = settings.pinEnabled ? form.elements.namedItem('newpin').value : null;
        const pin2 = settings.pinEnabled ? form.elements.namedItem('confirmpin').value : null;

        if (pwd1 === '' && (pin1 === null || pin1 === '')) {
            window.alert(messages.passwordAndPinBlank);
            focusField(form, 'mypassword');
            return false;
        }

        if (pwd1 !== '') {
            if (form.elements.namedItem('oldpassword').value === '') {
                window.alert(messages.currentPasswordError);
                focusField(form, 'oldpassword');
                return false;
            }
            if (!isPasswordValid(pwd1)) {
                focusField(form, 'mypassword');
                return false;
            }
            if (pwd1 !== pwd2) {
                window.alert(messages.passwordConfirmError);
                focusField(form, 'confirmpassword');
                return false;
            }
        }

        if (!settings.pinEnabled) {
            return true;
        }

        if (pin1 !== '') {
            if (form.elements.namedItem('pin').value === '') {
                window.alert(messages.currentPinError);
                focusField(form, 'pin');
                return false;
            }
            if (pin1.length < settings.pinMinLength) {
                window.alert(messages.pinLengthError + ' ' + settings.pinMinLength + ' ' + messages.digits);
                return false;
            }
            if (pin1 !== pin2) {
                window.alert(messages.pinConfirmError);
                focusField(form, 'confirmpin');
                return false;
            }
        }

        return true;
    }

    carlosPage.start('provider.changePassword', (form) => {
        settings = JSON.parse(form.dataset.settings);
    });

    carlosPage.on('submit', {
        'provider.checkPasswordPolicy': (form, event) => {
            if (!settings || !checkPolicy(form)) {
                event.preventDefault();
            }
        }
    });
}());
