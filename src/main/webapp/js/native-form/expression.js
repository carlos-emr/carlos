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

/*
 * Expression language of native forms in the browser: docs/native-forms/spec/expressions.md. The server has a twin in
 * form/engine/expression, and both run src/test/resources/native-forms/expressions.json. No eval, no dependency.
 *
 * Values: text is a string, yes/no a boolean, a number a Decimal, a calendar date a Day, a list an array, and rows an
 * array of plain objects. A missing value is null everywhere, never undefined and never an empty string.
 *
 * compile(json) checks an expression and returns a frozen object; evaluate(compiled, context) gives a value or null.
 * The context has the methods item(id), written(id) (the text of an answer, also when it is no value), column(id), stored(id), fact(name), derived(name), result(operation, field)
 * (without field: all rows), parameter(name), variable(name), record(name), submission(), rows(group) and at(row) (the
 * same context with the answers of one row in front), and the properties zone (IANA identifier) and locale. An optional
 * property work, {left: NODES}, is shared by the evaluations that count as one request. record('firstRelease') is the
 * release that saved the first revision, which for a new record is the release of the package itself. It is an empty text
 * for the earlier program, and null when it could not be read.
 */

/** Evaluated nodes per request. */
export const NODES = 200000;
const MAXIMUM_TEXT = 1000000;
const MAXIMUM_DEPTH = 200;
const MAXIMUM_PARTS = 5000;
const MAXIMUM_ARGUMENTS = 1000;
/** Operators that leave missing arguments out, so that one of them is enough for a value. */
const CONTENT_WITH_ONE = new Set(['first', 'concat', 'join', 'sum', 'mean', 'min', 'max']);

/** An expression breaks the specification. The pointer is its position below the pointer given to compile. */
export class ExpressionError extends Error {
    constructor(pointer, message) {
        super(message);
        this.name = 'ExpressionError';
        this.pointer = pointer;
    }
}

// ---- numbers

const DIGITS = 34;
const DECIMALS = 40;
const FULL = 10n ** BigInt(DIGITS);
const powers = Array.from({length: 120}, (_, n) => 10n ** BigInt(n));
const power10 = n => powers[n] ?? 10n ** BigInt(n);
const magnitude = units => units < 0n ? -units : units;
const digitsOf = units => String(magnitude(units)).length;

/** An exact decimal number: units / 10^scale. Immutable. */
export class Decimal {
    constructor(units, scale = 0) {
        this.units = units;
        this.scale = scale;
        Object.freeze(this);
    }

    /** Plain notation with exactly the decimals of this number. */
    toString() {
        if (!this.scale) return String(this.units);
        const digits = String(magnitude(this.units)).padStart(this.scale + 1, '0');
        return (this.units < 0n ? '-' : '') + digits.slice(0, -this.scale) + '.' + digits.slice(-this.scale);
    }
}
const ZERO = new Decimal(0n);
const ONE = new Decimal(1n);
const whole = number => new Decimal(BigInt(number));

function halfEven(units, divisor) {
    const quotient = units / divisor;
    const twice = magnitude(units % divisor) * 2n;
    if (twice < divisor || (twice === divisor && quotient % 2n === 0n)) return quotient;
    return quotient + (units < 0n ? -1n : 1n);
}

function strip(units, scale) {
    while (scale > 0 && units % 10n === 0n) {
        units /= 10n;
        scale--;
    }
    return new Decimal(units, scale);
}

/** Bounds an exact result: 34 significant digits, 40 decimals, less than 10^30. The server rounds in the same order. */
function limit(units, scale) {
    if (units >= FULL || units <= -FULL) {
        const drop = digitsOf(units) - DIGITS;
        units = halfEven(units, power10(drop));
        scale -= drop;
        if (scale < 0) return null;
    }
    if (scale > DECIMALS) {
        units = halfEven(units, power10(scale - DECIMALS));
        scale = DECIMALS;
    }
    return magnitude(units) >= power10(30 + scale) ? null : strip(units, scale);
}

const aligned = (value, scale) => value.units * power10(scale - value.scale);

export function compareDecimals(a, b) {
    const scale = Math.max(a.scale, b.scale);
    const [left, right] = [aligned(a, scale), aligned(b, scale)];
    return left < right ? -1 : Number(left > right);
}

function total(values) {
    const scale = values.reduce((most, value) => Math.max(most, value.scale), 0);
    return [values.reduce((sum, value) => sum + aligned(value, scale), 0n), scale];
}

function divide(units, scale, by) {
    if (!by.units) return null;
    const shift = Math.max(0, DIGITS + 2 - digitsOf(units) + digitsOf(by.units), by.scale - scale);
    const dividend = units * power10(shift);
    let quotient = dividend / by.units;
    let decimals = scale - by.scale + shift;
    // One more digit records that something follows, so that a tie is recognised.
    if (dividend % by.units) {
        quotient = quotient * 10n + ((dividend < 0n) === (by.units < 0n) ? 1n : -1n);
        decimals++;
    }
    return limit(quotient, decimals);
}

/** Quotient rounded down, and the rest with the sign of the divisor. */
function floorDivide(a, b) {
    if (!b.units) return null;
    const scale = Math.max(a.scale, b.scale);
    const [dividend, divisor] = [aligned(a, scale), aligned(b, scale)];
    const below = dividend % divisor !== 0n && (dividend < 0n) !== (divisor < 0n);
    const quotient = dividend / divisor - (below ? 1n : 0n);
    return {quotient: limit(quotient, 0), rest: limit(dividend - quotient * divisor, scale)};
}

/** Units at the given number of decimals, rounded half up and away from zero. */
function halfUp({units, scale}, digits) {
    if (scale <= digits) return units * power10(digits - scale);
    const divisor = power10(scale - digits);
    const rounded = (magnitude(units) + divisor / 2n) / divisor;
    return units < 0n ? -rounded : rounded;
}

// Fixed point with 50 decimals for real powers. Math.pow differs in the last bit between browsers and Java.
const PLACES = 50;
const UNIT = 10n ** BigInt(PLACES);
const LN2 = 69314718055994530941723212145817656807550013436025n;
const LN10 = 230258509299404568401799145468436420760110148862877n;
const POWER_DIGITS = 12;

function logarithm(value) {
    let halvings = 0n;
    for (; value >= 2n * UNIT; value >>= 1n) halvings++;
    let z = (value - UNIT) * UNIT / (value + UNIT);
    const square = z * z / UNIT;
    let sum = 0n;
    for (let n = 1n; z > 0n; n += 2n) {
        sum += z / n;
        z = z * square / UNIT;
    }
    return 2n * sum + LN2 * halvings;
}

function exponential(value) {
    const small = value >> 8n;
    let term = UNIT;
    let sum = UNIT;
    for (let n = 1n; term > 0n; n++) {
        term = term * small / (UNIT * n);
        sum += term;
    }
    for (let i = 0; i < 8; i++) sum = sum * sum / UNIT;
    return sum;
}

