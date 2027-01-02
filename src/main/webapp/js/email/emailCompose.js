/*
 * Copyright (c) 2023 Magenta Health. All Rights Reserved.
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
 * SPDX-License-Identifier: GPL-3.0-or-later
 * CARLOS EMR Project - https://github.com/carlos-emr/carlos
 */
(function () {
    'use strict';

    let config = {};

    function numSetting(key, fallback) {
        const parsed = Number.parseInt(config[key] || '', 10);
        return Number.isNaN(parsed) ? fallback : parsed;
    }

    function validateEmailForm() {
        if (!validateForm()) {
            return false;
        }
        if (document.getElementById('unconfirmedEmailCopy').value === 'true'
                && !window.confirm(config.msgUnconfirmedCopyConfirm || '')) {
            return false;
        }
        if (typeof window.ShowSpin === 'function') {
            window.ShowSpin(true);
        }
        return true;
    }

    function validateForm() {
        const subjectEmail = document.getElementById('subjectEmail');
        const bodyEmail = document.getElementById('bodyEmail');
        const isEncrypted = document.getElementById('encryptionSwitch').checked;
        const encryptedMessage = document.getElementById('encryptedMessage');
        const hasEncryptedMessage = encryptedMessage ? encryptedMessage.value.trim() !== '' : false;
        const isAttachmentEncrypted = document.getElementById('encryptAttachmentSwitch').checked;
        const emailPDFPassword = document.getElementById('emailPDFPassword');
        const emailPDFPasswordClue = document.getElementById('emailPDFPasswordClue');
        const hasAttachments = document.querySelectorAll('.emailAttachmentItem').length > 0;
        const totalSender = document.getElementById('totalSenderEmails');
        const totalRecipient = document.getElementById('totalRecipintEmails');
        const hasSender = totalSender && Number(totalSender.value) > 0;
        const hasRecipient = totalRecipient && Number(totalRecipient.value) > 0;

        if (!hasSender || !hasRecipient) {
            return false;
        }

        const errors = {};

        validateField(subjectEmail, config.msgSubjectRequired, errors, 'subjectError');
        validateField(bodyEmail, config.msgBodyRequired, errors, 'bodyError');
        if (isEncrypted) {
            if (hasEncryptedMessage || (hasAttachments && isAttachmentEncrypted)) {
                if (emailPDFPassword) {
                    validateField(emailPDFPassword, config.msgPasswordRequired, errors, 'emailPDFPasswordError');
                }
                if (emailPDFPasswordClue) {
                    validateField(emailPDFPasswordClue, config.msgClueRequired, errors, 'emailPDFPasswordClueError');
                }
            } else {
                clearError('emailPDFPasswordError');
                clearError('emailPDFPasswordClueError');
            }
        }

        clearError('encryptedMessageError');
        clearError('internalCommentError');
        checkLength(subjectEmail, 'chars', numSetting('maxSubjectChars', 1024),
            config.msgSubjectTooLong, errors, 'subjectError');
        checkLength(bodyEmail, 'bytes', numSetting('maxBlobTextUtf8Bytes', 49149),
            config.msgBodyTooLong, errors, 'bodyError');
        if (isEncrypted) {
            if (encryptedMessage) {
                checkLength(encryptedMessage, 'bytes', numSetting('maxBlobTextUtf8Bytes', 49149),
                    config.msgEncryptedMessageTooLong, errors, 'encryptedMessageError');
            }
            if (hasEncryptedMessage || (hasAttachments && isAttachmentEncrypted)) {
                if (emailPDFPassword) {
                    checkLength(withoutControlChars(emailPDFPassword), 'chars', numSetting('maxPasswordChars', 50),
                        config.msgPasswordTooLong, errors, 'emailPDFPasswordError');
                }
                if (emailPDFPasswordClue) {
                    checkLength(withoutControlChars(emailPDFPasswordClue), 'chars', numSetting('maxPasswordClueChars', 1024),
                        config.msgClueTooLong, errors, 'emailPDFPasswordClueError');
                }
            }
        }
        const addFullNoteOption = document.getElementById('addFullNoteOption');
        if (addFullNoteOption && addFullNoteOption.checked) {
            checkLength(document.getElementById('internalComment'), 'bytes', numSetting('maxBlobTextUtf8Bytes', 49149),
                config.msgInternalCommentTooLong, errors, 'internalCommentError');
        }

        return Object.keys(errors).length === 0;
    }

    function validateField(field, errorMessage, errors, errorElementId) {
        clearError(errorElementId);
        if (!field) {
            return;
        }
        if (field.value.trim() === '') {
            errors[field.name] = errorMessage;
            displayError(errorElementId, errorMessage);
        } else if (field.value.trim().length < 5 && field.id === 'emailPDFPassword') {
            const minMsg = config.msgPasswordMinLength || errorMessage;
            errors[field.name] = minMsg;
            displayError(errorElementId, minMsg);
        }
    }

    // Size of a field as the database counts it: code points for varchar columns (utf8mb4),
    // UTF-8 bytes for Base64-encoded BLOB columns, counting line breaks as CRLF.
    function measureLength(value, unit) {
        const submitted = value.replace(/\r\n|\r|\n/g, '\r\n');
        return unit === 'bytes' ? new TextEncoder().encode(submitted).length : Array.from(submitted).length;
    }

    // Matches EmailAttachmentSettings.sanitizePassword on the server (ASCII control chars stripped).
    function withoutControlChars(field) {
        return {name: field.name, value: field.value.replace(/[\x00-\x1F\x7F]/g, '')};
    }

    function checkLength(field, unit, limit, messageTemplate, errors, errorElementId) {
        if (!field || errors[field.name]) {
            return;
        }
        const length = measureLength(field.value, unit);
        if (length > limit) {
            const errorMessage = (messageTemplate || '')
                .replace('{0}', length.toLocaleString())
                .replace('{1}', limit.toLocaleString());
            errors[field.name] = errorMessage;
            displayError(errorElementId, errorMessage);
        }
    }

    function displayError(errorElementId, errorMessage) {
        const errorElement = document.getElementById(errorElementId);
        if (!errorElement) {
            return;
        }
        errorElement.textContent = errorMessage || '';
        if (errorElement.parentNode && errorElement.parentNode.firstElementChild) {
            errorElement.parentNode.firstElementChild.classList.add('is-invalid');
        }
        window.setTimeout(() => {
            errorElement.scrollIntoView({block: 'center'});
        }, 100);
    }

    function clearError(errorElementId) {
        const errorElement = document.getElementById(errorElementId);
        if (!errorElement) {
            return;
        }
        errorElement.textContent = '';
        if (errorElement.parentNode && errorElement.parentNode.firstElementChild) {
            errorElement.parentNode.firstElementChild.classList.remove('is-invalid');
        }
    }

    function showEncryptionOptions() {
        const checkbox = document.getElementById('encryptionSwitch');
        const label = document.getElementById('isEncryption');
        document.getElementById('encryptionOptions').classList.toggle('d-none', !checkbox.checked);
        document.getElementById('isEmailEncrypted').value = checkbox.checked ? 'true' : 'false';
        label.textContent = checkbox.checked ? (config.msgStateOn || '') : (config.msgStateOff || '');
        label.classList.toggle('off', !checkbox.checked);
        document.getElementById('encryptionDisabledWarning').classList.toggle('d-none', checkbox.checked);
    }

    function toggleEncryptAttachmentStatus(checkbox) {
        document.getElementById('isEmailAttachmentEncrypted').value = checkbox.checked ? 'true' : 'false';
    }

    function removeReceiverEmail(button) {
        const container = document.getElementById('receiverEmailsContainer');
        const formGroup = button.closest('.mb-3');
        if (container && formGroup) {
            if (container.children.length > 1) {
                container.removeChild(formGroup);
            } else {
                window.alert(config.msgMinimumRecipient || '');
            }
        }
    }

    function openEFormAfterSend() {
        if (config.openEform === 'true' && config.openEformUrl) {
            window.open(config.openEformUrl, '_blank', 'width=800,height=600');
        }
    }

    function autoSendEmail() {
        const form = document.getElementById('emailComposeForm');
        if (config.autoSend === 'true' && form && validateForm()) {
            if (typeof window.ShowSpin === 'function') {
                window.ShowSpin(true);
            }
            form.submit();
        }
    }

    function convertAttachmentSize() {
        const sizeElements = document.getElementsByClassName('attachmentSize');
        for (let i = 0; i < sizeElements.length; i++) {
            let sizeInBytes = Number.parseFloat(sizeElements[i].textContent);
            let attachmentSize;
            if (Number.isNaN(sizeInBytes) || sizeInBytes <= 0) {
                attachmentSize = '0bytes';
            } else {
                const units = ['bytes', 'KB', 'MB'];
                let j = 0;
                while (sizeInBytes >= 1024 && j < units.length - 1) {
                    sizeInBytes /= 1024;
                    j++;
                }
                attachmentSize = sizeInBytes.toFixed(1) + units[j];
            }
            sizeElements[i].textContent = attachmentSize;
        }
    }

    function displayErrorOnInvalidEmail() {
        const totalSender = document.getElementById('totalSenderEmails');
        const totalRecipient = document.getElementById('totalRecipintEmails');
        const totalInvalid = document.getElementById('totalInvalidRecipintEmails');
        const hasSender = totalSender && Number(totalSender.value) > 0;
        const hasValidRecipient = totalRecipient && Number(totalRecipient.value) > 0;
        const hasInvalidRecipient = totalInvalid && Number(totalInvalid.value) > 0;

        if (!hasSender || !hasValidRecipient || hasInvalidRecipient) {
            const modalEl = document.getElementById('errorMessageModal');
            if (modalEl && window.bootstrap && window.bootstrap.Modal) {
                new window.bootstrap.Modal(modalEl).show();
            }
        }
        if (!hasSender || !hasValidRecipient) {
            disableForm();
        }
    }

    function selectPatientChartOption() {
        const value = document.getElementById('emailPatientChartOption').value;
        document.querySelectorAll('input[name="patientChartOption"]').forEach((radio) => {
            if (radio.value === value) {
                radio.checked = true;
            }
        });
    }

    function disableForm() {
        const form = document.getElementById('emailComposeForm');
        if (!form) {
            return;
        }
        for (const control of form.elements) {
            if (control.type !== 'hidden' && control.name !== 'close') {
                control.disabled = true;
            }
        }
    }

    // Sent email opened from the chart: text can be selected and attachments opened, nothing changed.
    function lockEmailFields() {
        const form = document.getElementById('emailComposeForm');
        if (!form) {
            return;
        }
        form.querySelectorAll('input, textarea').forEach((field) => {
            field.readOnly = true;
        });
        form.querySelectorAll('select, input[type="checkbox"], input[type="radio"], #receiverEmailsContainer button, #additionalParams button')
            .forEach((field) => {
                field.disabled = true;
            });
    }

    function showAdditionalParamOption() {
        const senderSelect = document.getElementById('senderEmailAddress');
        if (!senderSelect) {
            return;
        }
        const selectedSender = senderSelect.options[senderSelect.selectedIndex];
        if (!selectedSender) {
            return;
        }
        const senderEmailType = selectedSender.getAttribute('data-email-type');
        document.getElementById('additionalParams').classList.toggle('d-none', senderEmailType !== 'API');
    }

    function showAdditionalParamsTextBox() {
        document.getElementById('additionalURLParams').classList.toggle('d-none');
    }

    function showErrorAndClose() {
        const errorMessage = document.getElementById('emailErrorMessage').value.replace(/\\n/g, '\n');
        window.alert(errorMessage);
        // The page can also say that the chart note is missing, which has to be read first.
        if (document.getElementById('chartNoteMissingMessage')) {
            return;
        }
        window.close();
    }

    function toggleInternalTextArea() {
        const addFullNoteOption = document.getElementById('addFullNoteOption');
        const internalCommentContainer = document.getElementById('internalCommentContainer');
        if (!addFullNoteOption || !internalCommentContainer) {
            return;
        }
        internalCommentContainer.classList.toggle('d-none', !addFullNoteOption.checked);
    }

    carlosPage.on('submit', {
        'email-compose.submit': (form, event) => {
            if (!validateEmailForm()) {
                event.preventDefault();
            }
        }
    });

    carlosPage.on('click', {
        'email-compose.remove-recipient': (button) => {
            removeReceiverEmail(button);
        },
        'email-compose.toggle-encryption': () => {
            showEncryptionOptions();
        },
        'email-compose.toggle-encrypt-attachment': (checkbox) => {
            toggleEncryptAttachmentStatus(checkbox);
        },
        'email-compose.toggle-internal-note': () => {
            toggleInternalTextArea();
        },
        'email-compose.toggle-additional-params': () => {
            showAdditionalParamsTextBox();
        }
    });

    carlosPage.on('change', {
        'email-compose.sender-change': () => {
            showAdditionalParamOption();
        }
    });

    document.addEventListener('keydown', (event) => {
        if (event.key === 'Enter' && event.target instanceof Element && event.target.tagName.toLowerCase() !== 'textarea') {
            event.preventDefault();
        }
    });

    carlosPage.start('email.compose', (root) => {
        config = root.dataset;

        if (config.slideUp === 'true' && window.jQuery) {
            window.jQuery('#page-body').slideUp('slow');
        }

        const isViewOnly = document.getElementById('isEmailViewOnly').value === 'true';
        if (isViewOnly) {
            lockEmailFields();
        }

        if (window.bootstrap && window.bootstrap.Tooltip) {
            document.querySelectorAll('[data-bs-toggle="tooltip"]').forEach((el) => {
                new window.bootstrap.Tooltip(el);
            });
        }

        if (document.getElementById('isEmailError').value === 'true') {
            showErrorAndClose();
            return;
        }

        const isSuccessful = document.getElementById('isEmailSuccessful').value;
        if (isSuccessful === 'true' || isSuccessful === 'false') {
            openEFormAfterSend();
            if (isSuccessful === 'true' && config.chartNoteMissing !== 'true') {
                window.setTimeout(() => {
                    window.close();
                }, 3000);
            }
            return;
        }

        convertAttachmentSize();

        if (!isViewOnly) {
            displayErrorOnInvalidEmail();
        }

        showEncryptionOptions();
        selectPatientChartOption();
        showAdditionalParamOption();
        toggleInternalTextArea();

        if (isViewOnly) {
            return;
        }

        if (document.getElementById('emailRejectedForLength').value === 'true') {
            validateForm();
            return;
        }

        autoSendEmail();
    });
}());
