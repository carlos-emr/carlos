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
import {el, freeId} from './dom.js';
import {Day, formatValue, isAnswer, needs} from './expression.js';
import {say, show} from './messages.js';
import {expression, rowOf} from './model.js';

const SVG = 'http://www.w3.org/2000/svg';
const DAY = 86400000;

function svg(tag, attributes, ...children) {
    const element = document.createElementNS(SVG, tag);
    for (const [name, value] of Object.entries(attributes)) if (value !== undefined) element.setAttribute(name, value);
    element.append(...children);
    return element;
}

/** Position of a value as a plain number, for drawing only; null when it is missing or has no place on this axis. */
function number(axis, value) {
    if (value === null || value === undefined || value instanceof Day !== (axis.type === 'date')) return null;
    let result;
    if (value instanceof Day) {
        const date = new Date(Date.UTC(2000, 0, 1));
        date.setUTCFullYear(value.year, value.month - 1, value.day);
        result = date.getTime() / DAY;
    } else {
        result = Number(formatValue(value));
    }
    return Number.isFinite(result) ? result : null;
}

/** A place that the definition of the plot names on an axis: a day of a date axis is written as text. */
const limit = (axis, value) => axis.type === 'date' ? Date.parse(value + 'T00:00:00Z') / DAY : value;

/** Whether a point is inside a polygon or on its edge. */
export function inside([x, y], area) {
    let isInside = false;
    for (let i = 0, j = area.length - 1; i < area.length; j = i++) {
        const [[ax, ay], [bx, by]] = [area[i], area[j]];
        const cross = (bx - ax) * (y - ay) - (by - ay) * (x - ax);
        if (Math.abs(cross) < 1e-9 && x >= Math.min(ax, bx) && x <= Math.max(ax, bx) && y >= Math.min(ay, by) && y <= Math.max(ay, by)) return true;
        if (ay > y !== by > y && x < (bx - ax) * (y - ay) / (by - ay) + ax) isInside = !isInside;
    }
    return isInside;
}

/** Place of a number on an axis in points from the top left corner of the background; null outside its range. */
export function position(axis, value) {
    const [min, max] = [limit(axis, axis.min), limit(axis, axis.max)];
    if (value < Math.min(min, max) || value > Math.max(min, max)) return null;
    const place = axis.from + (value - min) * (axis.to - axis.from) / (max - min);
    // A place that nobody can calculate is none. The drawing would leave it out without a word.
    return Number.isFinite(place) ? place : null;
}

/** Expressions of a plot that can change while the form is open. */
function sources({title, x, y, series}) {
    const found = [];
    const add = message => { if (typeof message === 'object' && message !== null) found.push(...'value' in message ? [message.value] : Object.values(message.with ?? {})); };
    add(title);
    add(x?.label);
    add(y?.label);
    for (const {label, points} of series) {
        add(label);
        if (!Array.isArray(points)) found.push(points.from);
        for (const {x, y, when, label: name} of Array.isArray(points) ? points : [points]) {
            found.push(x, y, ...when === undefined ? [] : [when]);
            add(name);
        }
    }
    return found;
}

/** What the results behind a plot say themselves about entries that it does not have: this user may not see them, or a reading has another unit. */
function unshownBehind(model, expressions) {
    const results = [...new Set(expressions.flatMap(source => [...model.operationsOf(source)]))].map(name => model.results.get(name));
    return [...new Set(results.filter(result => result?.message && result.state !== 'failed').map(({message}) => message))];
}

const ANSWERS = new Set(['item', 'written', 'column']);

/**
 * Recorded texts behind a reference to an answer of this form: that of the row, or those of every row for a question of a group
 * that is read from outside. Null for a reference to anything else.
 */
function answersOf(model, {kind, name, field}, {row, variables, only}) {
    const own = kind === 'var' ? rowOf(variables?.[name])?.cells.get(field) : ANSWERS.has(kind) ? model.cell(name, row) : null;
    if (!own && !ANSWERS.has(kind)) return null;
    return (own ? [own] : model.cells(name)).filter(cell => !only || !cell.row || cell.row.group !== only.group || only.rows.has(cell.row)).map(({answer}) => answer.text).filter(isAnswer);
}

/** What is in a need that is no reference itself, otherwise undefined. */
const parts = need => need.some ? need.some.flatMap(each => each.needs) : need.needs;
const readsAnswer = (model, need, place) => parts(need)?.some(one => readsAnswer(model, one, place)) ?? answersOf(model, need, place) !== null;
/** Text of a field of an operation or of its row, empty without one. */
const fieldText = (model, {kind, name, field}, {variables}) => show((kind === 'result' ? model.results.get(name)?.rows[0] : variables?.[name])?.[field]).trim();
/** Facts of the patient and what else every form has say nothing about whether this value is recorded. */
const counts = need => parts(need)?.some(counts) ?? (need.kind === 'derived' || need.field !== null);

