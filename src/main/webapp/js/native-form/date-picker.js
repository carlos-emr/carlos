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
import {el, button, icon} from './dom.js';
import {showDialog} from './dialogs.js';
import {currentLanguage, say} from './messages.js';

const pad = (number, length = 2) => String(number).padStart(length, '0');
const iso = date => pad(date.getUTCFullYear(), 4) + '-' + pad(date.getUTCMonth() + 1) + '-' + pad(date.getUTCDate());

/** Calendar days are handled at midnight UTC: no clock change can move them. */
function utc(year, month, day) {
    const date = new Date(Date.UTC(2000, 0, 1));
    date.setUTCFullYear(year, month, day);
    return date;
}

const fromIso = text => { const [year, month, day] = text.split('-').map(Number); return utc(year, month - 1, day); };

/** The same day in another month, or its last day. */
function addMonths(date, months) {
    const target = utc(date.getUTCFullYear(), date.getUTCMonth() + months, 1);
    const last = utc(target.getUTCFullYear(), target.getUTCMonth() + 1, 0).getUTCDate();
    return utc(target.getUTCFullYear(), target.getUTCMonth(), Math.min(date.getUTCDate(), last));
}

const addDays = (date, days) => utc(date.getUTCFullYear(), date.getUTCMonth(), date.getUTCDate() + days);

/**
 * The one date picker of the engine. Arrow keys move by a day or a week, Page Up and Page Down by a month, with Shift by
 * a year, Home and End within the week; Enter chooses and Escape closes without a change.
 *
 * @param value selected day as yyyy-MM-dd, or null
 * @param near day whose month is shown at first when no day is selected, as yyyy-MM-dd or null
 * @param today clinic day as yyyy-MM-dd
 * @return chosen day as yyyy-MM-dd, an empty text for Clear, null when nothing was chosen
 */
export function pickDate({value, near, today, minYear = 1000, maxYear = 9999, at, canClear = true}) {
    const language = currentLanguage();
    const names = (options, dates) => dates.map(date => new Intl.DateTimeFormat(language, {timeZone: 'UTC', ...options}).format(date));
    const inRange = date => date.getUTCFullYear() >= minYear && date.getUTCFullYear() <= maxYear;
    const clamp = date => date.getUTCFullYear() < minYear ? utc(minYear, 0, 1) : date.getUTCFullYear() > maxYear ? utc(maxYear, 11, 31) : date;
    let current = clamp(fromIso(value || near || today));
    let finish;

    const month = el('select', {class: 'form-select form-select-sm', 'aria-label': say('date.month')},
        ...names({month: 'long'}, Array.from({length: 12}, (none, index) => utc(2000, index, 1))).map((text, index) => el('option', {value: index, text})));
    const year = el('input', {class: 'form-control form-control-sm', type: 'number', min: minYear, max: maxYear, 'aria-label': say('date.year')});
    const week = Array.from({length: 7}, (none, index) => utc(2023, 0, 1 + index));
    const short = names({weekday: 'short'}, week);
    const head = el('tr', {}, ...names({weekday: 'long'}, week).map((text, index) => el('th', {scope: 'col', abbr: text, text: short[index]})));
    const days = el('tbody');
    const move = (date, focus) => {
        if (!inRange(date)) return;
        current = date;
        draw();
        if (focus) days.querySelector('[tabindex="0"]').focus();
    };
    const step = (months, name, label) => el('button', {type: 'button', class: 'btn btn-sm btn-outline-secondary', 'aria-label': label,
        on: {click: () => move(clamp(addMonths(current, months)))}}, icon(name));
    function draw() {
        month.value = current.getUTCMonth();
        year.value = current.getUTCFullYear();
        const first = utc(current.getUTCFullYear(), current.getUTCMonth(), 1);
        const start = addDays(first, -first.getUTCDay());
        const full = new Intl.DateTimeFormat(language, {timeZone: 'UTC', dateStyle: 'full'});
        days.replaceChildren(...Array.from({length: 6}, (none, row) => el('tr', {}, ...Array.from({length: 7}, (nothing, column) => {
            const date = addDays(start, row * 7 + column);
            const text = iso(date);
            const other = date.getUTCMonth() !== current.getUTCMonth();
            return el('td', {'aria-selected': text === value ? 'true' : 'false'}, el('button', {
                type: 'button', text: date.getUTCDate(), 'data-date': text, 'aria-label': full.format(date), 'aria-current': text === today ? 'date' : undefined,
                disabled: !inRange(date), tabindex: text === iso(current) ? '0' : '-1', class: 'nf-day' + (other ? ' nf-other-month' : '') + (text === value ? ' nf-selected' : ''),
                on: {click: () => finish(text)}
            }));
        }))));
    }
    month.addEventListener('change', () => move(clamp(addMonths(current, month.value - current.getUTCMonth()))));
    year.addEventListener('change', () => {
        const wanted = Number(year.value);
        if (Number.isInteger(wanted) && wanted >= minYear && wanted <= maxYear) move(addMonths(current, (wanted - current.getUTCFullYear()) * 12));
        else year.value = current.getUTCFullYear();
    });
    days.addEventListener('keydown', event => {
        const next = {
            ArrowLeft: () => addDays(current, -1), ArrowRight: () => addDays(current, 1), ArrowUp: () => addDays(current, -7), ArrowDown: () => addDays(current, 7),
            Home: () => addDays(current, -current.getUTCDay()), End: () => addDays(current, 6 - current.getUTCDay()),
            PageUp: () => addMonths(current, event.shiftKey ? -12 : -1), PageDown: () => addMonths(current, event.shiftKey ? 12 : 1)
        }[event.key]?.();
        if (!next) return;
        event.preventDefault();
        move(next, true);
    });
    draw();
    const buttons = [{label: say('dialog.cancel'), value: null}];
    if (canClear && (value || near)) buttons.push({label: say('date.clear'), value: ''});
    if (inRange(fromIso(today))) buttons.push({label: say('date.today'), value: today});
    return showDialog({
        title: say('date.title'), at, classes: ['nf-calendar-dialog'], buttons,
        body: [el('div', {class: 'nf-calendar-head'}, step(-1, 'chevron-left', say('date.previousMonth')), month, year, step(1, 'chevron-right', say('date.nextMonth'))),
            el('table', {class: 'nf-calendar', role: 'grid'}, el('thead', {}, head), days)],
        opened(dialog, close) {
            finish = close;
            days.querySelector('[tabindex="0"]').focus();
        }
    });
}
