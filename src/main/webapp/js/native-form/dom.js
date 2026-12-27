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
/** Creates an element: {class, text, on: {event: listener}, any attribute} and its children. Texts never become markup. */
export function el(tag, {class: classes, text, on, ...attributes} = {}, ...children) {
    const element = document.createElement(tag);
    if (classes) element.className = classes;
    if (text !== undefined) element.textContent = text;
    for (const [name, value] of Object.entries(attributes)) {
        if (value !== undefined && value !== null && value !== false) element.setAttribute(name, value === true ? '' : value);
    }
    for (const [type, listener] of Object.entries(on ?? {})) element.addEventListener(type, listener);
    element.append(...children.filter(child => child !== null && child !== undefined));
    return element;
}

/** Bundled Font Awesome picture without a meaning of its own. */
export function icon(name) {
    if (!/^[a-z][a-z0-9-]{0,40}$/.test(name)) throw new Error('Unknown icon ' + name);
    return el('i', {class: 'nf-own fa-solid fa-' + name, 'aria-hidden': 'true'});
}

export const button = (label, listener, classes = 'btn btn-sm btn-secondary', attributes) =>
    el('button', {type: 'button', class: classes, text: label, on: {click: listener}, ...attributes});

export const listOf = texts => el('ul', {}, ...texts.map(text => el('li', {text})));

/**
 * A circle or a box and its words, for the inside of a label. No line ends between it and the first word, on the screen or on
 * paper: a filled circle at the end of a line would stand beside the word of another answer.
 */
export function withWords(input, text) {
    const first = /^\s*\S*/.exec(text)[0];
    const rest = text.slice(first.length);
    return [el('span', {class: 'nf-together'}, input, ' ' + first), rest || null];
}

const ids = new Map();
/** Id that this page has not used yet: the wanted one, or the same with a number. */
export function freeId(wanted) {
    const count = (ids.get(wanted) ?? 0) + 1;
    ids.set(wanted, count);
    return count === 1 ? wanted : wanted + '--' + count;
}

/** Random identifier of one attempt. crypto.randomUUID() is missing where CARLOS runs without TLS inside a clinic. */
export function uuid() {
    const bytes = crypto.getRandomValues(new Uint8Array(16));
    bytes[6] = bytes[6] & 0x0f | 0x40;
    bytes[8] = bytes[8] & 0x3f | 0x80;
    return Array.from(bytes, byte => byte.toString(16).padStart(2, '0')).join('').replace(/^(.{8})(.{4})(.{4})(.{4})/, '$1-$2-$3-$4-');
}

/** Whether a key press is the one that a package names, such as Alt+T, F4 or Enter. */
export function isKey(event, wanted) {
    const [name, modifier] = wanted.split('+').reverse();
    // With Alt some layouts produce another character, so letters are compared by their key as well.
    const pressed = event.key.length === 1 ? event.key.toUpperCase() : event.key;
    return (pressed === name || name.length === 1 && event.code === 'Key' + name) &&
        event.altKey === (modifier === 'Alt') && event.ctrlKey === (modifier === 'Ctrl') && event.shiftKey === (modifier === 'Shift');
}

export const isTextEntry = target => target instanceof HTMLElement &&
    (target.matches('textarea, input:not([type=checkbox], [type=radio], [type=button])') || target.isContentEditable);

/**
 * Whether a key that is held down would press something again. Between two repetitions a window can open or close, so the next
 * one would press what has the focus by then: the answer to a question that nobody has read, or Save a second time.
 */
export const isHeldPress = ({key, repeat, target}) => repeat && target instanceof HTMLElement &&
    (key === 'Enter' ? !target.matches('textarea') && !target.isContentEditable
        : key === ' ' && !isTextEntry(target) && target.matches('button, input, select, summary, a, [role=button]'));
