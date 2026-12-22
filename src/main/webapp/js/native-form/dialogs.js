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
import {el, button, freeId} from './dom.js';
import {say} from './messages.js';

let open = 0;
/** While a question is open, timed work waits. */
export const isDialogOpen = () => open > 0;

/**
 * Shows a modal dialog. The browser keeps the focus inside, closes it with Escape and gives the focus back afterwards.
 *
 * @param body nodes or texts
 * @param buttons {label, value, primary, isDeliberate, accept}: accept can refuse to close by returning false, or replace the
 *     value. Enter in a field presses the primary one, unless that is something only the button itself may do
 * @param mayClose asked before the dialog is cancelled, whether with Escape or a button without a value
 * @param at element beside which the dialog opens; absent: in the middle
 * @return value of the button, null when the dialog was cancelled. When something in the dialog fails, it closes and the
 *     caller gets the error: a dialog that stays open and does nothing tells nobody anything.
 */
export function showDialog({title, body = [], buttons, at, wide, mayClose, opened}) {
    return new Promise((resolve, reject) => {
        const id = freeId('nf-dialog-title');
        const dialog = el('dialog', {class: 'nf-dialog' + (wide ? ' nf-wide' : ''), 'aria-labelledby': id});
        let result = null;
        let failure = null;
        let isClosing = false;
        const close = () => {
            isClosing = true;
            dialog.close();
        };
        const attempt = async action => {
            try {
                await action();
            } catch (error) {
                failure = {error};
                close();
            }
        };
        let isAsking = false;
        const cancel = () => attempt(async () => {
            // The key and the browser can both ask for the same thing.
            if (isAsking) return;
            isAsking = true;
            const isAllowed = !mayClose || await mayClose();
            isAsking = false;
            if (isAllowed) close();
        });
        const choose = ({value, accept}) => !accept && value === null ? cancel() : attempt(async () => {
            const accepted = accept ? await accept() : value;
            if (accepted === false && accept) return;
            result = accept && accepted !== undefined && accepted !== true ? accepted : value;
            close();
        });
        const footer = el('div', {class: 'nf-dialog-buttons'}, ...buttons.map(choice =>
            button(choice.label, () => void choose(choice), 'btn btn-sm ' + (choice.primary ? 'btn-primary' : 'btn-secondary'), {autofocus: choice.focus})));
        dialog.append(el('h2', {id, class: 'nf-dialog-title', text: title}),
            el('div', {class: 'nf-dialog-body'}, ...body.map(part => typeof part === 'string' ? el('p', {text: part}) : part)), footer);
        const primary = buttons.find(choice => choice.primary && !choice.isDeliberate);
        dialog.addEventListener('keydown', event => {
            // A key pressed in a dialog is never a shortcut of the form behind it.
            event.stopPropagation();
            // A browser can close a dialog although its "cancel" is refused, but not when the key itself is.
            if (event.key === 'Escape' && mayClose && !event.isComposing) {
                event.preventDefault();
                void cancel();
                return;
            }
            if (event.key !== 'Enter' || event.isComposing || !primary || !event.target.matches('input:not([type=button])')) return;
            event.preventDefault();
            void choose(primary);
        });
        if (mayClose) dialog.addEventListener('cancel', event => {
            // The second time in a row the browser closes it whatever the page says, and that is answered below.
            if (!event.cancelable) return;
            event.preventDefault();
            void cancel();
        });
        dialog.addEventListener('close', () => {
            if (mayClose && !isClosing) {
                // Closed by the browser without a question. Nothing in it is lost yet.
                dialog.showModal();
                void cancel();
                return;
            }
            open--;
            dialog.remove();
            if (failure) reject(failure.error);
            else resolve(result);
        });
        document.body.append(dialog);
        open++;
        dialog.showModal();
        if (at) place(dialog, at);
        void attempt(() => opened?.(dialog, value => { result = value; close(); }));
    });
}

function place(dialog, anchor) {
    const target = anchor.getBoundingClientRect();
    const {width, height} = dialog.getBoundingClientRect();
    const below = target.bottom + height + 4 <= innerHeight;
    dialog.style.setProperty('margin', '0');
    dialog.style.setProperty('left', Math.max(4, Math.min(target.left, innerWidth - width - 4)) + 'px');
    dialog.style.setProperty('top', Math.max(4, below ? target.bottom + 2 : target.top - height - 2) + 'px');
}

/** A list with more ticks than this has buttons for all of them. */
const FEW_TICKS = 3;

/**
 * Two buttons that tick and clear the boxes of a list. A box that a filter has taken off the screen is not ticked, because nobody
 * would see it, but it is cleared: after "None" nothing is chosen. One that cannot be chosen stays as it is.
 *
 * @return null for a short list
 */
export function tickButtons(boxes) {
    const usable = boxes.filter(box => !box.disabled);
    if (usable.length <= FEW_TICKS) return null;
    const set = (some, checked) => {
        for (const box of some) box.checked = checked;
        usable[0].dispatchEvent(new Event('change', {bubbles: true}));
    };
    const classes = 'btn btn-sm btn-outline-secondary';
    return el('div', {class: 'nf-tick-buttons'}, button(say('dialog.all'), () => set(usable.filter(box => !box.closest('[hidden]')), true), classes),
        button(say('dialog.none'), () => set(usable, false), classes));
}

export const inform = (message, title = say('problem.warnings')) =>
    showDialog({title, body: [].concat(message), buttons: [{label: say('dialog.ok'), value: true, primary: true, focus: true}]});

export const confirm = async (message, {title = say('dialog.confirm'), accept = say('dialog.continue'), refuse = say('dialog.cancel')} = {}) =>
    await showDialog({title, body: [].concat(message), buttons: [{label: refuse, value: null, focus: true}, {label: accept, value: true, primary: true}]}) === true;
