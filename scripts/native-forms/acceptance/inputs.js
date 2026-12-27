/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
'use strict';

/**
 * Answers for a test, calculated from the control alone so that every program receives the same ones. A scenario chooses
 * one of four neighbouring ticks and one option of each list; together the scenarios choose every option at least once.
 */
const {createHash} = require('node:crypto');

const ROTATION = 4;
/** After `all` every tick is taken away again, each box gets the other one of 0 and nothing, and the dates lie before 1970. */
const SCENARIOS = ['blank', 'first', 'second', 'limits', 'zero', 'all', 'cleared'];
/** Two saves of a new record in which only the first page is answered: an answer that appears anywhere else was invented. */
const UNTOUCHED = {untouched: 'first', 'untouched-again': 'second'};
const HOSTILE = 'É"ç\'<b>&à;%';
const LEAP_DAY = [2024, 2, 29], OLD_DAY = [1968, 2, 29];
const MAX_EXTRA = 8;

const isText = control => control.type !== 'checkbox' && control.type !== 'radio' && control.type !== 'select' && control.type !== 'hidden';
const code = (name, scenario) => createHash('sha256').update(name + '\n' + scenario).digest('hex').slice(0, 8);

/** text, date or number. A calendar or a typed column decides; a free text column is text until the page refuses it. */
function kindOf(control, column) {
    if (control.dateFormat || /^(date|datetime|timestamp)\b/.test(column || '')) return 'date';
    if (/^(tinyint|smallint|mediumint|int|bigint|decimal|float|double)\b/.test(column || '')) return 'number';
    return 'text';
}

/** Characters that fit both the control and the narrowest column that receives them. */
function capacity(control, lengths) {
    return Math.min(control.maxLength || Infinity, ...lengths.filter(Boolean), control.type === 'textarea' ? 2000 : 255);
}

const columnLength = type => { const m = /^(?:var)?char\((\d+)\)/.exec(type || ''); return m ? Number(m[1]) : null; };

function textFor(control, scenario, size) {
    const id = code(control.name, scenario);
    let value;
    if (scenario === 'zero' || scenario === 'cleared') value = (scenario === 'zero') === Boolean(control.order % 2) ? '' : '0';
    else if (scenario === 'second') value = control.type === 'textarea' ? `${id} ${HOSTILE}\nline 2 ${HOSTILE}` : `${id.slice(0, 4)} ${HOSTILE}`;
    else if (scenario === 'limits') value = (id + ' FAKE ' + control.name + ' ').repeat(200).slice(0, Number.isFinite(size) ? size : 2000).replace(/\s$/, '.');
    else value = `${id.slice(0, 4)} FAKE ${control.name}`;
    // A control for one or two characters gets the start of its own code, so that neighbours still differ.
    return value.length <= size ? value : value.slice(0, size).trimEnd();
}

function numberFor(control, scenario, column, size, {scale: places}) {
    const [, digits, scale] = /\((\d+)(?:,(\d+))?\)/.exec(column || '') || [];
    const whole = /int\b/.test(column || '');
    let value;
    if (places) return scenario === 'zero' || scenario === 'cleared' ? (0).toFixed(places) : (scenario === 'limits' ? 9999.9 : 10 + control.order % 90 + 0.5).toFixed(places);
    // Where a page calculates with a number, a blank beside a zero is a case of its own; `blank` covers blanks.
    if (scenario === 'zero') value = control.order % 2 && !control.isNumber ? '' : '0';
    else if (scenario === 'cleared') value = control.order % 2 && !control.isNumber ? '0' : '';
    else if (control.max !== undefined) value = String(scenario === 'limits' ? control.max : control.min + (1 + control.order) % (control.max - control.min + 1));
    else if (scenario === 'limits' && /^tinyint/.test(column || '')) value = '127';
    else if (scenario === 'limits' && whole) value = '9'.repeat(Math.min(Number(digits) || 4, 9, size));
    else if (scenario === 'limits' && digits) value = '9'.repeat(digits - (scale || 0)) + (Number(scale) ? '.' + '9'.repeat(scale) : '');
    else if (scenario === 'limits') value = '9'.repeat(Math.min(size, 9));
    else if (scenario === 'second' && !whole) value = `${1 + control.order % 9}.${1 + control.order % 8}`;
    else value = String(10 + control.order % 90);
    return value.length <= size ? value : value.slice(0, size).replace(/\.$/, '');
}

