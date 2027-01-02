/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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

    carlosPage.start('episode.form', (root) => {
        const codeSearchUrl = root.dataset.codeSearchUrl || '';
        const $ = window.jQuery;
        const $systems = $('#search_coding_system');
        const $description = $('#description');
        const $codingSystem = $('input[name="codingSystem"]');

        if (typeof window.flatpickr === 'function') {
            window.flatpickr('#startDate', {dateFormat: 'Y-m-d', allowInput: true});
            window.flatpickr('#endDate', {dateFormat: 'Y-m-d', allowInput: true});
        }

        const sourceFor = (system) => codeSearchUrl + '?codingSystem=' + encodeURIComponent(system || '');

        $description.autocomplete({
            source: sourceFor($systems.val()),
            select: function (event, ui) {
                $description.val(ui.item.label);
                $('#code').val(ui.item.value);
                $codingSystem.val($systems.val());
                return false;
            }
        });

        $systems.on('change', function () {
            const selected = $systems.val();
            $description.autocomplete('option', 'source', sourceFor(selected));
            $codingSystem.val(selected);
        });

        const savedSystem = root.dataset.savedCodingSystem || '';
        if (savedSystem) {
            // Keep a historical system visible when it has left the active list.
            if ($systems.val(savedSystem).val() === null) {
                $systems.append(new Option(savedSystem, savedSystem, false, true));
            }
            $systems.trigger('change');
        } else {
            $codingSystem.val($systems.val());
        }
    });

    carlosPage.on('keypress', {
        'episode-form.clear-code': () => {
            const codeField = document.getElementById('code');
            if (codeField) {
                codeField.value = '';
            }
        }
    });

    carlosPage.on('submit', {
        'episode-form.validate': (form, event) => {
            const description = document.getElementById('description');
            const startDate = document.getElementById('startDate');
            const endDate = document.getElementById('endDate');
            const status = form.querySelector('select[name="status"]');
            if (!description || description.value.length === 0) {
                window.alert('Description Required');
                event.preventDefault();
                return;
            }
            if (!startDate || startDate.value.length === 0) {
                window.alert('Start Date Required');
                event.preventDefault();
                return;
            }
            if ((!endDate || endDate.value.length === 0) && status && status.value === 'Complete') {
                window.alert('End Date Required');
                event.preventDefault();
            }
        }
    });
}());
