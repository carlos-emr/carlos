/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 */
/**
 * Shared client logic for the Part A rehabilitation-study questionnaires.
 *
 * Each form declares data-start="rehab-part-a" and a JSON data-config attribute using field names
 * (never brittle DOM indices). Positions are resolved against form.elements at startup so that
 * form/formScripts.js validation continues to operate identically across DOM changes.
 */
(function () {
    'use strict';

    const DISTANCE_FORMAT = /^[0-9]{1,4}\.[0-9]$/;
    const CESD_REVERSE_QUESTIONS = new Set([4, 8, 12, 16]);
    const CESD_WEIGHTS = { Rare: 0, Some: 1, Occ: 2, Most: 3 };
    const CAREGIVER_YES_NAMES = Array.from({ length: 13 }, (_, index) => 'Q' + (index + 1) + 'Y');

    const states = new WeakMap();

    const numberOf = (control) => Number(control.closest('[id^="page"]').id.slice('page'.length));
    const elementOf = (number) => document.getElementById('page' + number);

    function show(state, number) {
        state.pages.forEach((_, index) => {
            const page = elementOf(index + 1);
            if (page) {
                page.style.display = index + 1 === number ? 'block' : 'none';
            }
        });
    }

    function runChecks(checks) {
        return checks.every((check) =>
            window.isFormCompleted(check.start, check.end, check.minCheck, check.minText));
    }

    function runConfirmRanges(ranges) {
        return ranges.every((range) =>
            window.confirmRange(0, [[range.min, range.max, ...range.fields]], range.message));
    }

    function checkBeforeNext(page) {
        for (const index of page.singleNumeric) {
            if (!window.oneFieldIsNumeric(0, index)) {
                return false;
            }
        }
        if (page.numericFields.length && !window.allAreNumeric(0, page.numericFields)) {
            return false;
        }
        if (page.answers.length && !window.is1CheckboxChecked(0, page.answers.flat())) {
            return false;
        }
        if (page.ranges.length && !window.areInRange(0, page.ranges)) {
            return false;
        }
        if (!runConfirmRanges(page.confirmRanges)) {
            return false;
        }
        return runChecks(page.checks);
    }

    function checkBeforeSave(state, form) {
        if (state.distanceField !== null) {
            const field = form.elements[state.distanceField];
            const value = field ? field.value : '';
            if (!DISTANCE_FORMAT.test(value)) {
                window.alert(form.dataset.distanceFormatMessage || '');
                return false;
            }
        }
        if (state.pages.length > 0) {
            const current = state.pages.find((page, index) => {
                const element = elementOf(index + 1);
                return page.saveChecksCurrent && element && element.style.display === 'block';
            });
            if (current) {
                return runConfirmRanges(current.confirmRanges) && runChecks(current.checks);
            }
            return state.pages.every((page) => runChecks(page.checks));
        }
        return runChecks(state.checks);
    }

    function resolveState(form) {
        const raw = JSON.parse(form.dataset.config || '{}');
        const names = [...form.elements].map((field) => field.name);
        const placeOf = (name) => names.indexOf(name);
        const resolveRanges = (list) => (list || []).map((entry) => [entry[0], entry[1], ...entry.slice(2).map(placeOf)]);
        const resolveChecks = (list) => (list || []).map((check) => ({
            start: placeOf(check.start),
            end: placeOf(check.end),
            minCheck: check.minCheck,
            minText: check.minText
        }));
        const resolveConfirmRanges = (list) => (list || []).map((range) => ({
            min: range.min,
            max: range.max,
            fields: range.fields.map(placeOf),
            message: range.message
        }));
        const choiceFormat = (raw.choiceFormat || []).map((pair) => pair.map(placeOf));
        const allNumericField = (raw.allNumericField || []).map(placeOf);
        const allMatch = resolveRanges(raw.allMatch);
        const pages = (raw.pages || []).map((page) => ({
            answers: (page.answers || []).map((pair) => pair.map(placeOf)),
            singleNumeric: (page.singleNumeric || []).map(placeOf),
            numericFields: (page.numericFields || []).map(placeOf),
            ranges: resolveRanges(page.ranges),
            confirmRanges: resolveConfirmRanges(page.confirmRanges),
            checks: resolveChecks(page.checks),
            saveChecksCurrent: Boolean(page.saveChecksCurrent)
        }));
        return {
            choiceFormat,
            allNumericField,
            allMatch,
            pages,
            checks: resolveChecks(raw.checks),
            saveChecksForm: Boolean(raw.saveChecksForm),
            distanceField: raw.distanceField ? placeOf(raw.distanceField) : null,
            width: raw.width || 768,
            height: raw.height || 768
        };
    }

    function stateOf(control) {
        const form = control.closest('form');
        return form ? { form, state: states.get(form) } : { form: null, state: null };
    }

    function calculateCesdScore(form) {
        if (!window.is1CheckboxChecked(0, window.choiceFormat)) {
            return;
        }
        let score = 0;
        for (let q = 1; q <= 20; q++) {
            const reverse = CESD_REVERSE_QUESTIONS.has(q);
            for (const [suffix, weight] of Object.entries(CESD_WEIGHTS)) {
                const field = form.elements.namedItem('Q' + q + suffix);
                if (field && field.checked) {
                    score += reverse ? (3 - weight) : weight;
                }
            }
        }
        const scoreField = form.elements.namedItem('score');
        if (scoreField) {
            scoreField.value = String(score);
        }
    }

    function calculateCaregiverScore(form) {
        let score = 0;
        for (const name of CAREGIVER_YES_NAMES) {
            const field = form.elements.namedItem(name);
            if (field && field.checked) {
                score++;
            }
        }
        const scoreField = form.elements.namedItem('score1');
        if (scoreField) {
            scoreField.value = String(score);
        }
    }

    function calculateGripAverage(control, form) {
        const group = control.dataset.group;
        if (!group) {
            return;
        }
        const output = form.elements.namedItem(group + 'Avg');
        if (!output) {
            return;
        }
        let total = 0;
        for (let trial = 1; trial <= 3; trial++) {
            const field = form.elements.namedItem(group + trial);
            const raw = field ? field.value.trim() : '';
            if (raw === '') {
                output.value = '';
                return;
            }
            const parsed = Number(raw);
            if (!Number.isFinite(parsed)) {
                output.value = '';
                return;
            }
            total += parsed;
        }
        output.value = String(total / 3);
    }

    carlosPage.start('rehab-part-a', (form) => {
        const state = resolveState(form);
        states.set(form, state);
        // form/formScripts.js reads these globals when saving.
        window.choiceFormat = state.choiceFormat.length ? state.choiceFormat.flat() : null;
        window.allNumericField = state.allNumericField.length ? state.allNumericField : null;
        window.allMatch = state.allMatch.length ? state.allMatch : null;
        window.resizeTo(state.width, state.height);
    });

    carlosPage.on('click', {
        'rehab-part-a.next': (button) => {
            const { state } = stateOf(button);
            if (!state) {
                return;
            }
            const number = numberOf(button);
            const page = state.pages[number - 1];
            if (page && checkBeforeNext(page)) {
                show(state, number + 1);
            }
        },
        'rehab-part-a.previous': (button) => {
            const { state } = stateOf(button);
            if (state) {
                show(state, numberOf(button) - 1);
            }
        },
        'rehab-part-a.save': (button, event) => {
            const { form, state } = stateOf(button);
            if (!form || !state) {
                return;
            }
            if ((state.saveChecksForm && !checkBeforeSave(state, form)) || !window.onSave()) {
                event.preventDefault();
            }
        },
        'rehab-part-a.save-exit': (button, event) => {
            const { form, state } = stateOf(button);
            if (!form || !state) {
                return;
            }
            if (!checkBeforeSave(state, form) || !window.onSaveExit()) {
                event.preventDefault();
            }
        },
        'rehab-part-a.exit': () => window.onExit(),
        'rehab-part-a.cesd-score': (button) => {
            const { form } = stateOf(button);
            if (form) {
                calculateCesdScore(form);
            }
        }
    });

    carlosPage.on('change', {
        'rehab-part-a.caregiver-score': (control) => {
            const { form } = stateOf(control);
            if (form) {
                calculateCaregiverScore(form);
            }
        },
        'rehab-part-a.round-cost': (control) => {
            const raw = control.value.trim();
            if (raw === '') {
                return;
            }
            const parsed = Number(raw);
            if (Number.isFinite(parsed)) {
                control.value = String(Math.round(parsed));
            }
        },
        'rehab-part-a.grip-avg': (control) => {
            const { form } = stateOf(control);
            if (form) {
                calculateGripAverage(control, form);
            }
        }
    });
}());