function realPower(base, exponent) {
    const digits = digitsOf(base.units) - 1;
    const log = logarithm(base.units * UNIT / power10(digits)) + LN10 * BigInt(digits - base.scale);
    const power = log * exponent.units / power10(exponent.scale);
    if (power > 70n * UNIT) return null;
    if (power < -100n * UNIT) return ZERO;
    const exponent10 = power / LN10 - (power < 0n ? 1n : 0n);
    const value = exponential(power - LN10 * exponent10);
    const drop = digitsOf(value) - POWER_DIGITS;
    const scale = PLACES - drop - Number(exponent10);
    const units = halfEven(value, power10(drop));
    return scale < 0 ? limit(units * power10(-scale), 0) : limit(units, scale);
}

function raise(base, exponent) {
    const {units, scale} = strip(exponent.units, exponent.scale);
    const from = strip(base.units, base.scale);
    if (!scale && units >= 0n && units <= 64n) return limit(from.units ** units, from.scale * Number(units));
    return from.units > 0n ? realPower(from, {units, scale}) : null;
}

const NUMBER = /^[+-]?(?:\d+(?:\.\d*)?|\.\d+)$/;
const LEADING = /^[+-]?(?:\d+(?:\.\d+)?|\.\d+)/;

function written(text) {
    const [integer, fraction = ''] = text.replace('+', '').split('.');
    const value = new Decimal(BigInt(integer + fraction), fraction.length);
    return value.scale > DECIMALS || magnitude(value.units) >= power10(30 + value.scale) ? null : value;
}

/** Number that a text denotes, surrounding blanks allowed, or null. Keeps the decimals as written. */
export function parseDecimal(text) {
    const trimmed = text?.trim();
    return trimmed && trimmed.length <= 255 && NUMBER.test(trimmed) ? written(trimmed) : null;
}

export const formatDecimal = value => value?.toString() ?? null;

// ---- dates and times

const YEAR_FIRST = /^(\d{4})([-/])(\d{1,2})\2(\d{1,2})$/;
const YEAR_LAST = /^(\d{1,2})([-/])(\d{1,2})\2(\d{4})$/;
const CLOCK = /^(?:([01]?\d|2[0-3]):|([01]\d|2[0-3]))([0-5]\d)$/;
const CLOCK_WITH_SECONDS = /^([01]?\d|2[0-3]):([0-5]\d):[0-5]\d$/;
const PATTERN = /^(?:(?<!y)(?:yyyy|yy)(?!y)|(?<!M)M{1,4}(?!M)|(?<!d)d{1,2}(?!d)|[ /.,-]){1,40}$/;
const ORDERS = ['year-first', 'day-first', 'month-first'];
const UNITS = ['years', 'months', 'weeks', 'days'];
// Fixed here because Java and the browsers abbreviate months differently, and change that between versions.
const MONTHS = {
    en: ['January February March April May June July August September October November December',
        'Jan Feb Mar Apr May Jun Jul Aug Sep Oct Nov Dec'],
    fr: ['janvier février mars avril mai juin juillet août septembre octobre novembre décembre',
        'janv. févr. mars avr. mai juin juil. août sept. oct. nov. déc.'],
    es: ['enero febrero marzo abril mayo junio julio agosto septiembre octubre noviembre diciembre',
        'ene feb mar abr may jun jul ago sept oct nov dic'],
    pl: ['stycznia lutego marca kwietnia maja czerwca lipca sierpnia września października listopada grudnia',
        'sty lut mar kwi maj cze lip sie wrz paź lis gru'],
    pt: ['janeiro fevereiro março abril maio junho julho agosto setembro outubro novembro dezembro',
        'jan. fev. mar. abr. mai. jun. jul. ago. set. out. nov. dez.']
};
const pad = (number, length) => String(number).padStart(length, '0');

/** A calendar date. Immutable; toString() gives yyyy-MM-dd. Create one with parseDate, parseValue or Day.of. */
export class Day {
    constructor(year, month, day) {
        this.year = year;
        this.month = month;
        this.day = day;
        Object.freeze(this);
    }

    /** The date, or null when it does not exist. Years 1 to 9999. */
    static of(year, month, day) {
        return year >= 1 && year <= 9999 && month >= 1 && month <= 12 && day >= 1 && day <= monthLength(year, month)
            ? new Day(year, month, day) : null;
    }

    toString() {
        return pad(this.year, 4) + '-' + pad(this.month, 2) + '-' + pad(this.day, 2);
    }
}

function monthLength(year, month) {
    if (month === 2) return year % 4 === 0 && (year % 100 !== 0 || year % 400 === 0) ? 29 : 28;
    return [4, 6, 9, 11].includes(month) ? 30 : 31;
}

/** Days since 1970-01-01. Counts from March, so that the leap day ends the year. */
function epochDay({year, month, day}) {
    const y = month > 2 ? year : year - 1;
    const era = Math.floor(y / 400);
    const inEra = y - era * 400;
    const inYear = Math.floor((153 * (month + (month > 2 ? -3 : 9)) + 2) / 5) + day - 1;
    return era * 146097 + inEra * 365 + Math.floor(inEra / 4) - Math.floor(inEra / 100) + inYear - 719468;
}

function fromEpochDay(days) {
    const shifted = days + 719468;
    const era = Math.floor(shifted / 146097);
    const inEra = shifted - era * 146097;
    const years = Math.floor((inEra - Math.floor(inEra / 1460) + Math.floor(inEra / 36524) - Math.floor(inEra / 146096)) / 365);
    const inYear = inEra - (365 * years + Math.floor(years / 4) - Math.floor(years / 100));
    const part = Math.floor((5 * inYear + 2) / 153);
    const month = part < 10 ? part + 3 : part - 9;
    return Day.of(years + era * 400 + (month <= 2 ? 1 : 0), month, inYear - Math.floor((153 * part + 2) / 5) + 1);
}

/** Day of a text in the given order, surrounding blanks allowed, or null. */
export function parseDate(text, order = 'year-first') {
    const match = (order === 'year-first' ? YEAR_FIRST : YEAR_LAST).exec(text?.trim());
    if (!match) return null;
    const [first, second, third] = [match[1], match[3], match[4]].map(Number);
    if (order === 'year-first') return Day.of(first, second, third);
    return order === 'day-first' ? Day.of(third, second, first) : Day.of(third, first, second);
}

/** Text of a day in a pattern of yyyy yy MM M MMM MMMM dd d and separators. */
export function formatDate(date, pattern, locale = 'en') {
    if (!date) return null;
    const [long, short] = MONTHS[String(locale).split(/[-_]/)[0].toLowerCase()] ?? MONTHS.en;
    return pattern.replace(/y+|M+|d+/g, part => {
        switch (part) {
            case 'yyyy': return pad(date.year, 4);
            case 'yy': return pad(date.year % 100, 2);
            case 'MMMM': return long.split(' ')[date.month - 1];
            case 'MMM': return short.split(' ')[date.month - 1];
            case 'MM': return pad(date.month, 2);
            case 'M': return String(date.month);
            case 'dd': return pad(date.day, 2);
            default: return String(date.day);
        }
    });
}

