/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */

/**
 * The calendar day of a date that a form page has at hand, in the local time zone.
 *
 * <p>The text is read here because the browser takes "2026-01-01" as midnight in UTC, which is still
 * 31 December in Canada.</p>
 *
 * @param {string|Date} value "2026-01-31" as the server writes it, "31/1/2026" as the Rourke boxes hold it, or a Date
 * @returns {?{year: number, month: number, day: number}} null when there is no such day
 */
function calendarDay(value) {
    if (value instanceof Date) {
        return Number.isNaN(value.getTime()) ? null
            : { year: value.getFullYear(), month: value.getMonth() + 1, day: value.getDate() };
    }
    const text = String(value ?? '').trim();
    const iso = /^(\d{4})-(\d{1,2})-(\d{1,2})$/.exec(text);
    const parts = iso ? iso.slice(1) : (/^(\d{1,2})\/(\d{1,2})\/(\d{4})$/.exec(text) || []).slice(1).reverse();
    if (!parts.length) return null;
    const [year, month, day] = parts.map(Number);
    const date = new Date(year, month - 1, day);
    return date.getMonth() + 1 === month && date.getDate() === day ? { year, month, day } : null;
}

/**
 * A patient's age on a day, as whole units that have passed since the day of birth. Each number stands
 * for the whole age: a child of 14 months has the months 14 and the years 1.
 *
 * <p>Months and years end like those of java.time.Period, which the server uses: where the last month has
 * no such day, the unit ends on the first of the next month. A child born on 31 January is one month old
 * on 1 March.</p>
 *
 * @param {string|Date} birth day of birth
 * @param {string|Date} on day to tell the age for
 * @returns {?{days: number, weeks: number, months: number, years: number}} null when either day is unknown
 */
function completedAge(birth, on) {
    const from = calendarDay(birth);
    const to = calendarDay(on);
    if (!from || !to) return null;
    // Counted in UTC, where every day has 24 hours; local days have 23 or 25 when the clocks change.
    const days = (Date.UTC(to.year, to.month - 1, to.day) - Date.UTC(from.year, from.month - 1, from.day)) / 86400000;
    const months = (to.year - from.year) * 12 + to.month - from.month - (to.day < from.day ? 1 : 0);
    return { days, weeks: Math.floor(days / 7), months, years: Math.floor(months / 12) };
}