function dateFor(control, scenario, required) {
    if (scenario === 'zero' && !required) return '';
    let [y, m, d] = scenario === 'cleared' ? OLD_DAY : LEAP_DAY;
    if (scenario !== 'limits' && scenario !== 'cleared') {
        const day = new Date(Date.UTC(2026, 6, 1 + (control.order * 7 + SCENARIOS.indexOf(scenario)) % 170));
        [y, m, d] = [day.getUTCFullYear(), day.getUTCMonth() + 1, day.getUTCDate()];
    }
    const two = n => String(n).padStart(2, '0');
    const format = control.dateFormat === 'iso' ? '%Y-%m-%d' : control.dateFormat || '%Y/%m/%d';
    return format.replace(/%Y/g, y).replace(/%y/g, two(y % 100)).replace(/%m/g, two(m)).replace(/%d/g, two(d)).replace(/%[HMS]/g, '00');
}

/** Length of a column that a longer text could overrun, else 0. A box with a limit of its own is tried as well, so that every program gets the same answers. */
function overflow(control, types) {
    const length = Math.min(...types.map(columnLength).filter(Boolean));
    return isText(control) && !control.readOnly && !control.dateFormat && control.max === undefined && kindOf(control, types[0]) !== 'date' && Number.isFinite(length) ? length : 0;
}

/** Scenario names a form needs: the standard ones, one more per option that four choices do not reach, and too-long if a box takes more than its column. */
function scenariosFor(controls, columnsOf = () => []) {
    const questions = Object.values(Object.groupBy(controls.filter(c => c.question), c => c.question)).map(members => members.length);
    const most = Math.max(0, ...questions, ...controls.filter(c => c.options && !c.disabled).map(c => c.options.length));
    const extra = Math.min(MAX_EXTRA, Math.max(0, most - ROTATION));
    return [...SCENARIOS, ...Array.from({length: extra}, (_, i) => `option-${ROTATION + 1 + i}`), ...controls.some(c => overflow(c, columnsOf(c.name))) ? ['too-long'] : []];
}

/**
 * @param controls     as the page agent reports them
 * @param columnsOf    control name -> column types of that name in each program's own table
 * @param kinds        control key -> kind that replaces the guess after a page refused it
 * @param rules        what the page demands without naming the field: {numbers: pattern of names, scale: decimal places, times: HH:mm fields, datesRequired}
 * @return control key -> value; a tick is true or false, a radio group or list has the value of its option
 */