/** What stands behind a value, by its number. An operator that needs something missing gives none; nobody recorded a literal or a fact, but its value is given. */
const [MISSING, GIVEN, RECORDED] = [0, 1, 2];

/**
 * Whether what a value needs is recorded, though it may give no value, such as a word in a question for a weight. The answers of
 * this form decide when there are any; otherwise what comes from the chart or from another form does. A derived value counts when
 * it could be calculated, or when what it needs is recorded.
 */
function behind(model, needed, place) {
    const answers = needed.filter(need => readsAnswer(model, need, place));
    const states = (answers.length ? answers : needed.filter(counts)).map(need => {
        if (need.some) return Math.max(MISSING, ...candidates(model, need, place).map(each => behindOne(model, each, place)));
        if (need.needs) return Math.max(...(need.select ? ['isChosen', 'isOpen'].map(wanted => inRows(model, need, place, wanted)) : [place]).map(at => behind(model, need.needs, at)));
        if (need.kind !== 'derived') return (answersOf(model, need, place) ?? [fieldText(model, need, place)]).some(text => text !== '') ? RECORDED : MISSING;
        return (model.derived.get(need.name) ?? null) !== null ? RECORDED : behind(model, needs(expression(model.derivedNodes.get(need.name).value).code), {});
    });
    return states.includes(MISSING) ? MISSING : Math.max(GIVEN, ...states);
}

/** The same place, where only these rows of the group are read. */
const inRows = (model, {group, select}, place, wanted) => ({...place, only: {group, rows: new Set(model.valueOfCode({run: select}, place).filter(entry => entry[wanted]).map(({row}) => rowOf(row)))}});

/** The same for one alternative, whose value can be there although nothing is recorded. */
function behindOne(model, alternative, place) {
    const state = behind(model, alternative.needs, place);
    if (state === RECORDED || !alternative.run) return state;
    return hasValue(model, alternative, place) ? GIVEN : MISSING;
}

const hasValue = (model, alternative, place) => Boolean(alternative?.run) && show(model.valueOfCode(alternative, place)).trim() !== '';

/**
 * Null when nobody can tell which result was chosen: the condition cannot be decided or the key has no value, and what the expression
 * takes then has no value either. A key that is recorded, though it gives no value, is what stands behind it.
 */
function chosen(model, {some, taken: by, choice}, place) {
    const key = by === 'keyed' ? some.at(-1) : null;
    // Something recorded can be behind it, which no literal and no fact is.
    const reads = ({needs: each}) => each.some(need => readsAnswer(model, need, place) || counts(need));
    if (!choice) return key && !some.slice(0, -1).some(reads) ? [key] : null;
    const {position, isCertain} = model.valueOfCode({run: choice}, place);
    const found = key && !(some[position] && reads(some[position])) ? key : some[position];
    if (!isCertain && !hasValue(model, found, place) && !(key && found === key && behindOne(model, key, place) === RECORDED)) return null;
    return found ? [found] : [];
}

const isChoice = need => need.taken === 'chosen' || need.taken === 'keyed';
/** Alternatives that can be behind the value: of the results of a condition or a key only the chosen one. */
const candidates = (model, need, place) => isChoice(need) ? chosen(model, need, place) ?? need.some : need.some;

/** Reads nothing, so that it has no text. */
const UNDECIDED = {kind: 'var', name: '', field: null};
/** Without a recorded text of their own. The texts in the rows of a group have references of theirs. */
const NO_RECORD = new Set(['fact', 'parameter', 'record', 'submission', 'group']);

/** The references behind a value, each with its place: of alternatives those that are recorded and that it is made of. */
const taken = (model, needed, place) => needed.flatMap(need => {
    if (need.needs) {
        const isOpen = !need.select || behind(model, need.needs, inRows(model, need, place, 'isOpen')) === RECORDED;
        return isOpen ? [[UNDECIDED, place]] : taken(model, need.needs, inRows(model, need, place, 'isChosen'));
    }
    if (!need.some) return NO_RECORD.has(need.kind) ? [] : [[need, place]];
    if (isChoice(need) && !chosen(model, need, place)) return [[UNDECIDED, place]];
    const known = candidates(model, need, place).filter(each => behindOne(model, each, place) === RECORDED);
    // A literal or a fact that has the value stands in front of what is recorded after it.
    const first = need.taken === 'first' ? need.some.find(each => hasValue(model, each, place)) ?? known[0] : null;
    return known.filter(each => first === null || each === first).flatMap(each => taken(model, each.needs, place));
});

