/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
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

// One calendar for form controls and modal editors. The picker only owns a
// draft. In particular, opening an old record must never normalize its dates.
class NativeCalendar {
    constructor(today, report) {
        this.today = today;
        this.report = report;
    }

    // Only narrow declared field bounds to the range accepted by the writer.
    static restrict(fields, storage) {
        if (storage === undefined) return;
        const {minYear, maxYear} = storage;
        if (!Number.isInteger(minYear) || !Number.isInteger(maxYear) ||
                minYear < 1 || maxYear > 9999 || minYear > maxYear) throw new Error('Invalid storage range');
        for (const field of fields.values()) {
            if (field.valueType !== 'date') continue;
            field.minYear = Math.max(minYear, field.minYear ?? minYear);
            field.maxYear = Math.min(maxYear, field.maxYear ?? maxYear);
            if (field.minYear > field.maxYear) throw new Error('Unsupported date range');
        }
    }

    static valid(iso, bounds = {}) {
        return Boolean(iso) && Definition.calendarDate(iso, {
            minYear: bounds.minYear, maxYear: bounds.maxYear
        }) === iso;
    }

    // Flatpickr works with local civil dates. A UTC midnight or the built-in
    // two-digit year conversion would pick the wrong day in some time zones.
    static local(iso) {
        const [year, month, day] = iso.split('-').map(Number);
        const date = new Date(2000, 0, 1, 12);
        date.setFullYear(year, month - 1, day);
        return date;
    }

    static #clock(time) {
        if (time === undefined) return;
        const clock = element('input', 'form-control mb-2');
        clock.id = 'calendar-time';
        clock.type = 'time';
        clock.required = true;
        clock.setAttribute('aria-label', 'Time');
        clock.value = time;
        return clock;
    }
    open({value, time, bounds = {}, apply}) {
        const dialog = makeDialog('calendar', time === undefined ? 'Select date' : 'Select date and time');
        const clock = NativeCalendar.#clock(time);
        const draft = element('input', 'form-control mb-2');
        draft.id = 'calendar-date';
        draft.autocomplete = 'off';
        draft.placeholder = 'YYYY-MM-DD';
        draft.setAttribute('aria-label', 'Date (YYYY-MM-DD)');
        draft.required = true;
        draft.value = NativeCalendar.valid(value, bounds) ? value : '';
        const commit = () => {
            if (!NativeCalendar.valid(draft.value, bounds)) {
                draft.setCustomValidity('Enter a valid date in YYYY-MM-DD format within the permitted range.');
                draft.reportValidity();
                return;
            }
            if (clock && !clock.reportValidity()) return;
            apply(draft.value, clock?.value);
            dialog.close();
        };
        const footer = element('footer');
        footer.append(makeButton('Cancel', null, () => dialog.close()),
            makeButton(clock ? 'Set date and time' : 'Set date', 'check', commit, 'btn btn-sm btn-primary'));

        // Keep manual input independent. Flatpickr's permissive parser can
        // roll a mistyped date into another month on blur before validation.
        const proxy = element('input');
        proxy.hidden = true;
        proxy.tabIndex = -1;
        dialog.append(draft);
        if (clock) dialog.append(clock);
        dialog.append(proxy, footer);
        dialog.showModal();
        let picker;
        try {
            const code = document.documentElement.lang.split('-')[0].toLowerCase();
            const locale = ['fr', 'es', 'pl', 'pt'].includes(code) ? code : 'default';
            if (!window.flatpickr?.l10ns?.[locale]) throw new Error('Calendar unavailable');
            const options = {
                inline: true, disableMobile: true, dateFormat: 'Y-m-d', locale,
                onChange: ([date]) => {
                    if (!date) return;
                    draft.value = [String(date.getFullYear()).padStart(4, '0'),
                        String(date.getMonth() + 1).padStart(2, '0'),
                        String(date.getDate()).padStart(2, '0')].join('-');
                    draft.setCustomValidity('');
                }
            };
            if (bounds.minYear) options.minDate = NativeCalendar.local(bounds.minYear + '-01-01');
            if (bounds.maxYear) options.maxDate = NativeCalendar.local(bounds.maxYear + '-12-31');
            if (draft.value) options.defaultDate = NativeCalendar.local(draft.value);
            if (NativeCalendar.valid(this.today, bounds)) options.now = NativeCalendar.local(this.today);
            picker = window.flatpickr(proxy, options);
            if (!picker?.calendarContainer || !dialog.contains(picker.calendarContainer))
                throw new Error('Calendar initialization failed');
            dialog.addEventListener('close', () => picker.destroy(), {once: true});
        } catch {
            picker?.destroy?.();
            dialog.remove();
            const problem = 'The calendar could not be loaded. No date was changed. Reopen the form or contact support.';
            if (document.querySelector('dialog[open]')) window.alert(problem);
            else this.report(problem, true);
            return;
        }
        draft.addEventListener('input', () => {
            draft.setCustomValidity('');
            if (NativeCalendar.valid(draft.value, bounds)) picker.setDate(NativeCalendar.local(draft.value), false);
            else picker.clear(false);
        });
        draft.addEventListener('keydown', event => {
            if (event.key === 'Enter') {
                event.preventDefault();
                commit();
            }
        });
        draft.select();
    }
}
