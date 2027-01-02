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

    function validDose(field) {
        const text = field.value.trim();
        const value = Number(text);
        return text !== '' && Number.isFinite(value)
            && (value >= 0 || (value === -1 && Number(field.defaultValue) === -1));
    }

    async function resolveCsrfToken() {
        const csrfEl = document.querySelector('input[name="CSRF-TOKEN"]');
        if (csrfEl && csrfEl.value) {
            return csrfEl.value;
        }
        if (window.CarlosCsrf && typeof window.CarlosCsrf.token === 'function') {
            return await window.CarlosCsrf.token();
        }
        return '';
    }

    async function saveRow(rowId) {
        const form = document.forms.DispForm;
        const success = document.getElementById('saveSuccess_' + rowId);
        if (!form || !success) {
            return;
        }
        success.style.display = 'none';

        const favoriteId = form.elements['fldFavoriteId' + rowId].value;
        const favoriteName = form.elements['fldFavoriteName' + rowId].value;
        const customName = form.elements['fldCustomName' + rowId].value;
        const takeMinField = form.elements['fldTakeMin' + rowId];
        const takeMaxField = form.elements['fldTakeMax' + rowId];
        const takeMin = takeMinField.value;
        const takeMax = takeMaxField.value;
        const frequencyCode = form.elements['fldFrequencyCode' + rowId].value;
        const duration = form.elements['fldDuration' + rowId].value;
        const durationUnit = form.elements['fldDurationUnit' + rowId].value;
        const quantity = form.elements['fldQuantity' + rowId].value;
        const repeatField = document.getElementById('fldRepeat' + rowId);
        const repeat = repeatField.value;
        const nosubs = form.elements['fldNosubs' + rowId].checked;
        const prn = form.elements['fldPrn' + rowId].checked;
        const customInstr = form.elements['customInstr' + rowId].checked;
        const special = form.elements['fldSpecial' + rowId].value;

        let hasError = false;
        if (favoriteName == null || favoriteName.length < 1) {
            alert(settings.nameRequired);
            hasError = true;
        }
        if (!validDose(takeMinField)) {
            alert(settings.takeMinInvalid);
            hasError = true;
        }
        if (!validDose(takeMaxField)) {
            alert(settings.takeMaxInvalid);
            hasError = true;
        }
        if (settings.validateDuration && duration.trim() && Number.isNaN(Number(duration))) {
            alert(settings.durationInvalid);
            hasError = true;
        }
        if (quantity.length < 1) {
            alert(settings.quantityInvalid);
            hasError = true;
        }
        if (repeat === '' ? repeatField.defaultValue !== '' : !/^\d{1,4}$/.test(repeat)) {
            alert(settings.repeatInvalid);
            hasError = true;
        }
        if (hasError) {
            return;
        }

        const params = new URLSearchParams();
        params.append('favoriteId', favoriteId);
        params.append('favoriteName', favoriteName);
        params.append('customName', customName);
        params.append('takeMin', takeMin);
        params.append('takeMax', takeMax);
        params.append('frequencyCode', frequencyCode);
        params.append('duration', duration);
        params.append('durationUnit', duration.trim() ? durationUnit : '');
        params.append('quantity', quantity);
        params.append('quantityIncludesUnit', 'true');
        params.append('repeat', repeat);
        params.append('nosubs', nosubs);
        params.append('prn', prn);
        params.append('customInstr', customInstr);
        params.append('special', special);

        try {
            const csrfToken = await resolveCsrfToken();
            if (csrfToken) {
                params.append('CSRF-TOKEN', csrfToken);
            }
            const response = await fetch(settings.saveUrl, {
                method: 'post',
                credentials: 'same-origin',
                headers: {
                    'Content-Type': 'application/x-www-form-urlencoded',
                    'X-Requested-With': 'XMLHttpRequest',
                    'CSRF-TOKEN': csrfToken
                },
                body: params.toString()
            });
            // Fetch resolves at headers. Finish reading the response before showing success.
            await response.text();
            if (response.status === 204 && !response.redirected) {
                takeMinField.defaultValue = takeMin;
                takeMaxField.defaultValue = takeMax;
                repeatField.defaultValue = repeat;
                success.style.display = 'block';
            } else {
                alert(settings.serverErrorPrefix + response.status);
                success.style.display = 'none';
            }
        } catch {
            success.style.display = 'none';
            console.error('Failed to save favorite.');
            alert(settings.saveFailed);
        }
    }

    function deleteRow(rowId) {
        const form = document.forms.DispForm;
        const deleteForm = document.forms.RxDeleteFavoriteForm;
        if (!form || !deleteForm) {
            return;
        }
        const fId = form.elements['fldFavoriteId' + rowId].value;
        const fName = form.elements['fldFavoriteName' + rowId].value;
        if (confirm(settings.confirmDeletePrefix + fName + '?')) {
            deleteForm.favoriteId.value = fId;
            deleteForm.submit();
        }
    }

    carlosPage.start('rx.editFavorites', (root) => {
        settings = JSON.parse(root.dataset.settings || '{}');
    });

    carlosPage.on('click', {
        'rx.editFavorites.save': (button) => {
            return saveRow(button.dataset.row);
        },
        'rx.editFavorites.delete': (button) => {
            deleteRow(button.dataset.row);
        },
        'rx.editFavorites.back': () => {
            if (settings.searchDrugUrl) {
                window.location.href = settings.searchDrugUrl;
            }
        }
    });
}());
