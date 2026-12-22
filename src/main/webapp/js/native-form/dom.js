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

let count = 0;
/** Id that is not used on this page yet. */
export function freeId(wanted) {
    return document.getElementById(wanted) ? wanted + '-' + ++count : wanted;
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