function addMonths(date, months) {
    const index = date.year * 12 + date.month - 1 + months;
    const [year, month] = [Math.floor(index / 12), (index % 12 + 12) % 12 + 1];
    return Day.of(year, month, Math.min(date.day, monthLength(year, month)));
}

/** Completed units. A birthday that a month lacks falls on the first day of the next one: born on 29 February, a year older on 1 March. */
function age(birth, on, unit) {
    const days = epochDay(on) - epochDay(birth);
    if (days < 0) return null;
    if (unit === 'days') return whole(days);
    if (unit === 'weeks') return whole(Math.floor(days / 7));
    let months = (on.year - birth.year) * 12 + on.month - birth.month;
    if (on.day < birth.day) months--;
    return whole(unit === 'months' ? months : Math.floor(months / 12));
}

function minutes(time) {
    const clock = CLOCK.exec(time) ?? CLOCK_WITH_SECONDS.exec(time);
    if (!clock) return null;
    return clock.length === 4 ? Number(clock[1] ?? clock[2]) * 60 + Number(clock[3]) : Number(clock[1]) * 60 + Number(clock[2]);
}

const formatters = new Map();

/** Clock reading of an instant in a zone, as if it were UTC. */
function project(instant, zone) {
    if (!formatters.has(zone)) formatters.set(zone, new Intl.DateTimeFormat('en-CA', {
        timeZone: zone, calendar: 'gregory', numberingSystem: 'latn', hourCycle: 'h23',
        year: 'numeric', month: 'numeric', day: 'numeric', hour: 'numeric', minute: 'numeric', second: 'numeric'
    }));
    const parts = Object.fromEntries(formatters.get(zone).formatToParts(instant).map(part => [part.type, Number(part.value)]));
    return (epochDay(parts) * 86400 + parts.hour * 3600 + parts.minute * 60 + parts.second) * 1000;
}

/** Instant of a clinic-local time. The first of the two when the clocks go back and the time occurs twice, null when they skip it. */
function instant(date, time, zone) {
    const clock = minutes(time);
    if (clock === null) return null;
    const local = (epochDay(date) * 1440 + clock) * 60000;
    const offsets = new Set([local - 86400000, local, local + 86400000].map(ms => project(ms, zone) - ms));
    const matches = [...offsets].map(offset => local - offset).filter(ms => project(ms, zone) === local);
    return matches.length ? Math.min(...matches) : null;
}

function elapsed(from, fromTime, to, toTime, zone) {
    const [start, end] = [instant(from, fromTime, zone), instant(to, toTime, zone)];
    if (start === null || end === null) return null;
    // Before the time zones, about 1890, the clocks of a place differ from today's by a fraction of a minute.
    return whole(Math.trunc((end - start) / 60000));
}

// ---- values

/** Value of a canonical text: true/false, plain decimal, yyyy-MM-dd or the text itself. Null for anything else. */
export function parseValue(type, text) {
    if (text === null || text === undefined || text === '') return null;
    switch (type) {
        case 'boolean': return text === 'true' ? true : text === 'false' ? false : null;
        case 'decimal': return parseDecimal(text);
        case 'date': return /^\d{4}-\d\d-\d\d$/.test(text) ? parseDate(text) : null;
        case 'text': return text;
        default: throw new TypeError('Unknown value type');
    }
}

/** Canonical text of a plain value, or null. */
export const formatValue = value => value === null || value === undefined ? null : String(value);

function compare(a, b) {
    if (a instanceof Decimal) return compareDecimals(a, b);
    if (a instanceof Day) return epochDay(a) - epochDay(b);
    return a < b ? -1 : Number(a > b);
}

/** Whether two present values of one type are the same. Numbers are compared by value: 7.5 is 7.50. */
export function equal(a, b) {
    if (a instanceof Decimal) return b instanceof Decimal && compareDecimals(a, b) === 0;
    if (a instanceof Day) return b instanceof Day && a.year === b.year && a.month === b.month && a.day === b.day;
    return a === b;
}

// ---- operators

const present = value => value !== null && value !== undefined;
/**
 * Whether a value answers a question. A text of blanks, tabs and line breaks does not: the earlier pages stored that for every
 * empty text box. This is for conditions, checks and paper. What is stored, compared or shown as history stays as it is.
 */
export const isAnswer = value => present(value) && !(typeof value === 'string' && value.trim() === '');
/** A whole number of the range of an int, or null. */
function index({units, scale}) {
    const value = strip(units, scale);
    return value.scale || value.units > 2147483647n || value.units < -2147483648n ? null : Number(value.units);
}
const plain = value => strip(value.units, value.scale);
const down = value => floorDivide(value, ONE).quotient;
const negate = value => new Decimal(-value.units, value.scale);

function bounded(length) {
    if (length > MAXIMUM_TEXT) throw new RangeError('Calculated text is too long');
}
function joined(separator, values) {
    bounded(values.reduce((sum, value) => sum + value.length, separator.length * values.length));
    return values.join(separator);
}
const pieces = (text, separator) => text.split(separator).map(piece => piece || null);
function slice(text, from, to) {
    const characters = Array.from(text);
    const [start, end] = [index(from), to ? index(to) : characters.length];
    if (start === null || end === null) return null;
    return characters.slice(Math.max(0, start), Math.max(0, end)).join('');
}
function replaced(text, find, by) {
    if (!find) return text;
    bounded(text.length + (text.split(find).length - 1) * (by.length - find.length));
    return text.replaceAll(find, () => by);
}
function moved(date, amount, move) {
    const distance = index(amount);
    return distance === null ? null : move(distance);
}

const TABLE = new Map();
/**
 * Adds one operator. Signature: T is any one plain type, O one that has an order (text, decimal, date), [] a list,
 * + one or more values and lists of that type in any mix, ? an optional parameter; digits, size, character, order, unit,
 * pattern and language are literals. An operator without a body is implemented in the compiler below.
 * open: the body wants to see missing arguments, otherwise one of them makes the result missing. In a strict frame, which tells
 * whether a condition can be decided, only the operators that ask for presence see them: a comparison is missing there and not false.
 */
function define(name, signature, body, open = false) {
    const [parameters, result] = signature.split(' -> ');
    TABLE.set(name, {signature, result, body, open, isOfPresence: name === 'answered' || name === 'missing', parameters: parameters.split(', ').map(source => ({
        type: source.replace(/[+?]|\[\]/g, ''), list: source.endsWith('[]'), many: source.endsWith('+'), optional: source.endsWith('?')
    }))});
}
/** False when a side is missing. */
const test = (name, signature, body) => define(name, signature, (a, b) => present(a) && present(b) && body(a, b), true);
/** Leaves missing entries out, and is missing when none is left. */
const some = (name, signature, body) => define(name, signature, list => {
    const values = list.filter(present);
    return values.length ? body(values) : null;
});
/** Missing as soon as one entry is missing. */
const complete = (name, body) => define(name, 'decimal+ -> decimal', list => list.every(present) ? body(list) : null);