/** What is recorded behind a coordinate without a value, empty when nothing is. Of more than answers or one field nobody can tell which text is the value. */
function recordedText(model, json, place) {
    const needed = needs(expression(json).code);
    if (behind(model, needed, place) !== RECORDED) return '';
    const once = new Map(taken(model, needed, place).map(read => [JSON.stringify([read[0], [...read[1].only?.rows ?? []].map(({key}) => key)]), read]));
    const reads = [...once.values()];
    const answers = reads.map(([read, at]) => answersOf(model, read, at));
    if (!answers.includes(null)) return answers.flat().join(', ') || say('plot.unusable');
    return reads.length === 1 && reads[0][0].field !== null ? fieldText(model, reads[0][0], place) : say('plot.unusable');
}

/**
 * Every point of a plot: {series, at, words}, both null when it has no value. Without a place the chart does not cover it,
 * and the words are all that is left of it. A point whose condition is false belongs to another chart and is no point here;
 * one whose condition cannot be decided because of a recorded unusable input is never drawn and is named instead.
 */
export function pointsOf(view, plot, place) {
    const {model} = view;
    const areas = (plot.outside ?? []).map(({area}) => area.map(([x, y]) => [limit(plot.x, x), limit(plot.y, y)]));
    return plot.series.flatMap((series, index) => {
        const {points} = series;
        const places = Array.isArray(points) ? points.map(point => [point, place])
            : (model.value(points.from, place) ?? []).map(row => [points, {...place, row: rowOf(row) ?? place.row, variables: {...place.variables, row}}]);
        return places.flatMap(([point, where]) => {
            let undecidedWhen = false;
            if (point.when !== undefined) {
                if (model.lack(point.when, where)) return [];
                const condition = model.value(point.when, where);
                if (condition === false) return [];
                if (condition !== true) {
                    if (!recordedText(model, point.when, where)) return [];
                    undecidedWhen = true;
                }
            }
            const isLacking = [point.x, point.y].some(source => model.lack(source, where));
            const y = model.value(point.y, where);
            if (y === null && !recordedText(model, point.y, where)) return [{series: index, isLacking, at: null, words: null}];
            const values = [number(plot.x, model.value(point.x, where)), number(plot.y, y)];
            const isCovered = !undecidedWhen && !values.includes(null) && !areas.some(area => inside(values, area));
            const at = isCovered ? [position(plot.x, values[0]), position(plot.y, values[1])] : [null];
            const name = [series.label, point.label].map(label => view.wording(label, where)).filter(Boolean).join(', ');
            const [across, up] = ['x', 'y'].map(axis => [view.wording(plot[axis].label, where),
                view.textAt(point[axis], where) || recordedText(model, point[axis], where) || say('answer.none')].filter(Boolean).join(' '));
            return [{series: index, isLacking, at: at.includes(null) ? null : at, words: (name ? name + ': ' : '') + across + ', ' + up}];
        });
    });
}

function symbol(kind, [x, y], size, colour) {
    const r = size / 2;
    const width = Math.max(0.6, size / 6);
    const line = d => svg('path', {d, stroke: colour, 'stroke-width': width, fill: 'none'});
    switch (kind) {
        case 'dot': return svg('circle', {cx: x, cy: y, r, fill: colour});
        case 'circle': return svg('circle', {cx: x, cy: y, r, fill: 'none', stroke: colour, 'stroke-width': width});
        case 'square': return svg('rect', {x: x - r, y: y - r, width: size, height: size, fill: colour});
        case 'plus': return line(`M${x - r} ${y}H${x + r}M${x} ${y - r}V${y + r}`);
        case 'cross': return line(`M${x - r} ${y - r}L${x + r} ${y + r}M${x - r} ${y + r}L${x + r} ${y - r}`);
        default: throw new Error('Unknown symbol ' + kind);
    }
}

/**
 * Screen view of a plot of the reports file. The picture is a drawing; the same points are listed as text for everyone who
 * cannot see it. A point that the chart does not cover is named under it and never drawn at a wrong place.
 */