function planInputs(controls, scenario, columnsOf, kinds = {}, rules = {}) {
    if (scenario === 'blank') return {};
    if (scenario in UNTOUCHED) return planInputs(controls, UNTOUCHED[scenario], columnsOf, kinds, rules);
    // nosemgrep: javascript.lang.security.audit.detect-non-literal-regexp.detect-non-literal-regexp -- rules.numbers comes from repository-owned acceptance/workflows.json
    const demandsNumber = c => c.isNumber || rules.numbers && new RegExp(`^(?:${rules.numbers})$`).test(c.name);
    const demandsTime = c => c.type === 'time' || rules.times?.includes(c.name);
    if (scenario === 'too-long') {
        // A number that loses digits is worse than a text that loses letters. A page that counts its decimals accepts no longer one.
        const lengths = controls.map(c => [c, !demandsTime(c) && !(rules.scale && demandsNumber(c)) && !['date', 'skip'].includes(kinds[c.key]) && overflow(c, columnsOf(c.name))]).filter(([, length]) => length);
        const longer = (c, size) => {
            const start = demandsNumber(c) || (kinds[c.key] || kindOf(c, columnsOf(c.name)[0])) === 'number' ? '' : `${code(c.name, scenario)} FAKE ${c.name} `;
            return start.padEnd(size, '1234567890').slice(0, size);
        };
        return Object.assign(planInputs(controls, 'first', columnsOf, kinds, rules), Object.fromEntries(lengths.map(([c, length]) => [c.key, longer(c, length + 15)])));
    }
    const plan = {}, step = SCENARIOS.indexOf(scenario) - 1;
    const option = scenario.startsWith('option-') ? Number(scenario.slice(7)) - 1 : step;
    let ticks = 0;
    for (const control of controls) {
        if (control.type === 'hidden' || control.readOnly) continue;
        if (control.question) {
            const members = controls.filter(c => c.question === control.question);
            plan[control.key] = members.indexOf(control) === option % members.length;
        } else if (control.type === 'checkbox') {
            const turn = ticks++ % ROTATION;
            if (scenario === 'cleared') plan[control.key] = false;
            else if (option === step && (!control.lone || turn === step)) plan[control.key] = scenario === 'all' || turn === step;
        } else if (control.options) {
            if (control.options.length) plan[control.key] = control.options[option % control.options.length].value;
        } else if (option === step && demandsTime(control)) {
            const pad = n => String(n).padStart(2, '0');
            plan[control.key] = scenario === 'cleared' ? '' : scenario === 'zero' ? '00:00' : scenario === 'limits' ? '23:59' :
                pad((control.order + step) % 24) + ':' + pad((control.order * 7 + step) % 60);
        } else if (option === step) {
            const types = columnsOf(control.name), size = capacity(control, types.map(columnLength));
            const kind = kinds[control.key] || (demandsNumber(control) ? 'number' : kindOf(control, types[0]));
            plan[control.key] = kind === 'skip' ? '' : kind === 'date' ? dateFor(control, scenario, rules.datesRequired) :
                kind === 'number' ? numberFor(control, scenario, types[0], size, rules) :
                kind === 'small' ? numberFor({...control, min: 0, max: 9}, scenario, types[0], size, rules) : textFor(control, scenario, size);
        }
    }
    return plan;
}

/** The plan reduced to one answer, for a form of a single page, and to what the page demands with it. */
function fewest(controls, plan, rules = {}) {
    // A note keeps any text; a short box may be filled from the chart again. A page that counts the decimals of a number demands it.
    // nosemgrep: javascript.lang.security.audit.detect-non-literal-regexp.detect-non-literal-regexp -- rules.numbers comes from repository-owned acceptance/workflows.json
    const boxes = controls.filter(c => isText(c) && plan[c.key]), demanded = c => rules.scale && new RegExp(`^(?:${rules.numbers})$`).test(c.name);
    const kept = new Set([boxes.find(c => c.type === 'textarea') || boxes[0], ...boxes.filter(demanded)].filter(Boolean).map(c => c.key));
    return Object.fromEntries(Object.entries(plan).filter(([key, value]) => kept.has(key) || !boxes.length && value));
}

/** Next guess for a field whose value the page refused. */
const NEXT_KIND = {text: 'number', number: 'small', small: 'date', date: 'skip', skip: 'skip'};

/** Options that no scenario chose, named so that incomplete coverage is visible and never counted as tested. */
function uncovered(controls, plans) {
    const result = [];
    for (const control of controls.filter(c => c.type !== 'hidden')) {
        const chosen = new Set(plans.map(plan => plan[control.key]).filter(v => v !== undefined));
        if (control.type === 'checkbox') { if (!chosen.has(true)) result.push(control.key); }
        else if (control.options) control.options.filter(o => !chosen.has(o.value)).forEach(o => result.push(`${control.key}=${o.value}`));
        else if (!chosen.size) result.push(control.key);
    }
    return result;
}

module.exports = {SCENARIOS, UNTOUCHED, NEXT_KIND, fewest, overflow, isText, kindOf, columnLength, scenariosFor, planInputs, uncovered};