define('and', 'boolean+ -> boolean');
define('or', 'boolean+ -> boolean');
define('if', 'boolean, T, T -> T');
define('in', 'T, T[] -> boolean');
define('map', 'T, table -> T');
define('bands', 'decimal, table -> T');
define('cases', 'table -> T');
define('rows', 'group -> rows');
define('countRows', 'rows, boolean? -> decimal');
define('where', 'rows, boolean -> rows');
define('each', 'rows, T -> T[]');

define('not', 'boolean -> boolean', value => value !== true, true);
define('answered', 'any -> boolean', isAnswer, true);
define('missing', 'any -> boolean', value => !isAnswer(value), true);
define('anyAnswered', 'any+ -> boolean', list => list.some(isAnswer));
define('allAnswered', 'any+ -> boolean', list => list.every(isAnswer));

test('eq', 'T, T -> boolean', equal);
test('ne', 'T, T -> boolean', (a, b) => !equal(a, b));
test('contains', 'text, text -> boolean', (a, b) => a.includes(b));
test('startsWith', 'text, text -> boolean', (a, b) => a.startsWith(b));
test('consistsOf', 'text, text -> boolean', (a, b) => [...a].every(character => b.includes(character)));
define('lt', 'O, O -> boolean', (a, b) => compare(a, b) < 0);
define('le', 'O, O -> boolean', (a, b) => compare(a, b) <= 0);
define('gt', 'O, O -> boolean', (a, b) => compare(a, b) > 0);
define('ge', 'O, O -> boolean', (a, b) => compare(a, b) >= 0);

for (const name of ['add', 'sumOf']) complete(name, list => limit(...total(list)));
complete('mul', list => limit(list.reduce((product, value) => product * value.units, 1n), list.reduce((sum, value) => sum + value.scale, 0)));
define('sub', 'decimal, decimal -> decimal', (a, b) => limit(...total([a, negate(b)])));
define('div', 'decimal, decimal -> decimal', (a, b) => divide(a.units, a.scale, b));
define('idiv', 'decimal, decimal -> decimal', (a, b) => floorDivide(a, b)?.quotient ?? null);
define('mod', 'decimal, decimal -> decimal', (a, b) => floorDivide(a, b)?.rest ?? null);
define('pow', 'decimal, decimal -> decimal', raise);
define('min2', 'decimal, decimal -> decimal', (a, b) => compareDecimals(b, a) < 0 ? b : a);
define('max2', 'decimal, decimal -> decimal', (a, b) => compareDecimals(b, a) > 0 ? b : a);
define('neg', 'decimal -> decimal', value => plain(negate(value)));
define('abs', 'decimal -> decimal', value => strip(magnitude(value.units), value.scale));
define('floor', 'decimal -> decimal', down);
define('ceil', 'decimal -> decimal', value => {
    const floored = down(negate(value));
    return floored === null ? null : negate(floored);
});
define('round', 'decimal, digits -> decimal', (value, digits) => {
    const rounded = halfUp(value, digits);
    return magnitude(rounded) >= power10(30 + digits) ? null : strip(rounded, digits);
});

some('sum', 'decimal+ -> decimal', values => limit(...total(values)));
some('mean', 'decimal+ -> decimal', values => divide(...total(values), whole(values.length)));
some('min', 'O+ -> O', values => values.reduce((a, b) => compare(b, a) < 0 ? b : a));
some('max', 'O+ -> O', values => values.reduce((a, b) => compare(b, a) > 0 ? b : a));
some('first', 'T+ -> T', values => values[0]);
define('count', 'any+ -> decimal', list => whole(list.filter(value => isAnswer(value) && value !== false).length));
define('at', 'T[], decimal -> T', (list, position) => list[index(position) ?? -1] ?? null);

some('concat', 'text+ -> text', values => joined('', values));
define('join', 'text, text+ -> text', (separator, list) => joined(separator, list.filter(present)));
define('split', 'text, text -> text[]', (text, separator) => separator ? pieces(text, separator) : null);
define('lines', 'text -> text[]', text => pieces(text, /\r\n|\r|\n/));
define('trim', 'text -> text', text => text.trim());
define('upper', 'text -> text', text => text.toUpperCase());
define('lower', 'text -> text', text => text.toLowerCase());
define('slice', 'text, decimal, decimal? -> text', slice);
// The compiler of the server tells the two apart: a slice shortens, a part is meant.
define('part', 'text, decimal, decimal? -> text', slice);
define('padLeft', 'text, size, character -> text', (text, size, character) => character.repeat(Math.max(0, size - Array.from(text).length)) + text);
define('length', 'text -> decimal', text => whole(Array.from(text).length));
define('replace', 'text, text, text -> text', replaced);
define('text', 'any -> text', formatValue);
define('number', 'text -> decimal', parseDecimal);
define('leadingNumber', 'text -> decimal', text => {
    const match = LEADING.exec(text.trim())?.[0];
    return match && match.length <= 255 ? written(match) : null;
});

define('fixed', 'decimal, digits -> text', (value, digits) => new Decimal(halfUp(value, digits), digits).toString());
define('format', 'date, pattern, language? -> text', (date, pattern, language, frame) => formatDate(date, pattern, language ?? frame.context.locale));
define('date', 'decimal, decimal, decimal -> date', (...parts) => {
    const [year, month, day] = parts.slice(0, 3).map(index);
    return Day.of(year, month, day);
});
define('toDate', 'text, order -> date', parseDate);
define('year', 'date -> decimal', date => whole(date.year));
define('month', 'date -> decimal', date => whole(date.month));
define('day', 'date -> decimal', date => whole(date.day));
define('addDays', 'date, decimal -> date', (date, days) => moved(date, days, n => fromEpochDay(epochDay(date) + n)));
define('addMonths', 'date, decimal -> date', (date, months) => moved(date, months, n => addMonths(date, n)));
define('addYears', 'date, decimal -> date', (date, years) => moved(date, years, n => addMonths(date, 12 * n)));
define('days', 'date, date -> decimal', (from, to) => whole(epochDay(to) - epochDay(from)));
define('age', 'date, date, unit -> decimal', age);
define('minutes', 'text -> decimal', time => {
    const value = minutes(time);
    return value === null ? null : whole(value);
});
define('elapsed', 'date, text, date, text -> decimal', (from, start, to, end, frame) => elapsed(from, start, to, end, frame.context.zone));

/** Operator names and signatures, for documentation and for the comparison with the server. */
export const operators = () => Object.fromEntries([...TABLE].map(([name, {signature}]) => [name, signature]));

// ---- compiler

