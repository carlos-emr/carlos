/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
(function (root) {
    'use strict';

    if (root && root.carlosPhoneInput) return;

    const placeholder = /^(?:n\/a|na|none|nil|unknown|no phone|not applicable|not available|-|--|\.)$/i;
    const ordinaryLabel = '(?:extension|extn|ext|xtn|xt|poste|x|#)';
    const extension = new RegExp('(?:;ext=|(?:[,;] ?)?(?<![a-z])' + ordinaryLabel + ' ?[.:]? ?)([0-9]{1,10})$', 'i');
    const extField = new RegExp('^(?:;ext=|' + ordinaryLabel + ' ?[.:]? ?)?([0-9]{1,10})$', 'i');
    const typoLabel = '(\\( ?)?(?<![a-z])(extension|extn|ext|xtn|xt|x|poste|ex|local|loc|#)(?: ?[.:])? ?(#)? ?([0-9]{1,10})( ?\\))?';
    const extTypo = new RegExp('(?:[,;] ?)?' + typoLabel + '$', 'i');
    const extFieldTypo = new RegExp('^' + typoLabel + '$', 'i');
    const leftover = /(?:(?:[,;] ?)?(?:\( ?)?(?<![a-z])(?:extension|extensio|extensi|extens|exten|exte|extn|ext|ex|e|xtn|xt|x|poste|local|loc|#)(?: ?[.:=])?|[,;:])$/i;
    const telephone = /^(?:[2-9][0-9]{6}|[2-9][0-9]{2}[2-9][0-9]{6})$/;
    const numberChars = /^[0-9 +.()/\-]+$/;
    const digits = s => s.replace(/[^0-9]/g, '');
    const strip = s => s.replace(/^ +| +$/g, '');

    function fold(value) {
        return strip(value.replace(/[\uff01-\uff5e]/g, c => String.fromCharCode(c.charCodeAt(0) - 0xfee0))
            .replace(/[\u2010-\u2015\u2212]/g, '-')
            .replace(/[\u200b-\u200f\u202a-\u202e\u2060-\u2064\u2066-\u2069\ufeff\u061c\u180e]/g, '')
            .replace(/\p{Zs}+/gu, ' ')).replace(/^tel:(?=\+)/i, '');
    }

    function result(outcome, shown, ext = null, preferred = false, fix = null, messageKey = null, messageArgs = []) {
        return {outcome, shown, ext, preferred, fix, messageKey, messageArgs};
    }
    const flag = (raw, reason, args = []) => result('flagged', raw, null, false, null, 'phone.error.' + reason, args);

    function split(s) {
        const match = s.match(extension) || s.match(leftover);
        if (!match || !match.index) return {body: s, ext: null, tail: ''};
        return {body: strip(s.slice(0, match.index)), ext: match[1] || null, tail: match[0]};
    }

    function core(body) {
        if (!numberChars.test(body) || body.indexOf('+', 1) >= 0) return null;
        const all = digits(body);
        if (/^(?:\+?1[ .-]?)?310[ .-]?[0-9]{4}$/.test(body)) return '310-' + all.slice(-4);
        if (/^\+/.test(body) && !all.startsWith('1') || /^011/.test(body)) {
            const length = all.length - (all.startsWith('011') ? 3 : 0);
            // The server knows the country code and whether it drops a trunk
            // zero. Rule 8 accepts a written (0) even around punctuation, and
            // fix E can remove a single bare 0 just after the country code.
            const bareZero = /^(?:\+|011) ?[1-9][0-9]{0,2}[ .-]?0/.test(body);
            const max = 15 + Number(body.includes('(0)')) + Number(bareZero);
            return length >= 7 && length <= max ? 'asTyped' : null;
        }
        // libphonenumber rejects domestic input over 250 characters. International
        // input stays as typed so Java can retry it after correcting a trunk zero.
        if (body.length > 250) return null;
        const leading = all.length === 11 && all.startsWith('1');
        const national = leading ? all.slice(1) : all;
        if (!/^[2-9][0-9]{2}[2-9][0-9]{6}$/.test(national)) return null;
        let pos = leading ? -1 : 0;
        for (const run of body.match(/[0-9]+/g).slice(0, -1)) {
            pos += run.length;
            if (![0, 3, 6].includes(pos)) return null;
        }
        return national.slice(0, 3) + '-' + national.slice(3, 6) + '-' + national.slice(6);
    }

    function whole(s) {
        const parts = split(s);
        if (telephone.test(parts.ext || '')) return null;
        const shown = core(parts.body);
        return shown ? {shown, ext: parts.ext} : null;
    }

    function isTypoLabel(match) {
        return match && Boolean(match[1]) === Boolean(match[5]) &&
            (match[1] || /^(?:ex|loc|local)$/i.test(match[2]) || (match[3] && match[2] !== '#'));
    }

    function fixed(s, kind) {
        const candidates = [];
        const tryFix = (fix, text) => {
            const number = whole(text);
            if (number) candidates.push({...number, fix});
        };
        const slips = [...s.matchAll(/(?<=[0-9])[=_\x60](?=[0-9])/g)];
        if (slips.length > 0 && slips.length <= 4) {
            for (let mask = 0; mask < 2 ** slips.length; mask++) {
                let i = 0;
                tryFix('A', s.replace(/(?<=[0-9])[=_\x60](?=[0-9])/g, () => (mask & (1 << i++)) ? '' : '-'));
            }
        }
        const b = s.match(extTypo);
        if (isTypoLabel(b) && b.index) tryFix('B', s.slice(0, b.index) + ' x' + b[4]);
        const {body, ext, tail} = split(s);
        const group = !ext && body.match(/^(.*[0-9])(?:-| ?[,;] ?| )([0-9]{2,6})$/);
        if (group && /^[2-9][0-9]{2}-[2-9][0-9]{2}-[0-9]{4}$/.test(core(group[1]) || '')) {
            const runs = group[1].match(/[0-9]+/g);
            const separateOne = runs[0] === '1';
            const groups = separateOne ? runs.slice(1) : runs;
            if (groups.map(run => run.length).join() === '3,3,4') tryFix('C', group[1] + ' x' + group[2]);
            if (groups.length === 1 && (!separateOne || !group[1].includes('('))) tryFix('J', group[1] + ' x' + group[2]);
        }
        if (/^00 ?[1-9]/.test(s)) tryFix('D', s.replace(/^00 ?/, '+'));
        const label = kind === 'fax' ? /^(?:fax|f): ?/i : /^(?:phone|tel|ph|t): ?/i;
        if (label.test(s)) tryFix('G', s.replace(label, ''));
        if (kind !== 'fax') {
            const vanity = body.match(/^(?:(\+?1)[ .-]?)?(?:\((8(?:00|33|44|55|66|77|88))\)|(8(?:00|33|44|55|66|77|88)))[ .-]?([0-9a-z](?:[ .-]?[0-9a-z])*)$/i);
            if (vanity && /[a-z]/i.test(vanity[4]) && !/\b(?:cell|home|work|fax|office|mobile|pager|page|main|desk|phone|tel|ext|loc|local|poste|res|bus|mom|dad)\b/i.test(vanity[4].replace(/[0-9]/g, ' '))) {
                const keys = vanity[4].toUpperCase().replace(/[ .-]/g, '').replace(/[A-Z]/g,
                    c => '22233344455566677778889999'[c.charCodeAt(0) - 65]);
                if (keys.length === 7) tryFix('I', (vanity[2] || vanity[3]) + '-' + keys.slice(0, 3) + '-' + keys.slice(3) + ' ' + tail);
            }
        }
        const first = candidates[0];
        return first && candidates.every(c => c.shown === first.shown && c.ext === first.ext) ? first : null;
    }

    function refusal(s, parts) {
        if (!digits(s)) return ['notANumber'];
        if (telephone.test(parts.ext || '')) return ['moreThanOneNumber'];
        // A complete number with text beside it. One joining character between two digits
        // belongs to the typed number, including a typo at the separator key.
        for (let k = 1; k < s.length; k++) {
            if (!' /('.includes(s[k]) && numberChars.test(s[k - 1]) === numberChars.test(s[k])) continue;
            const left = s.slice(0, k).replace(/^[ ,;:/]+|[ ,;:/]+$/g, '');
            const right = s.slice(k).replace(/^[ ,;:/]+|[ ,;:/]+$/g, '');
            for (const [side, other] of [[left, right], [right, left]]) {
                if (!other || !whole(side)) continue;
                if (digits(other).length >= 7) return ['moreThanOneNumber'];
                const joined = /[0-9][ ._=\x60-]?$/.test(s.slice(0, k)) && /^[ ._=\x60-]?[0-9]/.test(s.slice(k))
                    && !(/[ ._=\x60-]/.test(s[k - 1]) && /[ ._=\x60-]/.test(s[k]));
                if (!joined && /[\p{L}0-9]/u.test(other)) return ['noteBesideNumber'];
            }
        }
        const body = parts.body;
        if (!numberChars.test(body)) return [/\p{L}/u.test(body) ? 'noteBesideNumber' : 'notANumber'];
        if (/^(?:\+|011)/.test(body)) return ['notANumber'];
        if (/^[2-9][0-9]{2}[ .-]?[0-9]{4}$/.test(body)) return ['areaCodeNeeded'];
        const all = digits(body);
        const leading = /^(?:[^0-9]*1(?:[^0-9]|$))/.test(body) || /^1[0-9]{10}$/.test(all);
        const count = all.length - (leading ? 1 : 0);
        return count === 10 ? ['notANumber'] : ['digitCount', [count]];
    }

    function read(value, kind = 'phone', options = {}) {
        const raw = String(value ?? '');
        let s = fold(raw);
        if (!s || placeholder.test(s)) return result('empty', '');
        if (s.length > 256) return flag(raw, kind === 'ext' ? 'extensionNotDigits' : 'notANumber');
        if (kind === 'ext') {
            const normal = s.match(extField);
            if (normal && !telephone.test(normal[1])) return result('number', normal[1]);
            const typo = s.match(extFieldTypo);
            if (isTypoLabel(typo) && !telephone.test(typo[4])) return result('number', typo[4], null, false, 'B', 'phone.changedFrom', [raw]);
            return flag(raw, 'extensionNotDigits');
        }
        const marked = kind === 'patient' && /^(?:\*[^*]*|[^*]*\*)$/.test(s);
        if (marked) s = strip(s.startsWith('*') ? s.slice(1) : s.slice(0, -1));
        if (!s || placeholder.test(s) || /^(?:\([2-9](?!11)[0-9]{2}\)(?: ?-)?|[2-9](?!11)[0-9]{2} ?-)$/.test(s)
            || (/^[0x(). /-]+$/i.test(s) && /[0x]/i.test(s))) return result('empty', '');
        const number = whole(s) || fixed(s, kind);
        if (!number) return flag(raw, ...refusal(s, split(s)));
        if (number.ext && options.extValue != null && options.extValue !== '') {
            const existing = read(options.extValue, 'ext');
            if (existing.outcome !== 'empty' && existing.shown !== number.ext) return flag(raw, 'extensionConflict');
        }
        if (number.shown === 'asTyped') return result('asTyped', raw, number.ext, marked);
        const shown = number.shown + (number.ext && options.extValue == null ? ' ext. ' + number.ext : '');
        return result('number', shown, number.ext, marked, number.fix || null,
            number.fix ? 'phone.changedFrom' : null, number.fix ? [raw] : []);
    }

    // DOM behavior is installed once, including when the toolbar is loaded after the page.
    const state = new WeakMap();
    let nextId = 0;
    const markedSelector = 'input[data-carlos-phone]';
    const editable = input => input?.matches?.(markedSelector) && !input.readOnly && !input.matches(':disabled');
    // Through HTMLElement: an old Prototype.js in an installed eForm puts a function of its own in window.Element.
    function fields(scope, selector) {
        if (scope instanceof root.HTMLFormElement) {
            const controls = Reflect.get(root.HTMLFormElement.prototype, 'elements', scope);
            return Array.from(controls).filter(control => root.HTMLElement.prototype.matches.call(control, selector));
        }
        const proto = scope.nodeType === 9 ? root.Document.prototype : root.HTMLElement.prototype;
        return Array.from(proto.querySelectorAll.call(scope, selector));
    }

    function companion(input, attribute) {
        const name = input.getAttribute(attribute);
        return name && input.form ? fields(input.form, 'input').find(el => el.name === name) : null;
    }

    function clearServerMessage(input) {
        const id = input.dataset.carlosPhoneServerError;
        if (!id) return;
        input.ownerDocument.getElementById(id)?.remove();
        const ids = (input.getAttribute('aria-describedby') || '').split(/\s+/).filter(value => value && value !== id);
        if (ids.length) input.setAttribute('aria-describedby', ids.join(' '));
        else input.removeAttribute('aria-describedby');
        input.removeAttribute('aria-invalid');
        delete input.dataset.carlosPhoneServerError;
    }

    function clearMessage(input, entry) {
        if (!entry.message) return;
        const ids = (input.getAttribute('aria-describedby') || '').split(/\s+/).filter(id => id && id !== entry.message.id);
        if (ids.length) input.setAttribute('aria-describedby', ids.join(' '));
        else input.removeAttribute('aria-describedby');
        if (entry.invalid) {
            if (entry.priorInvalid == null) input.removeAttribute('aria-invalid');
            else input.setAttribute('aria-invalid', entry.priorInvalid);
        }
        entry.message.remove();
        entry.message = null;
        entry.invalid = false;
    }

    function messageText(answer, input) {
        if (!answer.messageKey) return '';
        const messages = (input?.ownerDocument || root?.document)?.getElementById('carlosPhoneMessages');
        if (!messages) return answer.messageKey;
        let key = answer.messageKey.split('.').pop();
        let args = answer.messageArgs || [];
        if (key === 'noteBesideNumber') {
            const label = messages.dataset[input?.dataset.carlosPhoneNotes];
            if (label) args = [label];
            else key = 'noteNoNotesBox';
        }
        return (messages.dataset[key] || answer.messageKey).replace(/\{([0-9]+)\}/g, (_, i) => args[i] ?? '');
    }

    function showMessage(input, entry, answer) {
        const text = messageText(answer, input);
        if (!text) return;
        const message = input.ownerDocument.createElement('div');
        message.id = 'carlos-phone-message-' + (++nextId);
        message.setAttribute('role', answer.outcome === 'flagged' ? 'alert' : 'status');
        message.textContent = text;
        input.after(message);
        const prior = input.getAttribute('aria-describedby');
        input.setAttribute('aria-describedby', prior ? prior + ' ' + message.id : message.id);
        entry.message = message;
        entry.invalid = answer.outcome === 'flagged';
        if (entry.invalid) {
            entry.priorInvalid = input.getAttribute('aria-invalid');
            input.setAttribute('aria-invalid', 'true');
        }
    }

    const comparable = value => fold(value.replace(/[\r\n]/g, ' '));

    function evaluate(input, original) {
        const kind = input.dataset.carlosPhone;
        const ext = companion(input, 'data-carlos-phone-ext');
        if (!kind.endsWith('-list')) {
            // An unavailable empty Ext box cannot receive the digits. Keep them inline.
            // An occupied box still has to agree, just as on a post that omits it.
            if (ext && original) {
                // A legacy inline extension belongs to the saved number. Matching
                // the same digits in a different style is a no-op on the server.
                const before = read(original, kind);
                if (before.ext && !before.fix && before.outcome === 'number') {
                    const now = read(input.value, kind);
                    if (!now.fix && !now.preferred && now.outcome === 'number' && now.shown === before.shown) {
                        return result('number', now.shown);
                    }
                }
            }
            const compareExt = ext && (editable(ext) || read(ext.value, 'ext').outcome !== 'empty');
            return read(input.value, kind, {extValue: compareExt ? ext.value : null});
        }
        const previous = original?.split('|') || [];
        const entries = input.value.split('|').map((value, position) =>
            previous[position] != null && comparable(previous[position]) === comparable(value)
                ? result('asTyped', value) : read(value, kind.slice(0, -5)));
        const bad = entries.find(entry => entry.outcome === 'flagged');
        if (bad) return {...bad, shown: input.value};
        const correction = entries.find(entry => entry.fix);
        return result(entries.every(entry => entry.outcome === 'empty') ? 'empty' : 'number',
            entries.map(entry => entry.shown).join('|'), null, false, correction?.fix || null,
            correction?.messageKey || null, correction ? [input.value] : []);
    }

    function choosePreferred(selected) {
        if (!selected.form) return;
        const boxes = fields(selected.form, '[data-carlos-phone-preferred]')
            .map(phone => companion(phone, 'data-carlos-phone-preferred'));
        if (!boxes.includes(selected)) return;
        for (const box of boxes) {
            if (box && !box.disabled) box.checked = box === selected;
        }
    }

    function apply(input, answer, edited = false) {
        if (!['number', 'empty'].includes(answer.outcome) && !(answer.outcome === 'asTyped' && answer.preferred)) return;
        // Until a preference control is present, preserve the star for the server.
        const pref = companion(input, 'data-carlos-phone-preferred');
        if (answer.preferred && (!pref || pref.disabled)) return;
        if (answer.outcome === 'asTyped') {
            input.value = input.value.replace(/^[\s]*[*＊]|[*＊][\s]*$/u, '');
            choosePreferred(pref);
            return;
        }
        input.value = answer.shown;
        const ext = companion(input, 'data-carlos-phone-ext');
        if (answer.ext && editable(ext) && read(ext.value, 'ext').outcome === 'empty') {
            const original = state.get(ext)?.original ?? ext.value;
            setValue(ext, answer.ext);
            if (edited && companion(ext, 'data-carlos-phone-joined-base') === input) {
                // A typed inline extension is still a posted change if its base is later cleared.
                state.set(ext, {original, dirty: true, typed: ext.value});
            }
        }
        if (answer.preferred) choosePreferred(pref);
    }

    function tidy(input) {
        const entry = state.get(input);
        if (!editable(input) || !entry || !entry.dirty) return result('asTyped', input.value);
        const ext = companion(input, 'data-carlos-phone-ext');
        const joinedBase = companion(input, 'data-carlos-phone-joined-base');
        // An untouched field can still hold a legacy inline extension. A change
        // to just the separate box must agree with it, as on the server.
        const base = joinedBase || (input.dataset.carlosPhone === 'ext' && input.form && input.name
            ? fields(input.form, '[data-carlos-phone-ext]').find(field => field.dataset.carlosPhoneExt === input.name)
            : null);
        // A foreign number keeps its inline extension in the input, even after a valid edit.
        const recheckCompanion = entry.answer?.outcome === 'flagged' || entry.answer?.outcome === 'asTyped';
        if (entry.last === input.value && entry.baseValue === base?.value
                && (!recheckCompanion || entry.extValue === ext?.value)) return entry.answer;
        clearMessage(input, entry);
        if (comparable(input.value) === comparable(entry.original) || (input.value !== entry.typed && input.value !== entry.last)) {
            entry.dirty = false;
            entry.answer = null;
            return result('asTyped', input.value);
        }
        let answer = evaluate(input, entry.original);
        if (base && answer.outcome === 'number') {
            const inline = read(base.value, base.dataset.carlosPhone).ext;
            if (inline && inline !== answer.shown) answer = flag(input.value, 'extensionConflict');
        }
        if (joinedBase && !joinedBase.value.trim() && answer.outcome === 'number') {
            const previous = read(entry.original, 'ext');
            if (answer.fix || previous.fix || previous.shown !== answer.shown) {
                answer = flag(input.value, 'extensionNeedsNumber');
            }
        }
        apply(input, answer, true);
        showMessage(input, entry, answer);
        entry.answer = answer;
        entry.last = input.value;
        entry.extValue = ext?.value;
        entry.baseValue = base?.value;
        return answer;
    }

    function setValue(input, value) {
        if (!editable(input)) return false;
        const prior = state.get(input);
        if (prior) clearMessage(input, prior);
        clearServerMessage(input);
        input.value = value ?? '';
        const answer = evaluate(input);
        apply(input, answer);
        state.set(input, {original: input.value, dirty: false});
        return true;
    }

    function check(scope) {
        let first;
        const inputs = scope.nodeType === 1 && root.HTMLElement.prototype.matches.call(scope, markedSelector)
            ? [scope] : fields(scope, markedSelector);
        for (const input of inputs) {
            if (editable(input) && tidy(input).outcome === 'flagged' && !first) first = input;
        }
        if (first) first.focus();
        return !first;
    }

    if (root) {
        const document = root.document;
        document.addEventListener('focusin', event => {
            if (event.isTrusted && editable(event.target) && !state.get(event.target)?.dirty) {
                state.set(event.target, {original: event.target.value, dirty: false});
            }
        }, true);
        document.addEventListener('input', event => {
            const input = event.target;
            if (!event.isTrusted || !editable(input)) return;
            const entry = state.get(input) || {original: input.defaultValue};
            clearMessage(input, entry);
            clearServerMessage(input);
            entry.dirty = true;
            entry.typed = input.value;
            delete entry.last;
            state.set(input, entry);
            const ext = companion(input, 'data-carlos-phone-ext');
            if (ext && companion(ext, 'data-carlos-phone-joined-base') === input) tidy(ext);
        }, true);
        for (const name of ['change', 'focusout']) document.addEventListener(name, event => {
            const input = event.target;
            if (!event.isTrusted) return;
            if (name === 'change' && input.matches?.('input[type=checkbox]:checked')) {
                choosePreferred(input);
            } else if (editable(input)) {
                const entry = state.get(input);
                if (name === 'change' && entry && !entry.dirty && input.value !== entry.original) {
                    entry.dirty = true;
                    entry.typed = input.value;
                }
                tidy(input);
            }
        }, true);
        document.addEventListener('submit', event => {
            if (event.submitter?.matches('[formnovalidate], [data-carlos-phone-skip]')) return;
            if (!check(event.target)) {
                event.preventDefault();
                event.stopImmediatePropagation();
            }
        }, true);
        const proto = root.HTMLFormElement.prototype;
        const submit = proto.submit;
        proto.submit = function () {
            if (check(this)) return submit.apply(this, arguments);
        };
    }
    function searchTerm(value) {
        const reading = read(value, 'phone');
        if (reading.outcome === 'number') return split(reading.shown).body;
        if (reading.outcome !== 'asTyped') return null;
        return split(fold(String(value))).body;
    }

    const api = {read, tidy, setValue, check, messageText, searchTerm};
    if (root) root.carlosPhoneInput = api;
    if (typeof module !== 'undefined' && module.exports) module.exports = api;
})(typeof window !== 'undefined' ? window : null);
