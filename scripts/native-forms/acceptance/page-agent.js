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
'use strict';

/**
 * Runs inside the page of any of the compared programs. It reads and operates the page as it was delivered: nothing here
 * knows a form. It is installed before the page's own scripts, so window.print can be observed instead of opening a dialog.
 */
function installAgent(saveWording) {
    if (window.nfAgent) return;
    // onePage: the engine keeps all pages of a form in one document, where an original has an address for each.
    const own = {prints: 0, onePage: false};
    window.nfAgent = own;
    window.print = () => {
        own.prints++;
        // Some print buttons also send the form. The paper shows the page as it was, so the page stays, and what would have been sent is noted.
        window.addEventListener('submit', event => { event.preventDefault(); own.sentAfterPrint = event.target.elements.namedItem('submit')?.value || event.submitter?.value || 'form'; }, {once: true});
    };
    // The chart opens a form in a window of this name, and several forms send their answers to it.
    if (window === window.top && !window.opener && !window.name) window.name = 'apptProviderSearch';

    const typeOf = el => el.tagName === 'INPUT' ? el.type : el.tagName === 'SELECT' ? 'select' : 'textarea';
    const NOT_ANSWERS = new Set(['button', 'submit', 'reset', 'image', 'file', 'password']);
    // nosemgrep: javascript.lang.security.audit.detect-non-literal-regexp.detect-non-literal-regexp -- saveWording comes from repository-owned acceptance harness configuration
    const save = new RegExp(saveWording, 'i');
    /** The form that Save sends. Choices of a print dialog or a search box beside it are no answers. */
    const saved = () => { const button = buttons().find(el => save.test(wording(el)) && el.form); return button ? button.form : null; };
    const elements = () => { const form = saved(); return [...document.querySelectorAll('input,select,textarea')]
        .filter(el => (!form || el.form === form) && !NOT_ANSWERS.has(typeOf(el)) && (el.name || el.dataset.item) && (!own.onePage || !el.closest('.nf-page.nf-away,.nf-page[hidden]'))); };
    const shown = el => el.getClientRects().length > 0 && getComputedStyle(el).visibility !== 'hidden';
    const tidy = text => (text || '').replace(/\s+/g, ' ').trim();

    /** Controls of a name share it with their number after it, except radio buttons, which are one control with options. */
    function keyed() {
        const counts = new Map(), result = new Map();
        for (const el of elements()) {
            const name = el.dataset.item || el.name, type = typeOf(el);
            if (type === 'radio') {
                const group = result.get(name + '\u0000radio') || {key: name, name, type, elements: []};
                group.elements.push(el);
                result.set(name + '\u0000radio', group);
                continue;
            }
            const n = (counts.get(name) || 0) + 1;
            counts.set(name, n);
            const key = n === 1 ? name : `${name}#${n}`;
            result.set(key, {key, name, type, elements: [el]});
        }
        // A lone radio button is a tick whose exclusion is up to the page's script. It cannot be cleared by a click.
        for (const control of result.values()) if (control.type === 'radio' && control.elements.length === 1) { control.type = 'checkbox'; control.lone = true; }
        return [...result.values()];
    }

    /** Text that a person reads as the caption: its label, else the text before it in the row, else after it. */
    function caption(el) {
        const label = el.id && document.querySelector(`label[for="${CSS.escape(el.id)}"]`) || el.closest('label');
        if (label && tidy(label.textContent)) return tidy(label.textContent).slice(0, 100);
        const text = node => node.nodeType === 3 ? node.data : node.nodeType === 1 && !/^(SCRIPT|STYLE|SELECT|TEXTAREA)$/.test(node.tagName) ? node.textContent : '';
        const beside = (from, step) => { let all = ''; for (let n = from[step]; n && !tidy(all); n = n[step]) all = text(n) + all; return tidy(all); };
        const cell = el.closest('td,th');
        return (beside(el, 'previousSibling') || cell && beside(cell, 'previousElementSibling') || beside(el, 'nextSibling') ||
            cell && beside(cell, 'nextElementSibling') || el.title || '').slice(-100);
    }

    /** Date format a calendar button writes into each field, from the page's own Calendar.setup calls. */
    function calendars() {
        const formats = {};
        for (const script of document.scripts) {
            for (const call of script.textContent.matchAll(/Calendar\.setup\(\s*\{([^}]*)\}/g)) {
                const field = /inputField\s*:\s*["']([^"']+)/.exec(call[1]), format = /ifFormat\s*:\s*["']([^"']+)/.exec(call[1]);
                if (field) formats[field[1]] = format ? format[1] : '%Y/%m/%d';
            }
        }
        return formats;
    }

    /** Notation of a field that a page fills with the date of today. Until the 12th of a month the day comes first. */
    function notation(text) {
        const [y, m, d] = new Date().toISOString().slice(0, 10).split('-');
        return {[`${y}/${m}/${d}`]: '%Y/%m/%d', [`${y}-${m}-${d}`]: 'iso', [`${m}/${d}/${y}`]: '%m/%d/%Y', [`${d}/${m}/${y}`]: '%d/%m/%Y'}[text];
    }

    /** Questions with one answer, numbers and their ranges, which OSCAR's formScripts.js knows by the position of the element. */
    function declared() {
        const at = index => document.forms[0] && document.forms[0].elements[index], result = new Map(), pairs = window.choiceFormat || [];
        for (let i = 0; i + 1 < pairs.length; i += 2) for (let n = pairs[i]; n <= pairs[i + 1]; n++) result.set(at(n), {question: i / 2 + 1});
        for (const n of window.allNumericField || []) result.set(at(n), {isNumber: true});
        for (const [min, max, ...fields] of window.allMatch || []) for (const n of fields) result.set(at(n), {isNumber: true, min, max});
        return result;
    }

    own.controls = () => {
        const formats = calendars(), checks = declared();
        return keyed().map(({key, name, type, lone, elements: all}, order) => {
            const el = all[0];
            const control = {key, name, type, order, id: el.id || undefined, caption: type === 'hidden' ? undefined : caption(el),
                visible: all.some(shown), readOnly: el.readOnly || undefined, disabled: all.every(x => x.disabled) || undefined, ...checks.get(el)};
            if (type === 'radio') control.options = all.map(x => ({value: x.value, text: caption(x)}));
            else if (type === 'select') control.options = [...el.options].map(o => ({value: o.value, text: tidy(o.text)}));
            else if (type === 'checkbox') { control.value = el.value; control.lone = lone; }
            else {
                if (el.maxLength > 0) control.maxLength = el.maxLength;
                if (type === 'text') control.size = el.size;
                const format = formats[el.id] || formats[name] || el.type === 'date' && 'iso' || notation(el.value);
                if (format) control.dateFormat = format;
            }
            if (el.placeholder) control.placeholder = el.placeholder;
            return control;
        });
    };

    const valueOf = ({type, elements: [el, ...more]}) => type === 'checkbox' ? el.checked :
        type === 'radio' ? ([el, ...more].find(x => x.checked) || {value: null}).value : el.value;
    /** Answers only. Hidden fields hold row numbers and tokens; a hidden answer is compared through its column. */
    own.state = () => Object.fromEntries(keyed().filter(c => c.type !== 'hidden').map(control => [control.key, valueOf(control)]));

    const event = (el, name, Type = Event) => el.dispatchEvent(new Type(name, {bubbles: true, cancelable: true}));

    /**
     * Enters values the way the page's own scripts see a person doing it: real clicks, and focus, input, change and blur
     * around a text. Clears come first, so that a page that allows one of several ticks ends with the wanted one. A control
     * that is disabled is tried again at the end, because an earlier answer may have enabled it.
     */
    own.fill = wanted => {
        const refused = {};
        /** The keyboard stops at the limit of a box, which an assignment by a script does not. */
        const typed = ({key, type, elements: [el]}) => { const want = wanted[key]; return typeof want === 'string' && type !== 'radio' && el.maxLength > 0 ? want.slice(0, el.maxLength) : want; };
        const apply = control => {
            const [el] = control.elements, want = typed(control);
            if (control.type === 'checkbox') { if (el.checked !== want && (want || !control.lone)) el.click(); return; }
            if (control.type === 'radio') {
                const option = control.elements.find(x => x.value === want);
                if (option && !option.checked) option.click();
                else if (want === null) control.elements.find(x => x.checked)?.click();   // the engine clears a choice that is chosen again
                return;
            }
            if (el.value === want) return;
            el.focus();
            if (control.type === 'select') el.value = want;
            else Object.getOwnPropertyDescriptor(el.tagName === 'TEXTAREA' ? HTMLTextAreaElement.prototype : HTMLInputElement.prototype, 'value').set.call(el, want);
            event(el, 'keyup', KeyboardEvent);
            event(el, 'input');
            event(el, 'change');
            el.blur();
        };
        const all = keyed().filter(control => control.key in wanted && control.type !== 'hidden');
        const clearing = control => control.type === 'checkbox' && wanted[control.key] === false;
        let left = [...all.filter(clearing), ...all.filter(c => !clearing(c))];
        for (let round = 0; round < 3 && left.length; round++) {
            left = left.filter(control => {
                if (control.elements.every(x => x.disabled)) return true;
                apply(control);
                return false;
            });
        }
        for (const control of left) refused[control.key] = 'disabled';
        for (const control of all) {
            if (refused[control.key] || valueOf(control) === wanted[control.key]) continue;
            refused[control.key] = valueOf(control) === typed(control) ? `limited to ${control.elements[0].maxLength} characters` : 'changed by the page';
        }
        return refused;
    };

    /** Marks the box of a control, so that the keyboard can be used on it. */
    own.mark = key => {
        document.querySelectorAll('[data-nf-typed]').forEach(el => el.removeAttribute('data-nf-typed'));
        const control = keyed().find(c => c.key === key);
        if (control) control.elements[0].setAttribute('data-nf-typed', '');
        return Boolean(control);
    };

    const buttons = () => [...document.querySelectorAll('input[type=submit],input[type=button],input[type=image],button,a[onclick],a[data-on-click],a[href^="javascript"]')];
    const wording = el => tidy(el.tagName === 'INPUT' ? el.value : el.textContent) || tidy(el.title || el.alt);
    own.buttons = (pattern, disabled = false) => {
        // nosemgrep: javascript.lang.security.audit.detect-non-literal-regexp.detect-non-literal-regexp -- pattern comes from repository-owned acceptance harness callers
        const matches = new RegExp(pattern, 'i'), seen = new Set(), found = [];
        buttons().forEach((el, index) => {
            const text = wording(el), does = el.getAttribute('onclick') || el.dataset.onClick || el.getAttribute('href') || text;
            if (matches.test(text) && shown(el) && Boolean(el.disabled) === disabled && !seen.has(does)) { seen.add(does); found.push({index, text, does: does.slice(0, 200)}); }
        });
        return found;
    };
    own.setOnePage = value => { own.onePage = value; };
    // Native Save and Print ask in HTML rather than a browser dialog. Only answer the action just pressed.
    let stopWatching;
    own.press = index => {
        stopWatching?.();
        const button = buttons()[index], label = wording(button), saving = save.test(label);
        if (document.getElementById('native-form-data') && (saving || /print|pdf/i.test(label))) {
            const allowed = saving ? /^(save|continue|save anyway)$/i : /^(print|all pages|print anyway)$/i;
            const answered = new Set();
            const observer = new MutationObserver(() => {
                const dialog = document.querySelector('dialog.nf-dialog[open]');
                if (!dialog || answered.has(dialog)) return;
                const primary = dialog.querySelector('.nf-dialog-buttons button.btn-primary');
                if (!primary || !shown(primary) || !allowed.test(wording(primary))) return stopWatching();
                if (/overwrite|replace|discard|delete|update the chart|send |fax |bill |referral|release change/i.test(dialog.innerText)) return stopWatching();
                const panel = dialog.querySelector('.nf-dialog-body fieldset.nf-entry-section');
                const fields = [...dialog.querySelectorAll('input,select,textarea')];
                if (/^all pages$/i.test(wording(primary)) && ![...dialog.querySelectorAll('.nf-dialog-body p')].some(p => wording(p) === 'Which pages?')) return stopWatching();
                if (fields.length) {
                    if (!/^print$/i.test(wording(primary)) || !panel || tidy(panel.querySelector('legend')?.textContent) !== 'Which pages?') return stopWatching();
                    if (!fields.every(el => panel.contains(el) && el.type === 'checkbox')) return stopWatching();
                    fields.filter(el => !el.disabled && !el.checked).forEach(el => el.click());
                }
                if (primary.disabled) return stopWatching();
                answered.add(dialog);
                if (answered.size >= 3) stopWatching();
                primary.click();
            });
            const timer = setTimeout(() => stopWatching(), 5000);
            stopWatching = () => { observer.disconnect(); clearTimeout(timer); stopWatching = undefined; };
            observer.observe(document.body, {childList: true, subtree: true, attributes: true, attributeFilter: ['open']});
        }
        button.click();
    };
    /** Answers the page's own "what to print" dialog with everything it offers. */
    own.printDialog = () => {
        const dialog = [...document.querySelectorAll('.ui-dialog')].find(shown);
        const button = dialog && [...dialog.querySelectorAll('button')].find(el => /print/i.test(wording(el)));
        if (!button) return false;
        [...dialog.querySelectorAll('input[type=checkbox]')].filter(el => el.name && !el.checked).forEach(el => el.click());
        button.click();
        return true;
    };
    /** Paths of the stylesheets that take part in a print. */
    own.printStyles = () => [...document.styleSheets].filter(sheet => sheet.href && /^$|print|all/.test(sheet.media.mediaText)).map(sheet => new URL(sheet.href).pathname);
    /** What the page itself, not a dialog of the browser, says about an answer or a save. */
    own.messages = () => {
        const wrong = [...document.querySelectorAll('[aria-invalid=true]')].flatMap(el => (el.getAttribute('aria-describedby') || '').split(' ')).map(id => id && document.getElementById(id));
        return [...new Set([...document.querySelectorAll('[role=alert]'), ...wrong].filter(el => el && shown(el)).map(el => tidy(el.textContent)).filter(Boolean))];
    };
    own.focused = () => document.activeElement && (document.activeElement.dataset.item || document.activeElement.name) || null;
    /** What a person can see of the answers now. Pages that show one step at a time change this without loading. */
    own.step = () => elements().filter(shown).map(el => el.name).join(',') + '|' + tidy(document.body.innerText).length;
}

module.exports = {installAgent};