const MISSING = 'null';
const RECORD = {
    isNew: 'boolean', isReadOnly: 'boolean', isLatest: 'boolean', created: 'date', edited: 'date',
    author: 'text', id: 'text', origin: 'text', page: 'text'
};
// What a database keeps in a date column that has to have a value.
const NOTHING_RECORDED = /^0000-00-00( 00:00:00(\.0+)?)?$/;
const COMPARISONS = new Set(['eq', 'ne', 'lt', 'le', 'gt', 'ge']);
const NAMED = {item: 'item', column: 'column', stored: 'item', fact: 'fact', derived: 'derived', parameter: 'parameter'};
const escape = name => name.replaceAll('~', '~0').replaceAll('/', '~1');
const isObject = value => typeof value === 'object' && value !== null && !Array.isArray(value);
const isList = type => type?.endsWith('[]') ?? false;
const describe = type => isList(type) ? 'a list of ' + type.slice(0, -2) : type;

function number(value, pointer) {
    const [mantissa, exponent = '0'] = String(value).split('e');
    const {units, scale} = written(mantissa);
    const places = scale - Number(exponent);
    const result = places < 0 ? new Decimal(units * power10(-places)) : strip(units, places);
    // A JSON number is a binary64 here, which keeps 15 digits.
    if (digitsOf(result.units) > 15 || result.scale > 15) throw new ExpressionError(pointer, 'A number can have 15 digits');
    return result;
}

const literals = {
    digits: (value, pointer) => size(value, 0, 20, pointer),
    size: (value, pointer) => size(value, 1, 1000, pointer),
    character: (value, pointer) => check(typeof value === 'string' && Array.from(value).length === 1, value, pointer, 'One character is expected'),
    order: (value, pointer) => check(ORDERS.includes(value), value, pointer, 'One of ' + ORDERS.join(', ') + ' is expected'),
    unit: (value, pointer) => check(UNITS.includes(value), value, pointer, 'One of ' + UNITS.join(', ') + ' is expected'),
    pattern: (value, pointer) => check(typeof value === 'string' && PATTERN.test(value), value, pointer,
        'A date pattern of yyyy yy MM M MMM MMMM dd d and separators is expected'),
    language: (value, pointer) => check(Object.hasOwn(MONTHS, value), value, pointer, 'One of ' + Object.keys(MONTHS).join(', ') + ' is expected')
};
function check(valid, value, pointer, message) {
    if (!valid) throw new ExpressionError(pointer, message);
    return value;
}
const size = (value, least, most, pointer) => check(Number.isInteger(value) && value >= least && value <= most, value, pointer,
    'A whole number from ' + least + ' to ' + most + ' is expected');

function spend(frame) {
    if (--frame.work.left < 0) throw new RangeError('Expression work limit exceeded');
}

/** An empty text of the chart or of a record is missing. */
function read(frame, value) {
    spend(frame);
    if (Array.isArray(value)) return value.map(entry => entry === '' || entry === undefined ? null : entry);
    return value === '' || value === undefined ? null : value;
}

/** Values of all arguments, with the entries of a list in its place. */
function valuesOf(runs, frame) {
    const values = [];
    for (const run of runs) {
        const value = run(frame);
        if (Array.isArray(value)) values.push(...value);
        else values.push(value);
    }
    return values;
}

/** The parts of a release: three whole numbers without leading zeros, or null. */
const partsOf = release => /^(0|[1-9][0-9]*)[.](0|[1-9][0-9]*)[.](0|[1-9][0-9]*)$/.exec(release)?.slice(1) ?? null;

/** The first part that differs decides, so that 1.10.0 follows 1.9.12. Of two parts without leading zeros the longer one is greater. */
function isBefore(parts, than) {
    const at = parts.findIndex((part, i) => part !== than[i]);
    return at >= 0 && (parts[at].length === than[at].length ? parts[at] < than[at] : parts[at].length < than[at].length);
}

/** Finds the one type that several arguments share. An unknown type (no scope given) fits everywhere. */
class Unifier {
    type = MISSING;

    add(next, pointer) {
        if (this.type === MISSING || this.type === undefined) this.type = next === MISSING ? this.type : next;
        else check(next === undefined || next === MISSING || next === this.type, null, pointer,
            describe(this.type) + ' is expected, found ' + describe(next));
    }
}

/**
 * State of one compilation. Every method returns {type, run} or, for rows, {type, run, fields, group}: fields gives the
 * type of a field, group the scope inside a repeating group. Without a scope the type of a reference is undefined.
 */
class Compilation {
    references = new Map();
    /** What the part that is being compiled needs, see {@link needs}. */
    needs = [];
    parts = 0;

    refer(kind, name, field = null) {
        const key = JSON.stringify([kind, name, field]);
        if (!this.references.has(key)) this.references.set(key, Object.freeze({kind, name, field}));
        this.needs.push(this.references.get(key));
    }

    count(pointer) {
        if (++this.parts > MAXIMUM_PARTS) throw new ExpressionError(pointer, 'An expression can have ' + MAXIMUM_PARTS + ' parts');
    }

    expression(source, site, pointer, depth) {
        this.count(pointer);
        if (!isObject(source)) return this.literal(source, pointer);
        check(depth < MAXIMUM_DEPTH, null, pointer, 'An expression can be ' + MAXIMUM_DEPTH + ' operators deep');
        const names = Object.keys(source).filter(name => name !== 'field' && name !== 'release');
        check(names.length === 1, null, pointer, 'An expression has exactly one operator');
        const [name] = names;
        const at = pointer + '/' + escape(name);
        const field = Object.hasOwn(source, 'field') ? source.field : null;
        check(field === null ? !Object.hasOwn(source, 'field') : typeof field === 'string' && ['result', 'var'].includes(name),
            null, pointer + '/field', 'Only result and var have a field, which is a name');
        if (name === 'record' && source.record === 'savedBefore') return this.savedBefore(source.release, site, pointer + '/release');
        check(!Object.hasOwn(source, 'release'), null, pointer + '/release', 'Only the record value savedBefore has a release');
        return this.reference(name, source[name], field, site, at) ?? this.operator(name, source[name], site, at, depth + 1);
    }

    literal(value, pointer) {
        if (value === null || value === undefined) return {type: MISSING, run: () => null};
        if (typeof value === 'string') return {type: 'text', run: () => value};
        if (typeof value === 'boolean') return {type: 'boolean', run: () => value};
        check(typeof value === 'number', null, pointer, 'A literal or an operator is expected');
        const decimal = number(value, pointer);
        return {type: 'decimal', run: () => decimal};
    }

    // ---- references

    reference(name, value, field, site, at) {
        const scope = site.scope;
        if (Object.hasOwn(NAMED, name)) {
            return this.named(name, value, null, site, at, key => scope?.[NAMED[name]](key), (context, key) => context[name](key));
        }
        switch (name) {
            case 'written':
                return this.named(name, value, null, site, at, key => !scope || scope.item(key) && !scope.column(key) ? 'text' : null,
                    (context, key) => NOTHING_RECORDED.test(context.written(key)) ? null : context.written(key));
            case 'record':
                return this.named(name, value, null, site, at, key => Object.hasOwn(RECORD, key) ? RECORD[key] : null, (context, key) => context.record(key));
            case 'result':
                return {...this.named(name, value, field, site, at, key => scope?.result(key, field), (context, key) => context.result(key, field)),
                    fields: output => scope?.result(value, output)};
            case 'var':
                return this.variable(value, field, site, at);
            case 'submission':
                check(value === true, null, at, 'submission is written as true');
                this.refer(name, name);
                return {type: 'text', run: frame => read(frame, frame.context.submission())};
            case 'items':
                return this.items(value, site, at);
            default:
                return null;
        }
    }

