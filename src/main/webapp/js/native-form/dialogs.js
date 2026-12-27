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
import {el, button, freeId} from './dom.js';
import {say} from './messages.js';

let open = 0;
/** While a question is open, timed work waits. */
export const isDialogOpen = () => open > 0;

/**
 * Shows a modal dialog. The browser keeps the focus inside, closes it with Escape and gives the focus back afterwards.
 *
 * A question gets the focus itself, never one of its answers: whoever presses the key once more that opened it has not read it
 * yet. Tab leads to the answers. A message with one button has nothing to decide, so the button keeps the focus.
 *
 * @param body nodes or texts
 * @param buttons {label, value, primary, isDeliberate, accept}: accept can refuse to close by returning false, or replace the
 *     value. Enter in a field presses the primary one, unless that is something only the button itself may do, or nobody has done
 *     anything in the dialog yet
 * @param mayClose asked before the dialog is cancelled, whether with Escape or a button without a value
 * @param at element beside which the dialog opens; absent: in the middle
 * @param opened receives the dialog and a function that closes it with a value; can put the focus into a field that is to be filled
 * @return value of the button, null when the dialog was cancelled. When something in the dialog fails, it closes and the
 *     caller gets the error: a dialog that stays open and does nothing tells nobody anything.
 */
export function showDialog({title, body = [], buttons, at, wide, classes = [], mayClose, opened}) {
    return new Promise((resolve, reject) => {
        const id = freeId('nf-dialog-title');
        const heading = el('h2', {id, class: 'nf-dialog-title', text: title, tabindex: '-1'});
        const content = el('div', {class: 'nf-dialog-body', id: id + '-text'}, ...body.map(part => typeof part === 'string' ? el('p', {text: part}) : part));
        // Words are read with the title. What is to be filled in is read when it is reached.
        const isRead = body.length > 0 && !content.querySelector('input, select, textarea, button, table, iframe');
        const dialog = el('dialog', {class: ['nf-dialog', wide ? 'nf-wide' : '', ...classes].filter(Boolean).join(' '), 'aria-labelledby': id, 'aria-describedby': isRead ? content.id : null});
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
            button(choice.label, () => void choose(choice), 'btn btn-sm ' + (choice.primary ? 'btn-primary' : 'btn-secondary'))));
        dialog.append(heading, content, footer);
        const primary = buttons.find(choice => choice.primary && !choice.isDeliberate);
        let isTouched = false;
        let isLateClick = false;
        dialog.addEventListener('mousedown', event => {
            // The first half of a double click has opened the dialog, and the second one meets whatever lies there.
            isLateClick = event.detail > 1 && !isTouched;
            isTouched ||= !isLateClick;
        }, true);
        dialog.addEventListener('click', event => {
            if (!isLateClick || event.detail < 2) return;
            event.preventDefault();
            event.stopPropagation();
        }, true);
        dialog.addEventListener('input', () => { isTouched = true; });
        dialog.addEventListener('keydown', event => {
            // A key pressed in a dialog is never a shortcut of the form behind it.
            event.stopPropagation();
            if (!['Enter', ' ', 'Shift', 'Control', 'Alt', 'Meta'].includes(event.key)) isTouched = true;
            // A browser can close a dialog although its "cancel" is refused, but not when the key itself is.
            if (event.key === 'Escape' && mayClose && !event.isComposing) {
                event.preventDefault();
                void cancel();
                return;
            }
            if (event.key !== 'Enter' || event.isComposing || !primary || !event.target.matches('input:not([type=button])')) return;
            event.preventDefault();
            if (isTouched && event.target.type !== 'search') void choose(primary);
        });
        if (mayClose) dialog.addEventListener('cancel', event => {
            // The second time in a row the browser closes it whatever the page says, and that is answered below.
            if (!event.cancelable) return;
            event.preventDefault();
            void cancel();
        });
        const reposition = at ? () => { if (at.isConnected) place(dialog, at); } : null;
        dialog.addEventListener('close', () => {
            if (mayClose && !isClosing) {
                // Closed by the browser without a question. Nothing in it is lost yet.
                dialog.showModal();
                void cancel();
                return;
            }
            open--;
            if (reposition) {
                removeEventListener('resize', reposition);
                removeEventListener('scroll', reposition, true);
            }
            dialog.remove();
            // The browser gives the focus back to a box, but not the caret, and then nothing that is typed there arrives.
            if (typeof caret[0] === 'number' && document.activeElement === before) before.setSelectionRange(...caret);
            if (failure) reject(failure.error);
            else resolve(result);
        });
        const before = document.activeElement;
        const caret = [before?.selectionStart, before?.selectionEnd, before?.selectionDirection];
        document.body.append(dialog);
        open++;
        dialog.showModal();
        (buttons.length > 1 ? heading : footer.firstChild)?.focus();
        if (reposition) {
            place(dialog, at);
            addEventListener('resize', reposition, {passive: true});
            addEventListener('scroll', reposition, {passive: true, capture: true});
        }
        void attempt(() => opened?.(dialog, value => { result = value; close(); }));
    });
}

function place(dialog, anchor) {
    const target = anchor.getBoundingClientRect();
    const {width, height} = dialog.getBoundingClientRect();
    const below = target.bottom + height + 4 <= innerHeight;
    const preferredTop = below ? target.bottom + 2 : target.top - height - 2;
    dialog.style.setProperty('margin', '0');
    dialog.style.setProperty('left', Math.max(4, Math.min(target.left, innerWidth - width - 4)) + 'px');
    dialog.style.setProperty('top', Math.max(4, Math.min(preferredTop, innerHeight - height - 4)) + 'px');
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
    showDialog({title, body: [].concat(message), buttons: [{label: say('dialog.ok'), value: true, primary: true}]});

export const confirm = async (message, {title = say('dialog.confirm'), accept = say('dialog.continue'), refuse = say('dialog.cancel')} = {}) =>
    await showDialog({title, body: [].concat(message), buttons: [{label: refuse, value: null}, {label: accept, value: true, primary: true}]}) === true;