export function drawPlot(view, plot, place) {
    const {background, x, y, series} = plot;
    const [[left, right], [top, bottom]] = [x, y].map(axis => [Math.min(axis.from, axis.to), Math.max(axis.from, axis.to)]);
    const caption = el('figcaption', {id: freeId('nf-plot')});
    const drawing = svg('svg', {class: 'nf-plot-drawing', role: 'img', 'aria-labelledby': caption.id});
    const marks = svg('g', {});
    const list = el('ul', {class: 'visually-hidden'});
    const outside = el('p', {class: 'nf-plot-outside', role: 'status'});
    const area = el('div', {class: 'nf-plot-area'}, drawing);
    const figure = el('figure', {class: 'nf-own nf-plot'}, caption, area, outside, list);
    let xLabel = null;
    let yLabel = null;
    if (background && /\.(png|jpe?g)$/i.test(background.asset)) {
        const picture = el('img', {src: view.asset(background.asset), alt: ''});
        // Points without the curves behind them say nothing, or something wrong. Their values can be read all the same.
        drawing.toggleAttribute('hidden', true);
        picture.addEventListener('load', () => {
            // Without a page of its own an image is as large on paper as it has pixels: one point each.
            drawing.setAttribute('viewBox', `0 0 ${picture.naturalWidth} ${picture.naturalHeight}`);
            drawing.toggleAttribute('hidden', false);
        });
        view.needPicture(picture, view.wording(plot.title, place), place.owner, {area, tell: isMissing => list.classList.toggle('visually-hidden', !isMissing)});
        drawing.before(picture);
    } else {
        const margin = 36;
        const text = (content, attributes) => {
            const label = svg('text', {class: 'nf-plot-text', ...attributes});
            label.textContent = content;
            drawing.append(label);
            return label;
        };
        drawing.setAttribute('viewBox', [left - margin, top - margin, right - left + 2 * margin, bottom - top + 2 * margin].join(' '));
        drawing.append(svg('rect', {x: left, y: top, width: right - left, height: bottom - top, class: 'nf-plot-frame'}));
        for (const value of [x.min, x.max]) text(String(value), {x: position(x, limit(x, value)), y: bottom + 12, 'text-anchor': 'middle'});
        for (const value of [y.min, y.max]) text(String(value), {x: left - 4, y: position(y, limit(y, value)) + 3, 'text-anchor': 'end'});
        if (x.label) xLabel = text('', {x: (left + right) / 2, y: bottom + 26, 'text-anchor': 'middle'});
        if (y.label) yLabel = text('', {x: left, y: top - 8});
        figure.classList.add('nf-plot-plain');
    }
    drawing.append(marks);
    const expressions = sources(plot);
    let isEnded = false;
    place.owner.add(() => { isEnded = true; });
    const redraw = () => {
        if (isEnded) return;
        const points = pointsOf(view, plot, place);
        const withValue = points.filter(point => point.words !== null);
        caption.textContent = view.wording(plot.title, place);
        if (xLabel) xLabel.textContent = view.wording(x.label, place);
        if (yLabel) yLabel.textContent = view.wording(y.label, place);
        const drawn = series.flatMap(({symbol: kind = 'dot', size = 3, colour = '#000000', join}, index) => {
            const own = points.filter(point => point.series === index);
            // A point that is missing or cannot be drawn interrupts the line: the gap is part of the finding.
            const path = join ? own.map((point, at) => point.at ? (own[at - 1]?.at ? 'L' : 'M') + point.at.join(' ') : '').join('') : '';
            return [...path ? [svg('path', {d: path, fill: 'none', stroke: colour, 'stroke-width': 1.5})] : [], ...own.filter(point => point.at).map(point => {
                const title = svg('title', {});
                title.textContent = point.words;
                return svg('g', {class: 'nf-plot-point'}, title,
                    svg('circle', {cx: point.at[0], cy: point.at[1], r: Math.max(6, size), fill: 'transparent'}), symbol(kind, point.at, size, colour));
            })];
        });
        marks.replaceChildren(...drawn);
        list.replaceChildren(...withValue.filter(point => point.at).map(point => el('li', {text: point.words})));
        const missing = withValue.filter(point => !point.at);
        const isLacking = points.some(point => point.isLacking) || expressions.some(source => view.model.lack(source, place));
        outside.textContent = [isLacking ? say('plot.unavailable') : withValue.length ? '' : say('plot.empty'),
            ...unshownBehind(view.model, expressions), missing.length ? say('plot.outside', {list: missing.map(point => point.words).join('; ')}) : ''].filter(Boolean).join(' ');
        outside.hidden = outside.textContent === '';
    };
    view.watch(view.model.keysOf(expressions, {includeGroupCells: true, includeWritten: true}), () => {
        if (view.isPressing) view.afterPress(redraw);
        else redraw();
    }, place.owner);
    return figure;
}