    /** True for a saved record whose first revision was saved by the earlier program or by a release before this one. */
    savedBefore(value, site, at) {
        const release = typeof value === 'string' ? partsOf(value) : null;
        check(release, null, at, 'savedBefore needs a release, such as 1.2.0');
        const own = partsOf(site.scope?.release?.() ?? '');
        check(!own || !isBefore(own, release), null, at, 'is higher than the release of the package');
        this.refer('record', 'savedBefore');
        return {type: 'boolean', run: frame => {
            spend(frame);
            const first = frame.context.record('firstRelease');
            if (first === '') return true;
            const parts = partsOf(first ?? '');
            return parts && isBefore(parts, release);
        }};
    }

    named(kind, name, field, site, at, typeOf, source) {
        check(typeof name === 'string', null, at, 'A name is expected');
        const type = typeOf(name) ?? undefined;
        check(type !== undefined || (!site.scope && kind !== 'record'), null, at, 'Unknown ' + kind + ' "' + name + (field ? '.' + field : '') + '"');
        const ofEveryRow = site.overGroup && (site.scope ? site.scope.column(name) : kind === 'item');
        check(!ofEveryRow || kind !== 'stored', null, at, 'An answer of a row cannot be read as it was stored while the rows of its group are gone through');
        this.refer(ofEveryRow && kind === 'item' ? 'column' : kind, name, field);
        return {type, run: frame => read(frame, source(frame.context, name))};
    }

    variable(name, field, site, at) {
        if (site.row && field !== null && name === 'row') {
            const type = site.row.fields?.(field) ?? undefined;
            check(type !== undefined || !site.scope, null, at, 'The row has no field "' + field + '"');
            if (site.row.group !== undefined) this.refer('column', field);
            return {type, run: frame => read(frame, frame.row[field])};
        }
        return {...this.named('var', name, field, site, at, key => site.scope?.variable(key, field),
            (context, key) => field === null ? context.variable(key) : context.variable(key)?.[field]),
        fields: output => site.scope?.variable(name, output)};
    }

    items(names, site, at) {
        check(Array.isArray(names) && names.length, null, at, 'A list of names is expected');
        const types = new Unifier();
        const runs = names.map((name, i) => {
            const pointer = at + '/' + i;
            this.count(pointer);
            const item = this.named('item', name, null, site, pointer, key => site.scope?.item(key), (context, key) => context.item(key));
            check(!isList(item.type) && item.type !== 'rows', null, pointer, 'A single answer is expected');
            types.add(item.type, pointer);
            return item.run;
        });
        return {type: types.type && types.type !== MISSING ? types.type + '[]' : undefined, run: frame => valuesOf(runs, frame)};
    }

    // ---- operators

    operator(name, value, site, at, depth) {
        const operator = TABLE.get(name);
        check(operator, null, at, 'Unknown operator "' + name + '"');
        const sources = Array.isArray(value) ? value.map((source, i) => ({source, pointer: at + '/' + i})) : [{source: value, pointer: at}];
        switch (name) {
            case 'rows':
                this.amount(name, sources, 1, 1, at);
                return this.rows(sources[0], site, depth);
            case 'where': case 'each': case 'countRows': return this.loop(name, sources, site, at, depth);
            case 'in': case 'map': case 'bands': case 'cases': return this[name](sources, site, at, depth);
            default: return this.call(name, operator, sources, site, at, depth);
        }
    }

    amount(name, sources, least, most, at) {
        check(sources.length >= least && sources.length <= most, null, at, name + ' takes ' + (least === most ? least : least + ' to ' + most)
            + (most === 1 ? ' argument' : ' arguments') + ', found ' + sources.length);
    }

    call(name, operator, sources, site, at, depth) {
        const {parameters, result} = operator;
        const last = parameters.at(-1);
        this.amount(name, sources, parameters.length - (last.optional ? 1 : 0), last.many ? MAXIMUM_ARGUMENTS : parameters.length, at);
        const generic = new Unifier();
        const argument = (source, i) => this.argument(name, parameters[Math.min(i, parameters.length - 1)], source, generic, site, depth);
        const runs = CONTENT_WITH_ONE.has(name) || name === 'if' ? this.oneOf(name, sources, argument, site) : sources.map(argument);
        const type = {T: generic.type, O: generic.type, 'T[]': generic.type && generic.type + '[]'};
        return {type: Object.hasOwn(type, result) ? type[result] : result, run: this.body(name, operator, runs)};
    }

    /**
     * Every argument is an alternative, and so is every answer of a list of answers. The condition of if is none: a value can be
     * recorded in a result whatever the condition finds.
     */
    oneOf(name, sources, argument, site) {
        const around = this.needs;
        const some = [];
        const runs = sources.map((source, i) => {
            this.needs = [];
            const run = argument(source, i);
            if (name === 'if' && i === 0) return run;
            if (isObject(source.source) && Object.hasOwn(source.source, 'items')) this.needs.forEach((need, at) => some.push({needs: [need], run: alone(frame => run(frame)[at], site)}));
            else some.push({needs: this.needs, run: alone(run, site)});
            return run;
        });
        this.needs = around;
        const choice = name === 'if' ? {choice: alone(choiceOf(runs.slice(0, 1)), site)} : {};
        around.push({some, taken: {first: 'first', if: 'chosen'}[name] ?? 'all', ...choice});
        return runs;
    }

    body(name, operator, runs) {
        switch (name) {
            case 'and': return decide(runs, false);
            case 'or': return decide(runs, true);
            case 'if': return frame => {
                spend(frame);
                if (frame.isStrict && !canBeDecided(runs.slice(0, 1), frame)) return null;
                return runs[1 + choose(runs.slice(0, 1), frame)](frame);
            };
            default: return apply(operator, runs);
        }
    }

    argument(name, parameter, {source, pointer}, generic, site, depth) {
        if (Object.hasOwn(literals, parameter.type)) {
            this.count(pointer);
            const value = literals[parameter.type](source, pointer);
            return () => value;
        }
        const {type, run} = this.expression(source, site, pointer, depth);
        if (type === undefined) {
            generic.add(type, pointer);
            return run;
        }
        const list = isList(type);
        check(type !== 'rows' && (list ? parameter.list || parameter.many : !parameter.list || type === MISSING), null, pointer,
            name + ': ' + (parameter.list ? 'a list' : 'a single value') + ' is expected, found ' + describe(type));
        const single = list ? type.slice(0, -2) : type;
        if (parameter.type === 'T' || parameter.type === 'O') {
            check(type !== MISSING || !COMPARISONS.has(name), null, pointer, name + ' cannot compare with null, use missing');
            check(parameter.type === 'T' || single !== 'boolean', null, pointer, name + ': yes and no have no order');
            generic.add(single, pointer);
        } else if (parameter.type !== 'any') {
            this.require({type: single}, parameter.type, pointer, name);
        }
        return run;
    }

