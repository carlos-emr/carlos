/**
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

    const DENOMINATOR_FIELDS = ['denominator_provider_no', 'denominator_patientSet'];
    const NUMERATOR_FIELD_SUFFIXES = ['measurements', 'value', 'startDate', 'endDate'];

    let denominatorKeys = {};
    let numeratorKeys = {};
    let extraNumeratorCount = 11;
    let shownNumerators = 0;

    function toggleFieldGroup(fieldIds, visibleIds) {
        fieldIds.forEach(function (id) {
            const el = document.getElementById(id);
            if (el) {
                el.style.display = 'none';
            }
        });
        visibleIds.forEach(function (id) {
            const el = document.getElementById(id);
            if (el) {
                el.style.display = '';
            }
        });
    }

    function updateDenominator(selectEl) {
        if (!selectEl) {
            return;
        }
        const selected = selectEl.value;
        const keys = Array.isArray(denominatorKeys[selected]) ? denominatorKeys[selected] : [];
        const visibleIds = keys.map(function (key) {
            return 'denominator_' + key;
        });
        toggleFieldGroup(DENOMINATOR_FIELDS, visibleIds);
    }

    function updateNumerator(selectEl, prefix) {
        if (!selectEl) {
            return;
        }
        const selected = selectEl.value;
        const fieldIds = NUMERATOR_FIELD_SUFFIXES.map(function (suffix) {
            return prefix + suffix;
        });
        const keys = Array.isArray(numeratorKeys[selected]) ? numeratorKeys[selected] : [];
        const visibleIds = keys.map(function (key) {
            return prefix + key;
        });
        toggleFieldGroup(fieldIds, visibleIds);
    }

    function showNextNumerator() {
        if (shownNumerators < extraNumeratorCount) {
            const block = document.getElementById('fieldNumerator' + shownNumerators);
            if (block) {
                block.style.display = '';
            }
            shownNumerators++;
            if (shownNumerators >= extraNumeratorCount) {
                const addButton = document.getElementById('addNumeratorBtn');
                if (addButton) {
                    addButton.style.display = 'none';
                }
            }
        }
    }

    window.carlosPage.start('report.clinical', function (root) {
        let config = {};
        try {
            config = JSON.parse(root.dataset.clinicalConfig || '{}');
        } catch {
            config = {};
        }
        denominatorKeys = config.denominatorReplaceableKeys || {};
        numeratorKeys = config.numeratorReplaceableKeys || {};
        extraNumeratorCount = typeof config.extraNumeratorCount === 'number' ? config.extraNumeratorCount : 11;
        shownNumerators = 0;

        updateDenominator(document.getElementById('denominator'));
        updateNumerator(document.getElementById('numerator'), 'numerator_');
        for (let idx = 0; idx < extraNumeratorCount; idx++) {
            updateNumerator(document.getElementById('numerator' + idx), 'numerator' + idx + '_');
        }

        if (config.maxNumerator !== null && config.maxNumerator !== undefined && config.maxNumerator !== -1) {
            for (let idx = 0; idx <= config.maxNumerator; idx++) {
                showNextNumerator();
            }
        }
    });

    window.carlosPage.on('change', {
        'report.clinical.updateDenominator': function (selectEl) {
            updateDenominator(selectEl);
        },
        'report.clinical.updateNumerator': function (selectEl) {
            updateNumerator(selectEl, 'numerator_');
        },
        'report.clinical.updateExtraNumerator': function (selectEl) {
            const idx = selectEl.dataset.index || '';
            updateNumerator(selectEl, 'numerator' + idx + '_');
        }
    });

    window.carlosPage.on('click', {
        'report.clinical.addNumerator': function () {
            showNextNumerator();
        }
    });
}());
