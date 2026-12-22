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
import {el, freeId} from './dom.js';
import {Day, formatValue} from './expression.js';
import {say, show} from './messages.js';
import {expression} from './model.js';

const SVG = 'http://www.w3.org/2000/svg';
const DAY = 86400000;

function svg(tag, attributes, ...children) {
    const element = document.createElementNS(SVG, tag);
    for (const [name, value] of Object.entries(attributes)) if (value !== undefined) element.setAttribute(name, value);
    element.append(...children);
    return element;
}

/** Position of a value as a plain number, for drawing only; null when it is missing. */
function number(value) {
    if (value === null || value === undefined) return null;
    if (value instanceof Day) return Date.UTC(value.year, value.month - 1, value.day) / DAY;
    const result = Number(formatValue(value));
    return Number.isFinite(result) ? result : null;
}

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
    return value < min || value > max ? null : axis.from + (value - min) * (axis.to - axis.from) / (max - min);
}

/** Expressions of a plot that can change while the form is open. */
function sources({title, series}) {
    const found = [];
    const add = message => { if (typeof message === 'object' && message !== null) found.push(...'value' in message ? [message.value] : Object.values(message.with ?? {})); };
    add(title);
    for (const {label, points} of series) {
        add(label);
        if (!Array.isArray(points)) found.push(points.from);
        for (const {x, y, label: name} of Array.isArray(points) ? points : [points]) {
            found.push(x, y);
            add(name);
        }
    }
    return found;
}

/** Every point with a value: {series, name, x, y} and its place, which is null when the chart does not cover the point. */
export function pointsOf(view, plot, place) {
    const {model} = view;
    return plot.series.flatMap((series, index) => {
        const {points} = series;
        const places = Array.isArray(points) ? points.map(point => [point, place])
            : (model.value(points.from, place) ?? []).map(row => [points, {...place, variables: {...place.variables, row}}]);
        return places.map(([point, where]) => {
            const [x, y] = [model.value(point.x, where), model.value(point.y, where)];
            const values = [number(x), number(y)];
            const isCovered = !values.includes(null) && !(plot.outside ?? []).some(({area}) => inside(values, area));
            const at = isCovered ? [position(plot.x, values[0]), position(plot.y, values[1])] : [null];
            return {series: index, x, y, name: [view.wording(series.label, where), view.wording(point.label, where)].filter(Boolean).join(', '),
                at: at.includes(null) ? null : at};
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

const words = ({name, x, y}) => (name ? name + ': ' : '') + show(x) + ', ' + show(y);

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
    const figure = el('figure', {class: 'nf-own nf-plot'}, caption, el('div', {class: 'nf-plot-area'}, drawing), outside, list);
    if (background && /\.(png|jpe?g)$/i.test(background.asset)) {
        const picture = el('img', {src: view.asset(background.asset), alt: ''});
        // Without a page of its own an image is as large on paper as it has pixels: one point each.
        const fit = () => { if (picture.naturalWidth) drawing.setAttribute('viewBox', `0 0 ${picture.naturalWidth} ${picture.naturalHeight}`); };
        picture.addEventListener('load', fit);
        fit();
        drawing.before(picture);
    } else {
        const margin = 36;
        const text = (content, attributes) => {
            const label = svg('text', {class: 'nf-plot-text', ...attributes});
            label.textContent = content;
            drawing.append(label);
        };
        drawing.setAttribute('viewBox', [left - margin, top - margin, right - left + 2 * margin, bottom - top + 2 * margin].join(' '));
        drawing.append(svg('rect', {x: left, y: top, width: right - left, height: bottom - top, class: 'nf-plot-frame'}));
        for (const value of [x.min, x.max]) text(String(value), {x: position(x, limit(x, value)), y: bottom + 12, 'text-anchor': 'middle'});
        for (const value of [y.min, y.max]) text(String(value), {x: left - 4, y: position(y, limit(y, value)) + 3, 'text-anchor': 'end'});
        if (x.label) text(view.wording(x.label, place), {x: (left + right) / 2, y: bottom + 26, 'text-anchor': 'middle'});
        if (y.label) text(view.wording(y.label, place), {x: left, y: top - 8});
        figure.classList.add('nf-plot-plain');
    }
    drawing.append(marks);
    const expressions = sources(plot);
    const keys = new Set(expressions.flatMap(source => [...expression(source).keys]));
    view.watch(keys, () => {
        const points = pointsOf(view, plot, place);
        const withValue = points.filter(point => point.y !== null);
        caption.textContent = view.wording(plot.title, place);
        const drawn = series.flatMap(({symbol: kind = 'dot', size = 3, colour = '#000000', join}, index) => {
            const own = points.filter(point => point.series === index);
            // A point that is missing or cannot be drawn interrupts the line: the gap is part of the finding.
            const path = join ? own.map((point, at) => point.at ? (own[at - 1]?.at ? 'L' : 'M') + point.at.join(' ') : '').join('') : '';
            return [...path ? [svg('path', {d: path, fill: 'none', stroke: colour, 'stroke-width': 1.5})] : [], ...own.filter(point => point.at).map(point => {
                const title = svg('title', {});
                title.textContent = words(point);
                return svg('g', {class: 'nf-plot-point'}, title,
                    svg('circle', {cx: point.at[0], cy: point.at[1], r: Math.max(6, size), fill: 'transparent'}), symbol(kind, point.at, size, colour));
            })];
        });
        marks.replaceChildren(...drawn);
        list.replaceChildren(...withValue.filter(point => point.at).map(point => el('li', {text: words(point)})));
        const missing = withValue.filter(point => !point.at);
        const isLacking = expressions.some(source => view.model.lack(source, place));
        outside.textContent = [isLacking ? say('plot.unavailable') : withValue.length ? '' : say('plot.empty'),
            missing.length ? say('plot.outside', {list: missing.map(words).join('; ')}) : ''].filter(Boolean).join(' ');
        outside.hidden = outside.textContent === '';
    }, place.owner);
    return figure;
}