    // ---- selection

    in(sources, site, at, depth) {
        this.amount('in', sources, 2, 2, at);
        const generic = new Unifier();
        const value = this.plain('in', sources[0], site, depth);
        generic.add(value.type, sources[0].pointer);
        const {source, pointer} = sources[1];
        let list;
        if (Array.isArray(source)) {
            check(source.length, null, pointer, 'in needs at least one choice');
            const constants = source.map((choice, i) => {
                const place = pointer + '/' + i;
                this.count(place);
                check(present(choice) && typeof choice !== 'object', null, place, 'A choice is a literal');
                const {type, run} = this.literal(choice, place);
                generic.add(type, place);
                return run();
            });
            list = () => constants;
        } else {
            list = this.argument('in', {type: 'T', list: true}, sources[1], generic, site, depth);
        }
        return {type: 'boolean', run: frame => {
            spend(frame);
            const wanted = value.run(frame);
            if (wanted === null && frame.isStrict) return null;
            return wanted !== null && (list(frame)?.some(entry => entry !== null && equal(entry, wanted)) ?? false);
        }};
    }

    map(sources, site, at, depth) {
        this.amount('map', sources, 2, 3, at);
        const key = this.alternative(() => this.plain('map', sources[0], site, depth), site);
        const value = key.made;
        check(value.type !== 'date', null, sources[0].pointer, 'map: a text, a number or a yes/no value is expected');
        const {source, pointer} = sources[1];
        check(isObject(source) && Object.keys(source).length, null, pointer, 'map needs an object with results by code');
        const generic = new Unifier();
        const result = argument => this.alternative(() => ({run: this.outcome('map', argument, generic, site, depth)}), site);
        const codes = Object.keys(source);
        const some = Object.entries(source).map(([code, entry]) => {
            const place = pointer + '/' + escape(code);
            check(canonical(code, value.type), null, place, 'map: the code is not a plain ' + value.type);
            return result({source: entry, pointer: place});
        });
        const other = sources.length > 2 ? some.push(result(sources[2])) - 1 : -1;
        const positions = new Map(codes.map((code, position) => [code, position]));
        return this.find(key, some, code => positions.get(String(code instanceof Decimal ? plain(code) : code)) ?? other, generic, site);
    }

    /** {needs, run} of what compile makes, apart from the needs around it, and the whole as made. */
    alternative(compile, site) {
        const around = this.needs;
        this.needs = [];
        const made = compile();
        const {needs} = this;
        this.needs = around;
        return {needs, run: alone(made.run, site), made};
    }

    /** position gives the place of the result for the value of the key, -1 for none. */
    find(key, results, position, generic, site) {
        const found = frame => {
            const value = key.made.run(frame);
            return value === null ? -1 : position(value);
        };
        const choice = frame => ({position: found(frame), isCertain: key.made.run({...frame, isStrict: true}) !== null});
        this.needs.push({some: [...results, key].map(({needs, run}) => ({needs, run})), taken: 'keyed', choice: alone(choice, site)});
        return {type: generic.type, run: frame => {
            spend(frame);
            return results[found(frame)]?.made.run(frame) ?? null;
        }};
    }

    bands(sources, site, at, depth) {
        this.amount('bands', sources, 2, 3, at);
        const key = this.alternative(() => this.plain('bands', sources[0], site, depth), site);
        const value = key.made;
        this.require(value, 'decimal', sources[0].pointer, 'bands');
        const {source, pointer} = sources[1];
        check(Array.isArray(source) && source.length, null, pointer, 'bands needs a list of pairs');
        const generic = new Unifier();
        const result = argument => this.alternative(() => ({run: this.outcome('bands', argument, generic, site, depth)}), site);
        const minimums = [];
        const results = source.map((pair, i) => {
            const place = pointer + '/' + i;
            check(Array.isArray(pair) && pair.length === 2, null, place, 'bands: a pair is expected');
            this.count(place);
            check(typeof pair[0] === 'number', null, place + '/0', 'The minimum of a band is a number');
            const minimum = number(pair[0], place + '/0');
            check(!i || compareDecimals(minimum, minimums[i - 1]) > 0, null, place + '/0', 'Bands are listed in ascending order');
            minimums.push(minimum);
            return result({source: pair[1], pointer: place + '/1'});
        });
        const below = sources.length > 2 ? results.push(result(sources[2])) - 1 : -1;
        return this.find(key, results, decimal => {
            const band = minimums.findLastIndex(minimum => compareDecimals(decimal, minimum) >= 0);
            return band < 0 ? below : band;
        }, generic, site);
    }

    cases(sources, site, at, depth) {
        this.amount('cases', sources, 1, MAXIMUM_ARGUMENTS, at);
        const generic = new Unifier();
        const conditions = [];
        const around = this.needs;
        const some = [];
        // As for the condition of if, nobody has to record what a condition reads.
        const alternative = argument => {
            this.needs = [];
            const run = this.outcome('cases', argument, generic, site, depth);
            some.push({needs: this.needs, run: alone(run, site)});
            return run;
        };
        const results = sources.map(({source, pointer}, i) => {
            const pair = Array.isArray(source);
            check(pair ? source.length === 2 : i > 0 && i === sources.length - 1, null, pointer, 'A case is a condition and a result');
            if (!pair) return alternative({source, pointer});
            this.needs = [];
            const condition = this.plain('cases', {source: source[0], pointer: pointer + '/0'}, site, depth);
            this.require(condition, 'boolean', pointer + '/0', 'cases');
            conditions.push(condition.run);
            return alternative({source: source[1], pointer: pointer + '/1'});
        });
        this.needs = around;
        around.push({some, taken: 'chosen', choice: alone(choiceOf(conditions), site)});
        return {type: generic.type, run: frame => {
            spend(frame);
            if (frame.isStrict && !canBeDecided(conditions, frame)) return null;
            return (results[choose(conditions, frame)] ?? (() => null))(frame);
        }};
    }

    plain(name, {source, pointer}, site, depth) {
        const typed = this.expression(source, site, pointer, depth);
        check(!isList(typed.type) && typed.type !== 'rows', null, pointer, name + ': a single value is expected, found ' + describe(typed.type));
        return typed;
    }

    outcome(name, source, generic, site, depth) {
        const {type, run} = this.plain(name, source, site, depth);
        generic.add(type, source.pointer);
        return run;
    }

    // ---- rows

    /** Rows are written as the name of a repeating group, or come from an operation, a variable or a filter. */
    rows({source, pointer}, site, depth) {
        if (typeof source === 'string') {
            check(!site.scope || site.scope.isGroup(source), null, pointer, 'Unknown repeating group "' + source + '"');
            this.refer('group', source);
            const group = site.scope?.inside(source) ?? null;
            return {type: 'rows', group, name: source, fields: name => group?.item(name), run: frame => {
                spend(frame);
                return frame.context.rows(source);
            }};
        }
        const typed = this.expression(source, site, pointer, depth);
        check(typed.type === 'rows' || typed.type === undefined, null, pointer, 'Rows are expected, found ' + describe(typed.type));
        return typed;
    }

