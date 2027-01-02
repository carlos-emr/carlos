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
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

(function () {
    'use strict';

    let settings = null;
    let formEl = null;
    let specialistFaxNumber = '';
    let counter = 0;
    let dateStoredWithoutTime = null;
    let signatureLoadHandler = null;
    let signatureErrorHandler = null;

    function disableIfExists(item, disabled) {
        if (item == null) return;
        if (typeof item.disabled === 'undefined' && typeof item.length === 'number') {
            Array.prototype.forEach.call(item, (node) => {
                if (node != null) node.disabled = disabled;
            });
            return;
        }
        item.disabled = disabled;
    }

    function setDisabledDateFields(form, disabled) {
        const timeDisplay = document.getElementById('appointmentTimeDisplay');
        if (timeDisplay) timeDisplay.disabled = disabled;
        const clearTimeBtn = document.getElementById('clearTimeBtn');
        if (clearTimeBtn) clearTimeBtn.disabled = disabled;
        const appointmentDate = document.getElementById('appointmentDate');
        if (appointmentDate) appointmentDate.disabled = disabled;
        const shouldClear = disabled && form.elements.patientWillBook && form.elements.patientWillBook.checked;
        if (shouldClear) {
            if (appointmentDate) appointmentDate.value = '';
            const hour = document.getElementById('appointmentHour');
            const minute = document.getElementById('appointmentMinute');
            const pm = document.getElementById('appointmentPm');
            if (hour) hour.value = '';
            if (minute) minute.value = '';
            if (pm) pm.value = 'AM';
            if (timeDisplay) timeDisplay.value = '';
        }
    }

    function disableDateFields() {
        if (!formEl) return;
        if (settings.patientWillBookEnabled) {
            const checked = Boolean(formEl.elements.patientWillBook && formEl.elements.patientWillBook.checked);
            setDisabledDateFields(formEl, checked);
        } else {
            setDisabledDateFields(formEl, false);
        }
    }

    function disableEditing() {
        if (!settings.disableFields || !formEl) return;
        const disabled = true;
        setDisabledDateFields(formEl, disabled);

        disableIfExists(formEl.elements.status, disabled);
        disableIfExists(formEl.elements.referalDate, disabled);
        if (!settings.readOnlyConsult && formEl.elements.providerNo) {
            formEl.elements.providerNo.selectedIndex = -1;
        }
        disableIfExists(formEl.elements.providerNo, disabled);
        disableIfExists(document.getElementById('providerNoSelect'), disabled);
        disableIfExists(formEl.elements.specialist, disabled);
        disableIfExists(formEl.elements.service, disabled);
        disableIfExists(document.getElementById('specialistInput'), disabled);
        disableIfExists(document.getElementById('serviceInput'), disabled);
        disableIfExists(formEl.elements.urgency, disabled);
        disableIfExists(formEl.elements.phone, disabled);
        disableIfExists(formEl.elements.fax, disabled);
        disableIfExists(formEl.elements.address, disabled);
        disableIfExists(formEl.elements.patientWillBook, disabled);
        disableIfExists(formEl.elements.sendTo, disabled);
        disableIfExists(formEl.elements.appointmentNotes, disabled);
        disableIfExists(formEl.elements.reasonForConsultation, disabled);
        disableIfExists(formEl.elements.clinicalInformation, disabled);
        disableIfExists(formEl.elements.concurrentProblems, disabled);
        disableIfExists(formEl.elements.currentMedications, disabled);
        disableIfExists(formEl.elements.allergies, disabled);
        disableIfExists(formEl.elements.annotation, disabled);
        disableIfExists(formEl.elements.appointmentDate, disabled);
        disableIfExists(formEl.elements.followUpDate, disabled);
        disableIfExists(formEl.elements.letterheadFax, disabled);
        disableIfExists(formEl.elements.update, disabled);
        disableIfExists(formEl.elements.updateAndPrint, disabled);
        disableIfExists(formEl.elements.updateAndFax, disabled);
        disableIfExists(formEl.elements.submitSaveOnly, disabled);
        disableIfExists(formEl.elements.submitAndPrint, disabled);
        disableIfExists(formEl.elements.submitAndFax, disabled);
    }

    function clearAppointmentTime() {
        const display = document.getElementById('appointmentTimeDisplay');
        const hour = document.getElementById('appointmentHour');
        const minute = document.getElementById('appointmentMinute');
        const pm = document.getElementById('appointmentPm');
        if (display) display.value = '';
        if (hour) hour.value = '';
        if (minute) minute.value = '';
        if (pm) pm.value = 'AM';
    }

    function syncTimeToHiddenFields(timeVal) {
        const hour = document.getElementById('appointmentHour');
        const minute = document.getElementById('appointmentMinute');
        const pm = document.getElementById('appointmentPm');
        if (!timeVal) {
            if (hour) hour.value = '';
            if (minute) minute.value = '';
            if (pm) pm.value = 'AM';
            return;
        }
        const parts = timeVal.split(':');
        const hour24 = parseInt(parts[0], 10);
        const min = parseInt(parts[1], 10);
        const amPm = hour24 >= 12 ? 'PM' : 'AM';
        let hour12 = hour24 % 12;
        if (hour12 === 0) hour12 = 12;
        if (hour) hour.value = String(hour12);
        if (minute) minute.value = String(min);
        if (pm) pm.value = amPm;
    }

    function initAppointmentTimeDisplay() {
        const hourEl = document.getElementById('appointmentHour');
        const minuteEl = document.getElementById('appointmentMinute');
        const pmEl = document.getElementById('appointmentPm');
        const dateEl = document.getElementById('appointmentDate');
        const displayEl = document.getElementById('appointmentTimeDisplay');
        if (!hourEl || !minuteEl || !pmEl || !dateEl || !displayEl) return;

        const hour = hourEl.value;
        const minute = minuteEl.value;
        const pm = pmEl.value;
        if (hour && hour !== '-1' && hour !== '' && minute !== '' && minute !== '-1') {
            let h = parseInt(hour, 10);
            const m = parseInt(minute, 10);
            if (pm === 'PM' && h !== 12) h += 12;
            else if (pm === 'AM' && h === 12) h = 0;
            displayEl.value = String(h).padStart(2, '0') + ':' + String(m).padStart(2, '0');
        } else {
            dateStoredWithoutTime = dateEl.defaultValue;
        }
    }

    function hasFaxNumber() {
        const recipientInput = document.getElementById('faxRecipients');
        return specialistFaxNumber.length > 0
            || (recipientInput != null && recipientInput.value != null && recipientInput.value !== 'undefined');
    }

    function updateFaxButton() {
        const btn = document.getElementById('fax_button');
        if (btn) btn.disabled = !hasFaxNumber();
    }

    function setCopyFax(input, value) {
        if (window.carlosPhoneInput) window.carlosPhoneInput.setValue(input, value);
        else input.value = value ?? '';
    }

    function addOtherFaxRow(name, number) {
        const rvalue = { name: name, fax: number };
        const removeButton = document.createElement('button');
        removeButton.type = 'button';
        removeButton.className = 'link-button';
        removeButton.dataset.onClick = 'consultation.removeFaxRecipient';
        removeButton.textContent = settings.messages.removeButtonLabel;

        const hiddenInput = document.createElement('input');
        hiddenInput.type = 'hidden';
        hiddenInput.id = 'faxRecipients';
        hiddenInput.name = 'faxRecipients';
        hiddenInput.value = JSON.stringify(rvalue);

        const row = document.createElement('tr');
        const nameCell = document.createElement('td');
        nameCell.className = 'tite1';
        nameCell.textContent = name;
        const faxCell = document.createElement('td');
        faxCell.className = 'tite1';
        faxCell.textContent = number;
        const actionCell = document.createElement('td');
        actionCell.className = 'tite1';
        actionCell.appendChild(removeButton);
        actionCell.appendChild(document.createTextNode(' '));
        actionCell.appendChild(hiddenInput);

        row.appendChild(nameCell);
        row.appendChild(faxCell);
        row.appendChild(actionCell);
        const table = document.getElementById('addFaxRecipient');
        if (table) table.appendChild(row);
        updateFaxButton();
    }

    function addOtherFaxProvider() {
        const nameInput = document.getElementById('searchHealthCareTeamInput');
        const input = document.getElementById('copytoSpecialistFax');
        if (!input) return;
        const name = nameInput ? nameInput.value : '';
        const phone = window.carlosPhoneInput;
        if (phone && !phone.check(input)) return;
        const answer = phone?.read(input.value, 'fax');
        if (answer?.outcome === 'flagged' || answer?.outcome === 'empty') {
            window.alert(phone.messageText(answer) || phone.messageText({ messageKey: 'phone.error.notANumber' }));
            return;
        }
        if (!input.value.trim()) return;
        addOtherFaxRow(name, answer?.shown ?? input.value);
        if (nameInput) nameInput.value = '';
        setCopyFax(input, '');
    }

    function switchProvider(value) {
        if (value === null || value === undefined) {
            console.warn('Unable to resolve consultation letterhead selection because no value was provided.');
            return;
        }
        const keyText = String(value);
        const providerData = settings.providerData || {};
        let entry = null;
        if (keyText === '-1') {
            entry = settings.clinicFallback;
        } else {
            let resolved = keyText;
            if (!Object.prototype.hasOwnProperty.call(providerData, resolved)) {
                const sanitized = resolved.replace(/[^A-Za-z0-9_]+/g, '');
                resolved = Object.prototype.hasOwnProperty.call(providerData, 'prov_' + sanitized)
                    ? 'prov_' + sanitized : sanitized;
            }
            if (!Object.prototype.hasOwnProperty.call(providerData, resolved)) {
                console.warn('Unable to resolve consultation letterhead selection because no matching key was found.');
                return;
            }
            entry = providerData[resolved];
        }
        const nameEl = document.getElementById('letterheadName');
        const addrEl = document.getElementById('letterheadAddress');
        const addrSpan = document.getElementById('letterheadAddressSpan');
        const phoneEl = document.getElementById('letterheadPhone');
        const phoneSpan = document.getElementById('letterheadPhoneSpan');
        const faxEl = document.getElementById('letterheadFax');
        const faxSpan = document.getElementById('letterheadFaxSpan');
        const faxAcctEl = document.getElementById('faxAccount');

        if (nameEl) nameEl.value = keyText;
        if (addrEl) addrEl.value = entry.address || '';
        if (addrSpan) addrSpan.textContent = entry.address || '';
        if (phoneEl) phoneEl.value = entry.phone || '';
        if (phoneSpan) phoneSpan.textContent = entry.phone || '';
        if (faxEl) faxEl.value = entry.fax || '';
        if (faxSpan) faxSpan.textContent = entry.fax || '';
        if (faxAcctEl) faxAcctEl.value = entry.faxAccount || '';
    }

    function applyInitialLetterhead() {
        const init = settings.letterheadInit;
        if (!init) return;
        if (init.retryLetterhead) {
            const fields = init.retryLetterhead;
            Object.keys(fields).forEach((field) => {
                const input = document.getElementById(field);
                if (input) input.value = fields[field] || '';
                const span = document.getElementById(field + 'Span');
                if (span) span.textContent = fields[field] || '';
            });
            return;
        }
        if (!init.savedLetterheadName) {
            if (init.lhndType === 'providers') {
                switchProvider(init.providerDefault);
            } else if (init.lhndType === 'clinic') {
                switchProvider(init.clinicName);
            } else {
                switchProvider('-1');
            }
        } else {
            switchProvider(init.savedLetterheadName);
        }
    }

    function setSignatureListeners(img, onLoad, onError) {
        if (signatureLoadHandler) {
            img.removeEventListener('load', signatureLoadHandler);
            signatureLoadHandler = null;
        }
        if (signatureErrorHandler) {
            img.removeEventListener('error', signatureErrorHandler);
            signatureErrorHandler = null;
        }
        if (onLoad) {
            signatureLoadHandler = onLoad;
            img.addEventListener('load', onLoad);
        }
        if (onError) {
            signatureErrorHandler = onError;
            img.addEventListener('error', onError);
        }
    }

    function isStoredSignatureId(value) {
        return /^[0-9]{1,9}$/.test((value || '').trim());
    }

    function hasPendingManualSignature() {
        const signatureImg = document.getElementById('signatureImg');
        const newSignature = document.getElementById('newSignature');
        return Boolean(signatureImg && newSignature && newSignature.value === 'true'
            && signatureImg.value.length > 0 && !isStoredSignatureId(signatureImg.value));
    }

    function refreshImage() {
        counter += 1;
        const signatureImgTag = document.getElementById('signatureImgTag');
        if (signatureImgTag) {
            setSignatureListeners(signatureImgTag, null, null);
            signatureImgTag.src = settings.signaturePreviewUrl + '&rand=' + counter;
        }
        const signatureImg = document.getElementById('signatureImg');
        if (signatureImg) {
            signatureImg.value = settings.signatureRequestId || '';
        }
    }

    function updateSignatureProvider(providerNo) {
        const signatureProviderNo = document.getElementById('signatureProviderNo');
        if (signatureProviderNo) signatureProviderNo.value = providerNo || '';

        const signatureImg = document.getElementById('signatureImg');
        if ((signatureImg && isStoredSignatureId(signatureImg.value)) || hasPendingManualSignature()) {
            return true;
        }

        const signatureImgTag = document.getElementById('signatureImgTag');
        const newSignature = document.getElementById('newSignature');
        const signatureShow = document.getElementById('signatureShow');
        const signatureFrame = document.getElementById('signatureFrame');
        if (!signatureImgTag || !newSignature || !signatureShow || !signatureFrame || !providerNo) {
            return true;
        }

        const onLoad = () => {
            newSignature.value = 'false';
            signatureFrame.style.display = 'none';
            signatureShow.style.display = 'block';
        };
        const onError = () => {
            newSignature.value = 'true';
            signatureShow.style.display = 'none';
            signatureFrame.style.display = 'block';
        };
        setSignatureListeners(signatureImgTag, onLoad, onError);
        counter += 1;
        signatureImgTag.src = settings.providerSignatureBaseUrl + encodeURIComponent(providerNo) + '&rand=' + counter;
        return true;
    }

    function showSignatureImage() {
        const signatureImg = document.getElementById('signatureImg');
        const signatureImgTag = document.getElementById('signatureImgTag');
        const signatureFrame = document.getElementById('signatureFrame');
        const signatureShow = document.getElementById('signatureShow');
        const newSignature = document.getElementById('newSignature');

        if (hasPendingManualSignature() && signatureImgTag && signatureFrame && signatureShow) {
            const onError = () => {
                signatureShow.style.display = 'none';
                signatureFrame.style.display = 'block';
            };
            const onLoad = () => {
                if (signatureImgTag.naturalWidth === 1 && signatureImgTag.naturalHeight === 1) {
                    onError();
                    return;
                }
                signatureFrame.style.display = 'none';
                signatureShow.style.display = 'block';
            };
            setSignatureListeners(signatureImgTag, onLoad, onError);
            signatureImgTag.src = settings.signaturePreviewUrl;
        } else if (settings.retryManualSignature) {
            if (signatureShow) signatureShow.style.display = 'none';
            if (signatureFrame) signatureFrame.style.display = 'block';
        } else if (signatureImg && isStoredSignatureId(signatureImg.value)) {
            if (!signatureImgTag || !newSignature || !signatureFrame || !signatureShow) return true;
            setSignatureListeners(
                signatureImgTag,
                () => {
                    newSignature.value = 'false';
                    signatureFrame.style.display = 'none';
                    signatureShow.style.display = 'block';
                },
                () => {
                    newSignature.value = 'true';
                    signatureShow.style.display = 'none';
                    signatureFrame.style.display = 'block';
                }
            );
            signatureImgTag.src = settings.storedSignatureBaseUrl + encodeURIComponent(signatureImg.value);
        } else if (!hasPendingManualSignature()) {
            const signatureProviderNo = document.getElementById('signatureProviderNo');
            if (signatureProviderNo) {
                updateSignatureProvider(signatureProviderNo.value);
            }
        }
        return true;
    }

    // Called by the tabletSignature iframe when a manual signature is captured or cleared.
    window.signatureHandler = function (e) {
        if (settings && settings.canFaxConsult) {
            updateFaxButton();
        }
        const newSignature = document.getElementById('newSignature');
        if (e.isSave) {
            refreshImage();
            if (newSignature) newSignature.value = 'true';
        } else if (newSignature) {
            newSignature.value = 'false';
        }
    };

    function appendClinicalNote(target, note) {
        const field = document.querySelector(target);
        if (!field) return;
        const current = field.value;
        field.value = current && current.trim().length > 0 ? current + '\n' + note : note;
    }

    function appendAutoImportedClinicalSection(target, label, note) {
        if (!note || note.trim().length === 0) return;
        const section = '**' + label + ':** ' + note.trim();
        appendClinicalNote(target, section);
    }

    function getClinicalData(kind, data, target) {
        const url = settings.clinicalDataUrls[kind];
        if (!url) return;
        carlosPage.send(url, data)
            .then((res) => res.json())
            .then((payload) => appendClinicalNote(target, payload.note || ''))
            .catch((err) => {
                console.error('Failed to import clinical data:', err);
            });
    }

    function autoImportClinicalHistory() {
        if (settings.readOnlyConsult) return;
        const sections = settings.autoImportSections || [];
        if (sections.length === 0) return;
        const clinicalField = document.getElementById('clinicalInformation');
        if (clinicalField && clinicalField.value.trim().length > 0) return;

        let idx = 0;
        function fetchNext() {
            if (idx >= sections.length) return;
            const section = sections[idx++];
            carlosPage.send(settings.clinicalDataUrls.IssueNote, {
                issueType: section.issueType,
                demographicNo: settings.demographicNo
            })
                .then((res) => res.json())
                .then((payload) => {
                    appendAutoImportedClinicalSection('#clinicalInformation', section.label, payload.note);
                    fetchNext();
                })
                .catch(() => {
                    console.warn('Failed to auto-import ' + section.issueType + ' for consultation');
                    fetchNext();
                });
        }
        fetchNext();
    }

    function buildImportMenus() {
        if (settings.readOnlyConsult) return;
        const msgs = settings.messages;
        const fullImportItems = [
            { cls: 'clinicalData', prefix: 'SocHistory', label: msgs.importSocHistory },
            { cls: 'clinicalData', prefix: 'FamHistory', label: msgs.importFamHistory },
            { cls: 'clinicalData', prefix: 'MedHistory', label: msgs.importMedHistory },
            { cls: 'clinicalData', prefix: 'Concerns', label: msgs.importConcerns },
            { cls: 'clinicalData', prefix: 'OMeds', label: msgs.importOtherMeds },
            { cls: 'clinicalData', prefix: 'Reminders', label: msgs.importReminders },
            { cls: 'clinicalData', prefix: 'RiskFactors', label: msgs.importRiskFactors },
            { divider: true },
            { cls: 'medicationData', prefix: 'fetchMedications', label: msgs.importActiveMedications },
            { cls: 'medicationData', prefix: 'fetchLongTermMedications', label: msgs.importLongTermMedications }
        ];
        const medsOnlyItems = [
            { cls: 'clinicalData', prefix: 'OMeds', label: msgs.importOtherMeds },
            { cls: 'medicationData', prefix: 'fetchMedications', label: msgs.importActiveMedications },
            { cls: 'medicationData', prefix: 'fetchLongTermMedications', label: msgs.importLongTermMedications }
        ];

        function populate(selector, items) {
            document.querySelectorAll(selector).forEach((menu) => {
                const target = String(menu.dataset.target || '').replace(/[^a-zA-Z0-9_-]/g, '');
                menu.replaceChildren();
                items.forEach((item) => {
                    const li = document.createElement('li');
                    if (item.divider) {
                        const hr = document.createElement('hr');
                        hr.className = 'dropdown-divider';
                        li.appendChild(hr);
                    } else {
                        const btn = document.createElement('button');
                        btn.type = 'button';
                        btn.className = 'dropdown-item ' + item.cls;
                        btn.id = item.prefix + '_' + target;
                        btn.dataset.onClick = 'consultation.importClinicalData';
                        btn.textContent = item.label;
                        li.appendChild(btn);
                    }
                    menu.appendChild(li);
                });
            });
        }
        populate('.consult-import-menu', fullImportItems);
        populate('.consult-import-menu-meds', medsOnlyItems);
    }

    function importClinicalData(control) {
        if (settings.readOnlyConsult) return;
        const parts = (control.id || '').split('_');
        if (parts.length < 2) return;
        const target = '#' + parts[1];
        if (control.classList.contains('medicationData')) {
            getClinicalData(parts[0].slice('fetch'.length), { demographicNo: settings.demographicNo }, target);
        } else if (control.classList.contains('clinicalData')) {
            getClinicalData('IssueNote', { issueType: parts[0], demographicNo: settings.demographicNo }, target);
        }
    }

    function showPreview(base64PDF, pdfName) {
        const pdfData = new Uint8Array(atob(base64PDF).split('').map((ch) => ch.charCodeAt(0)));
        const pdfBlob = new Blob([pdfData], { type: 'application/pdf' });
        const downloadLink = document.createElement('a');
        downloadLink.href = URL.createObjectURL(pdfBlob);
        downloadLink.download = pdfName;
        downloadLink.click();
        URL.revokeObjectURL(downloadLink.href);
    }

    function getConsultFormPrintPreview(form, address) {
        if (!window.CarlosCsrf || typeof window.CarlosCsrf.token !== 'function') {
            if (typeof window.HideSpin === 'function') window.HideSpin();
            window.alert(settings.messages.previewFailedPrefix + 'CSRF token unavailable');
            return;
        }
        window.CarlosCsrf.token()
            .then((token) => {
                if (!token) {
                    throw new Error('CSRF token unavailable');
                }
                const params = new URLSearchParams(
                    [...new FormData(form)].filter(([, value]) => typeof value === 'string')
                );
                return fetch(address, {
                    method: 'POST',
                    credentials: 'same-origin',
                    headers: {
                        'Content-Type': 'application/x-www-form-urlencoded; charset=UTF-8',
                        'CSRF-TOKEN': token,
                        'X-Requested-With': 'XMLHttpRequest'
                    },
                    body: params.toString()
                });
            })
            .then(async (response) => {
                const updated = response.headers.get('X-Consultation-Version');
                if (updated && form.elements.consultationVersion) {
                    form.elements.consultationVersion.value = updated;
                }
                if (!response.ok) {
                    let data = null;
                    try {
                        data = await response.json();
                    } catch (_ignored) {
                        data = null;
                    }
                    if (typeof window.HideSpin === 'function') window.HideSpin();
                    window.alert(
                        (data && data.errorMessage)
                            ? String(data.errorMessage).replace(/\\n/g, '\n')
                            : (settings.messages.previewFailedPrefix + response.status)
                    );
                    return;
                }
                const data = await response.json();
                if (typeof window.HideSpin === 'function') window.HideSpin();
                if (data.errorMessage) {
                    window.alert(data.errorMessage.replace(/\\n/g, '\n'));
                    return;
                }
                if (data.signatureImg && isStoredSignatureId(data.signatureImg)) {
                    const signatureImg = document.getElementById('signatureImg');
                    const newSignature = document.getElementById('newSignature');
                    if (signatureImg) signatureImg.value = data.signatureImg;
                    if (newSignature) newSignature.value = 'false';
                }
                showPreview(data.consultPDF, data.consultPDFName);
                if (data.warningMessage) {
                    window.alert(data.warningMessage.replace(/\\n/g, '\n'));
                }
            })
            .catch((error) => {
                if (typeof window.HideSpin === 'function') window.HideSpin();
                window.alert(settings.messages.previewFailedPrefix + (error.status || error.message));
            });
    }

    function checkForm(address, options) {
        if (!formEl) return false;
        const msgs = settings.messages;
        const consultant = document.getElementById('specialist');
        const consultantInput = document.getElementById('specialistInput');
        if (!options?.unsaved && consultantInput && consultant && !/^[1-9][0-9]*$/.test(consultant.value)) {
            window.alert(msgs.activeConsultantRequired);
            consultantInput.focus();
            return false;
        }
        const dateLabels = {
            referalDate: msgs.refDateLabel,
            appointmentDate: msgs.apptDateLabel,
            followUpDate: msgs.followUpDateLabel
        };
        const unreadableDate = ['referalDate', 'appointmentDate', 'followUpDate']
            .map((id) => document.getElementById(id))
            .find((input) => input && !input.disabled && input.validity && input.validity.badInput);
        if (unreadableDate) {
            window.alert(msgs.invalidDateMessage.replace('__FIELD__', dateLabels[unreadableDate.id]));
            unreadableDate.focus();
            return false;
        }
        if (typeof window.ShowSpin === 'function') window.ShowSpin(true);
        const isEReferral = document.getElementById('isOceanEReferral') !== null;

        if (!isEReferral && settings.healthCareTeamEnabled) {
            const hctEvent = new CustomEvent('carlos:consult-validate-hct', { cancelable: true });
            if (!formEl.dispatchEvent(hctEvent)) {
                if (typeof window.HideSpin === 'function') window.HideSpin();
                return false;
            }
        }

        const serviceElement = formEl.elements.service;
        if (serviceElement && !isEReferral) {
            const serviceValue = serviceElement.options
                ? (serviceElement.selectedIndex > 0 ? serviceElement.value : '')
                : (serviceElement.value || '').trim();
            if (serviceValue === '') {
                window.alert(msgs.noServiceSelected);
                const serviceInput = document.getElementById('serviceInput');
                (serviceInput || serviceElement).focus();
                if (typeof window.HideSpin === 'function') window.HideSpin();
                return false;
            }
        }

        const faxNumber = (formEl.elements.fax.value || '').trim();
        const apptDate = formEl.elements.appointmentDate.value;
        const hasApptTime = formEl.elements.appointmentHour.value !== ''
            && formEl.elements.appointmentMinute.value !== '';
        if (apptDate.length > 0 && !hasApptTime && apptDate !== dateStoredWithoutTime) {
            window.alert(msgs.appointmentTimeRequired);
            if (typeof window.HideSpin === 'function') window.HideSpin();
            return false;
        }
        if (options?.faxNumber && !faxNumber) {
            window.alert(msgs.validFaxRequired);
            if (typeof window.HideSpin === 'function') window.HideSpin();
            return false;
        }
        if (options?.unsaved) {
            getConsultFormPrintPreview(formEl, address);
            return false;
        }

        const saved = document.getElementById('saved');
        if (saved) saved.value = 'true';
        formEl.action = address;
        formEl.submit();
        return true;
    }

    function openAttachPopup(url) {
        const win = window.open(
            url,
            'DemographicEdit',
            'height=600,width=900,location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=0,screenY=0,top=0,left=0'
        );
        if (win) {
            if (win.opener == null) win.opener = window;
            win.focus();
        }
    }

    carlosPage.start('consultation.form', (root) => {
        settings = JSON.parse(root.dataset.settings);
        formEl = document.getElementById('EctConsultationFormRequest2Form');

        if (settings.errorAlert) {
            window.alert(settings.errorAlert);
        }
        if (settings.sessionErrorAlerts && settings.sessionErrorAlerts.length > 0) {
            window.alert(settings.sessionErrorAlerts.join(''));
        }

        window.focus();
        buildImportMenus();
        initAppointmentTimeDisplay();

        const siteNameSelect = document.getElementById('siteName');
        if (siteNameSelect && siteNameSelect.options.length > 0) {
            siteNameSelect.style.backgroundColor = siteNameSelect.options[siteNameSelect.selectedIndex].style.backgroundColor;
        }

        if (formEl) {
            formEl.addEventListener('carlos:consult-fax-changed', (event) => {
                specialistFaxNumber = event.detail.fax || '';
                updateFaxButton();
            });
        }

        applyInitialLetterhead();
        disableDateFields();
        disableEditing();
        showSignatureImage();
        autoImportClinicalHistory();
    });

    carlosPage.on('change', {
        'consultation.changeProvider': (select) => {
            switchProvider(select.value);
            updateSignatureProvider(select.value);
        },
        'consultation.changeSite': (select) => {
            if (select.selectedIndex >= 0) {
                select.style.backgroundColor = select.options[select.selectedIndex].style.backgroundColor;
            }
        },
        'consultation.changeLetterhead': (select) => {
            switchProvider(select.value);
        }
    });

    carlosPage.on('input', {
        'consultation.syncTime': (input) => syncTimeToHiddenFields(input.value)
    });

    carlosPage.on('click', {
        'consultation.submit': (button, event) => {
            event.preventDefault();
            checkForm(button.dataset.action, {
                unsaved: button.dataset.unsaved === 'true',
                faxNumber: button.dataset.requireFax === 'true'
            });
        },
        'consultation.togglePatientWillBook': () => disableDateFields(),
        'consultation.clearTime': () => clearAppointmentTime(),
        'consultation.addFaxRecipient': (button, event) => {
            event.preventDefault();
            addOtherFaxProvider();
        },
        'consultation.removeFaxRecipient': (button) => {
            const row = button.closest('tr');
            if (row) row.remove();
            else window.alert(settings.messages.unableToRemoveRecipient);
        },
        'consultation.importClinicalData': (control, event) => {
            event.preventDefault();
            importClinicalData(control);
        },
        'consultation.openDemographic': (link, event) => {
            if (event.button || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) return;
            event.preventDefault();
            openAttachPopup(link.href);
        },
        'consultation.openContact': (link, event) => {
            if (event.button || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) return;
            event.preventDefault();
            if (typeof window.popupPage === 'function') {
                window.popupPage(500, 700, link.href);
            } else {
                window.open(link.href, '_blank', 'height=500,width=700,scrollbars=yes,resizable=yes');
            }
        },
        'consultation.resignManually': () => {
            const show = document.getElementById('signatureShow');
            const frame = document.getElementById('signatureFrame');
            const newSig = document.getElementById('newSignature');
            if (show) show.style.display = 'none';
            if (frame) frame.style.display = 'block';
            if (newSig) newSig.value = 'true';
        }
    });
}());
