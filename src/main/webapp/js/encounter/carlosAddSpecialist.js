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
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    const CPSO_DELAY_MS = 1000;

    function resetDepartmentOptions(departmentSelect, options) {
        departmentSelect.replaceChildren();
        const placeholder = document.createElement('option');
        placeholder.value = '0';
        placeholder.textContent = 'Select Below';
        departmentSelect.appendChild(placeholder);
        if (!Array.isArray(options)) {
            return;
        }
        for (const entry of options) {
            const option = document.createElement('option');
            option.value = entry.id;
            option.textContent = entry.name;
            departmentSelect.appendChild(option);
        }
    }

    function createStatusMessage(cssClass, text) {
        const div = document.createElement('div');
        div.className = cssClass;
        div.textContent = text;
        return div;
    }

    function applyPhysician(physician, resultsContainer) {
        const firstName = document.getElementById('firstName');
        const lastName = document.getElementById('lastName');
        const address = document.getElementById('address');
        if (firstName) {
            firstName.value = physician.firstName;
        }
        if (lastName) {
            lastName.value = physician.lastName;
        }
        if (address) {
            address.value = physician.address;
        }
        for (const id of ['phone', 'fax']) {
            const input = document.getElementById(id);
            if (!input) {
                continue;
            }
            if (window.carlosPhoneInput) {
                window.carlosPhoneInput.setValue(input, physician[id]);
            } else {
                input.value = physician[id] ?? '';
            }
        }
        resultsContainer.classList.remove('is-visible');
    }

    function renderCpsoRow(doc, cpsoSettings, resultsContainer) {
        const safeName = typeof doc.name === 'string' ? doc.name : '';
        const nameParts = safeName.split(',');
        const docLastName = nameParts[0] ? nameParts[0].trim() : '';
        const docFirstName = nameParts[1] ? nameParts[1].trim() : '';

        const addressParts = [];
        if (doc.street1) {
            addressParts.push(doc.street1);
        }
        if (doc.street2) {
            addressParts.push(doc.street2);
        }
        if (doc.street3) {
            addressParts.push(doc.street3);
        }
        if (doc.city) {
            addressParts.push(doc.city);
        }
        if (doc.province) {
            addressParts.push(doc.province);
        }
        if (doc.postalcode) {
            addressParts.push(doc.postalcode.trim());
        }
        const fullAddress = addressParts.join(', ');

        const specialty = doc.specialties ? doc.specialties.trim() : '';
        const phone = doc.phonenumber ? doc.phonenumber.trim() : '';
        const fax = doc.fax ? doc.fax.trim() : '';
        const cpsoNum = doc.cpsonumber || '';
        const status = doc.registrationstatus || '';

        const physician = {
            firstName: docFirstName,
            lastName: docLastName,
            address: fullAddress,
            phone,
            fax,
            specialty,
            cpsoNum
        };

        const row = document.createElement('div');
        row.className = 'cpso-result-item p-2';
        row.setAttribute('tabindex', '0');
        row.setAttribute('role', 'option');

        const header = document.createElement('div');
        const nameElement = document.createElement('strong');
        nameElement.textContent = docLastName + ', ' + docFirstName;
        header.appendChild(nameElement);

        const badge = document.createElement('span');
        badge.className = status === 'Active' ? 'badge bg-success ms-2' : 'badge bg-secondary ms-2';
        badge.textContent = status;
        header.appendChild(badge);
        header.appendChild(document.createTextNode(' '));

        const cpsoElement = document.createElement('small');
        cpsoElement.className = 'text-muted';
        cpsoElement.textContent = cpsoSettings.cpsoLabel + cpsoNum;
        header.appendChild(cpsoElement);
        row.appendChild(header);

        if (specialty) {
            const specDiv = document.createElement('div');
            const specSmall = document.createElement('small');
            specSmall.className = 'text-primary';
            specSmall.textContent = specialty;
            specDiv.appendChild(specSmall);
            row.appendChild(specDiv);
        }

        if (fullAddress) {
            const addrDiv = document.createElement('div');
            const addrSmall = document.createElement('small');
            addrSmall.className = 'text-muted';
            addrSmall.textContent = fullAddress;
            addrDiv.appendChild(addrSmall);
            row.appendChild(addrDiv);
        }

        if (phone || fax) {
            const contactDiv = document.createElement('div');
            if (phone) {
                const phoneSmall = document.createElement('small');
                phoneSmall.className = 'text-muted';
                phoneSmall.textContent = cpsoSettings.phoneLabel + phone;
                contactDiv.appendChild(phoneSmall);
            }
            if (phone && fax) {
                contactDiv.appendChild(document.createTextNode(' '));
            }
            if (fax) {
                const faxSmall = document.createElement('small');
                faxSmall.className = 'text-muted';
                faxSmall.textContent = cpsoSettings.faxLabel + fax;
                contactDiv.appendChild(faxSmall);
            }
            row.appendChild(contactDiv);
        }

        row.addEventListener('click', () => applyPhysician(physician, resultsContainer));
        row.addEventListener('keydown', (event) => {
            if (event.key === 'Enter') {
                event.preventDefault();
                applyPhysician(physician, resultsContainer);
            }
        });
        return row;
    }

    function initCpsoSearch(cpsoSettings) {
        if (!cpsoSettings || !cpsoSettings.enabled) {
            return;
        }
        const lastNameInput = document.getElementById('cpsoLastName');
        const firstNameInput = document.getElementById('cpsoFirstName');
        const spinner = document.getElementById('cpsoSpinner');
        const resultsContainer = document.getElementById('cpsoResults');
        if (!lastNameInput || !firstNameInput || !spinner || !resultsContainer) {
            return;
        }

        let debounceTimer = null;
        let activeController = null;

        function showUnavailable() {
            resultsContainer.replaceChildren(createStatusMessage('p-2 text-danger', cpsoSettings.unavailable));
            resultsContainer.classList.add('is-visible');
        }

        function renderResults(data) {
            resultsContainer.replaceChildren();
            if (!data || data.errorCode) {
                showUnavailable();
                return;
            }
            if (data.totalcount === -1) {
                resultsContainer.appendChild(createStatusMessage('p-2 text-warning', cpsoSettings.tooManyResults));
                resultsContainer.classList.add('is-visible');
                return;
            }
            if (!Array.isArray(data.results) || data.results.length === 0) {
                resultsContainer.appendChild(createStatusMessage('p-2 text-muted', cpsoSettings.noResults));
                resultsContainer.classList.add('is-visible');
                return;
            }
            for (const doc of data.results) {
                resultsContainer.appendChild(renderCpsoRow(doc, cpsoSettings, resultsContainer));
            }
            resultsContainer.classList.add('is-visible');
        }

        function runSearch() {
            const lastName = lastNameInput.value.trim();
            const firstName = firstNameInput.value.trim();

            if (activeController) {
                activeController.abort();
                activeController = null;
            }

            if (lastName.length < 2 && firstName.length < 2) {
                spinner.classList.remove('is-visible');
                resultsContainer.classList.remove('is-visible');
                resultsContainer.replaceChildren();
                return;
            }

            spinner.classList.add('is-visible');
            const controller = new AbortController();
            activeController = controller;
            const query = new URLSearchParams({ lastName, firstName });

            fetch(cpsoSettings.searchUrl + '?' + query.toString(), {
                method: 'GET',
                signal: controller.signal,
                headers: { 'X-Requested-With': 'XMLHttpRequest' }
            }).then((response) => {
                if (!response.ok) {
                    throw new Error('CPSO lookup returned status ' + response.status);
                }
                return response.json();
            }).then((data) => {
                if (activeController !== controller) {
                    return;
                }
                activeController = null;
                spinner.classList.remove('is-visible');
                renderResults(data);
            }).catch((error) => {
                if (error && error.name === 'AbortError') {
                    return;
                }
                if (activeController !== controller) {
                    return;
                }
                activeController = null;
                spinner.classList.remove('is-visible');
                showUnavailable();
            });
        }

        function scheduleSearch() {
            window.clearTimeout(debounceTimer);
            debounceTimer = window.setTimeout(runSearch, CPSO_DELAY_MS);
        }

        lastNameInput.addEventListener('input', scheduleSearch);
        firstNameInput.addEventListener('input', scheduleSearch);
    }

    carlosPage.start('encounter.addSpecialist', (container) => {
        const settings = JSON.parse(container.dataset.settings || '{}');
        const departmentsByInstitution = settings.departmentsByInstitution || {};
        const institutionSelect = document.getElementById('institution');
        const departmentSelect = document.getElementById('department');

        function changeInstitution() {
            if (!institutionSelect || !departmentSelect) {
                return;
            }
            const institutionId = institutionSelect.value;
            if (institutionId === '0') {
                resetDepartmentOptions(departmentSelect, []);
            } else {
                resetDepartmentOptions(departmentSelect, departmentsByInstitution[institutionId] || []);
            }
        }

        if (institutionSelect && departmentSelect) {
            institutionSelect.addEventListener('change', changeInstitution);

            if (settings.selectedInstitution !== null && settings.selectedInstitution !== undefined
                    || settings.selectedDepartment !== null && settings.selectedDepartment !== undefined) {
                institutionSelect.value = settings.selectedInstitution ?? '';
                changeInstitution();
                departmentSelect.value = settings.selectedDepartment ?? '';
                if (departmentSelect.selectedIndex < 0 && settings.selectedDepartmentName) {
                    departmentSelect.add(new Option(
                        settings.selectedDepartmentName,
                        settings.selectedDepartment ?? '',
                        true,
                        true
                    ));
                }
            }
        }

        initCpsoSearch(settings.cpso);
    });
}());