    loop(name, sources, site, at, depth) {
        this.amount(name, sources, name === 'countRows' ? 1 : 2, 2, at);
        const rows = this.rows(sources[0], site, depth);
        const overGroup = rows.group !== undefined;
        const inside = {scope: overGroup ? rows.group : site.scope, row: rows, overGroup: site.overGroup || overGroup};
        const around = this.needs;
        this.needs = [];
        const body = sources.length > 1 ? this.plain(name, sources[1], inside, depth) : {type: 'boolean', run: () => true};
        const ofBody = this.needs;
        this.needs = around;
        const entries = frame => {
            spend(frame);
            return (rows.run(frame) ?? []).map(row => ({row, frame: {...frame, context: overGroup ? frame.context.at(row) : frame.context, row}}));
        };
        if (name === 'each') {
            check(body.type !== MISSING, null, sources[1].pointer, 'each: a value is expected');
            if (overGroup && rows.select) around.push({group: rows.name, needs: ofBody, select: alone(rows.select, site)});
            else around.push(...ofBody);
            return {type: body.type && body.type + '[]', run: frame => entries(frame).map(entry => body.run(entry.frame))};
        }
        this.require(body, 'boolean', sources.at(-1).pointer, name);
        const chosen = frame => entries(frame).filter(entry => body.run(entry.frame) === true).map(entry => entry.row);
        if (name === 'countRows') return {type: 'decimal', run: frame => whole(chosen(frame).length)};
        // The rows for which the condition holds, and those for which nobody knows it.
        const select = frame => (rows.select?.(frame) ?? entries(frame).map(({row}) => ({row, isChosen: true, isOpen: false}))).map(({row, isChosen, isOpen}) => {
            const holds = at => body.run({...at, context: overGroup ? at.context.at(row) : at.context, row});
            const known = holds({...frame, isStrict: true});
            return {row, isChosen: isChosen && holds(frame) === true, isOpen: known === null || isOpen && known};
        }).filter(({isChosen, isOpen}) => isChosen || isOpen);
        return {...rows, type: 'rows', run: chosen, select};
    }

    require({type}, expected, pointer, name) {
        check(type === expected || type === MISSING || type === undefined, null, pointer,
            name + ': ' + describe(expected) + ' is expected, found ' + describe(type));
    }
}

function canonical(code, type) {
    if (type === 'boolean') return code === 'true' || code === 'false';
    const decimal = type === 'decimal' ? parseDecimal(code) : null;
    return type !== 'decimal' || (decimal !== null && String(plain(decimal)) === code);
}

/** Position of the first condition that holds, or the place behind the last one. */
function choose(conditions, frame) {
    const position = conditions.findIndex(condition => condition(frame) === true);
    return position < 0 ? conditions.length : position;
}

/** Whether every condition that was asked can be decided. One that has no value, or that compares something missing, counts as not true, though nobody knows it. */
const canBeDecided = (conditions, frame) => conditions.slice(0, choose(conditions, frame) + 1).every(condition => condition({...frame, isStrict: true}) !== null);

const choiceOf = conditions => frame => ({position: choose(conditions, frame), isCertain: canBeDecided(conditions, frame)});

/** A part of an expression without the rest. Inside of a loop every row gives another value, so there is no single one. */
const alone = (run, site) => site.row === null ? run : null;

/** and, or: the deciding value wins, otherwise a missing entry makes the result missing. */
function decide(runs, deciding) {
    return frame => {
        spend(frame);
        let result = !deciding;
        for (const run of runs) {
            const value = run(frame);
            for (const entry of Array.isArray(value) ? value : [value]) {
                if (entry === deciding) return deciding;
                if (entry === null) result = null;
            }
        }
        return result;
    };
}

function apply({parameters, open, isOfPresence, body}, runs) {
    const many = parameters.at(-1).many;
    const single = parameters.length - (many ? 1 : 0);
    return frame => {
        spend(frame);
        const values = new Array(parameters.length + 1).fill(null);
        for (let i = 0; i < single && i < runs.length; i++) {
            values[i] = runs[i](frame);
            if (values[i] === null && (!open || frame.isStrict && !isOfPresence)) return null;
        }
        if (many) values[single] = valuesOf(runs.slice(single), frame);
        values[parameters.length] = frame;
        const result = body(...values);
        return result === '' ? null : result;
    };
}

/**
 * Checks an expression and prepares it for evaluation.
 *
 * @param {*} source JSON of the expression
 * @param {object} [options] scope: the types of all names, with the methods item, column, fact, derived, parameter (name),
 *     result, variable (name, field), isGroup and inside (group), each returning a type such as 'text' or 'text[]' or null
 *     for an unknown name. Without it only operators, counts and literals are checked, as the server has checked the rest.
 *     expected: type of the result. pointer: position of the expression, for errors.
 * @returns {{type: string|undefined, references: ReadonlyArray<{kind: string, name: string, field: string|null}>}}
 * @throws {ExpressionError}
 */
export function compile(source, {scope = null, expected, pointer = ''} = {}) {
    const compilation = new Compilation();
    const root = compilation.expression(source, {scope, row: null, overGroup: false}, pointer, 0);
    if (expected) compilation.require(root, expected, pointer, 'The expression');
    return Object.freeze({type: root.type, references: Object.freeze([...compilation.references.values()]), needs: Object.freeze(compilation.needs), run: root.run});
}

/** Value of a compiled expression, null when missing. Throws a RangeError when the work limit is exceeded. */
export const evaluate = (compiled, context) => compiled.run({context, row: null, work: context.work ?? {left: NODES}});

/**
 * What an expression reads, without duplicates. kind is item, written, stored, fact, derived, result, parameter, var, record,
 * submission, group (all rows of a repeating group) or column (one of its questions over all rows).
 */
export const references = compiled => compiled.references;

/**
 * What has to be recorded for a value: a reference for each that an operator reads, and {some, taken, choice} where the operator leaves
 * missing values out or chooses one, as if, cases, map and bands do. The value is made of the first of some that is there, of all that are there, or
 * of the one that a condition has chosen: choice gives {position, isCertain}, without a result there for no result, and isCertain is
 * false when a condition that was asked cannot be decided: it has no value or compares something missing. Each of some is {needs, run}: a list like this one, and its value alone, which can
 * be there although nothing is recorded. Inside of a loop run and choice are null. taken is keyed where a key finds the result in
 * a table: the key is the last of some, and stands behind the value itself when it finds none, or one that reads nothing.
 *
 * What is read in the rows of a repeating group that a condition selects is {group, needs, select}: select gives {row, isChosen, isOpen}
 * for every row that is selected or can be, open when the condition cannot be decided for it, and is null inside of a loop. What a
 * condition reads is not among the needs, and neither are the fields of rows of an operation that the expression goes through itself.
 */
export const needs = compiled => compiled.needs;
