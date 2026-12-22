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
'use strict';

// The same field and section descriptors drive the longitudinal form and its event editor.
// Only these local functions can create controls. Package data is text, never HTML or script.
SpecializedViews.register('pregnancy-prevention', ({form, model, context, record, readOnly, sheet, status}) => {
    const {program, pregnancy, screen, patient, source, root, baseline} = context;
    const injection = screen === 'injection';
    if (!['injection', 'parent', 'history'].includes(screen) || !Number.isSafeInteger(patient)
            || patient <= 0 || !Number.isSafeInteger(source) || source < 0
            || (!readOnly && !/^[a-f0-9]{64}$/.test(baseline)) || !(root === '' || /^\/[A-Za-z0-9_-]+$/.test(root))) {
        throw new Error('Missing record context');
    }
    const rootUrl = new URL(root + '/', location.origin);
    const allowed = new Set(readOnly ? [] : context.controller.operations);
    const permits = action => allowed.has(action) && !form.inert;
    const active = Boolean(pregnancy?.id);
    if (active && !/^[1-9]\d*$/.test(String(pregnancy.id))) throw new Error('Invalid workflow');
    const controls = new Map();
    const changed = new Set();
    const section = document.createElement('div');
    section.className = 'native-event-record';
    section.dataset.screen = screen;
    sheet.append(section);
    const error = text => {
        status.hidden = false;
        status.className = 'alert alert-danger';
        status.textContent = text;
        status.scrollIntoView({block: 'nearest'});
    };
    const calendar = new NativeCalendar(context.today, error);
    const make = (tag, text) => {
        const item = document.createElement(tag);
        if (text !== undefined) item.textContent = text;
        return item;
    };
    const hidden = (name, value) => {
        const input = make('input');
        input.type = 'hidden';
        input.name = name;
        input.value = String(value);
        form.append(input);
        return input;
    };
    const command = (name, run) => {
        const input = make('input');
        input.type = 'button';
        input.value = name;
        input.addEventListener('click', run);
        return input;
    };
    const validDate = (key, value) => !value || NativeCalendar.valid(value, model.fields.get(key));
    function selectedValue(key) {
        if (key === 'state') return String(pregnancy.state ?? '');
        return key === program.providerOverride.key ? context.defaultProvider : record[key];
    }
    function populateSelect(key, spec, el) {
        const options = key === program.providerOverride.key ? context.providers : spec.options;
        if (!Array.isArray(options) || !options.length) throw new Error('Missing clinical options');
        for (const [value, label] of options) el.add(new Option(label, value));
        const current = selectedValue(key);
        if (current != null && current !== '') {
            if (!options.some(([value]) => value === current)) el.add(new Option(current, current));
            el.value = current;
        }
    }
    function populateRadio(key, spec, el) {
        el.name = spec.group.replace(/^p2_/, '');
        const group = [...model.fields].filter(([, field]) => field.group === spec.group);
        const index = group.findIndex(([name]) => name === key);
        const choices = el.name === 'given' ? ['given', 'refused'] : program.reasonValues;
        if (!choices[index] || group.length !== choices.length) throw new Error('Missing clinical reason');
        el.value = choices[index];
        el.checked = record[key] === true;
    }
    const field = key => {
        const spec = model.fields.get(key);
        if (spec?.page !== (injection ? 2 : 1) || controls.has(key)) throw new Error('Unknown field');
        const el = make(['textarea', 'select'].includes(spec.type) ? spec.type : 'input');
        el.id = 'item-' + key;
        if (injection) el.name = key;
        el.setAttribute('aria-label', context.names?.[key] ?? key.replaceAll(/([a-z])([A-Z])/g, '$1 $2'));
        if (el instanceof HTMLInputElement) el.type = spec.type;
        if (spec.type === 'select') {
            populateSelect(key, spec, el);
        } else if (spec.type === 'radio') {
            populateRadio(key, spec, el);
        } else if (spec.type === 'checkbox') {
            el.checked = record[key] === true;
        } else {
            el.value = record[key] ?? '';
            if (spec.maxlength) el.maxLength = spec.maxlength;
            if (spec.size) el.size = spec.size;
        }
        el.disabled = readOnly || Boolean(spec.readOnly);
        controls.set(key, el);
        if (!injection && !el.disabled) {
            el.addEventListener('input', () => changed.add(key));
            el.addEventListener('change', () => changed.add(key));
        }
        return el;
    };
    const picker = key => {
        const el = controls.get(key);
        if (!el || !program.dates.includes(key)) throw new Error('Missing date field');
        const trigger = make('button');
        trigger.type = 'button';
        trigger.className = 'event-calendar';
        trigger.disabled = el.disabled;
        trigger.setAttribute('aria-label', 'Set ' + el.getAttribute('aria-label'));
        trigger.dataset.target = key;
        const image = make('img');
        image.alt = 'Calendar';
        image.title = 'Calendar';
        image.src = new URL('images/cal.gif', rootUrl).href;
        trigger.append(image);
        trigger.addEventListener('click', () => {
            if (readOnly || el.disabled || form.inert) return;
            calendar.open({value: el.value, bounds: model.fields.get(key), apply: value => {
                el.value = value;
                changed.add(key);
                el.focus();
            }});
        });
        return trigger;
    };
    function summary(labels) {
        const fragment = document.createDocumentFragment();
        const {id, state, edd, weeks} = pregnancy;
        const current = model.fields.get('state').options.find(o => o[0] === String(state))?.[1] ?? String(state ?? '');
        const values = id ? [labels[1] + (edd ?? ''), labels[2] + current,
            labels[3] + (weeks ?? '')] : [labels[0]];
        for (const t of values) {
            const span = make('span', t);
            span.className = 'event-meta';
            fragment.append(span, ' ');
        }
        fragment.append(make('br'));
        if (id) {
            const label = make('label', labels[4]);
            const stateControl = field('state');
            label.htmlFor = stateControl.id;
            fragment.append(label, ' ', stateControl);
        }
        return fragment;
    }
    const history = make('div');
    history.setAttribute('aria-live', 'polite');
    history.className = 'event-history';
    function related(path) {
        const url = new URL(path, rootUrl);
        url.searchParams.set('demographic_no', patient);
        url.searchParams.set('formId', source);
        url.searchParams.set('workflowId', pregnancy.id);
        return url;
    }
    function openInjection() {
        if (!permits('inject') || !active) return;
        const editor = window.open(related('form/addRhInjection').href, 'injection-' + patient + '-' + pregnancy.id,
            'popup,width=700,height=600,scrollbars=yes,resizable=yes');
        if (!editor) error('Allow pop-ups for CARLOS to record an injection.');
    }
    function addCommand(owner, item) {
        if (readOnly) return;
        if (item.action !== (injection ? 'inject' : 'save') || !allowed.has(item.action)) {
            throw new Error('Unavailable form action');
        }
        const submit = make('input');
        submit.type = 'submit';
        submit.value = item.label;
        if (injection) owner.append('\u00a0');
        owner.append(submit);
        if (!injection && active && allowed.has('inject')) {
            owner.append(' ', command(program.commands.add, openInjection));
        }
    }
    function addSection(owner, item, tags) {
        if (!Object.hasOwn(tags, item.type)) throw new Error('Unexpected field section');
        const el = make(tags[item.type]);
        if (item.layout) el.className = 'event-' + item.layout;
        render(item.items ?? [], el);
        owner.append(el);
    }
    function render(items, owner) {
        const tags = {group:'fieldset', legend:'legend', label:'label', span:'span', block:'div', small:'small',
            list:'ul', entry:'li', break:'br'};
        for (const item of items) {
            if (typeof item === 'string') owner.append(item);
            else if (item.type === 'field') owner.append(field(item.key));
            else if (item.type === 'status') owner.append(summary(item.labels));
            else if (item.type === 'calendar') owner.append(picker(item.key));
            else if (item.type === 'history') owner.append(history);
            else if (item.type === 'command') addCommand(owner, item);
            else addSection(owner, item, tags);
        }
    }
    function eventDetails(group, row, labels) {
        if (row.status === 'refused') {
            group.append(labels.refused + ' ');
            return;
        }
        const isGiven = row.status === 'given' || row.status === 'external';
        if (row.status !== 'given') group.append(context.eventLabels[row.status] + ' ');
        // Keep recorded details without implying administration for an ineligible patient or an unknown status.
        const provider = isGiven ? labels.given : context.eventLabels.provider;
        const keys = ['provider', 'location', 'lot', 'product', 'dosage'];
        if (!isGiven && keys.some(key => (row[key] ?? '') !== '')) group.append('\u00b7 ');
        for (const key of keys) {
            const value = row[key] ?? '';
            if (!isGiven && value === '') continue;
            const label = key === 'provider' ? provider : labels[key];
            group.append(label + ' ' + value + ' ');
        }
    }
    function report(entries) {
        if (!Array.isArray(entries)) throw new Error('Unavailable injection history');
        const labels = program.historyLabels;
        for (const key of ['title', 'date', 'weeks', 'refused', 'given', 'location', 'lot', 'product', 'dosage', 'reason']) {
            if (!labels?.[key]?.trim()) throw new Error('Missing event label');
        }
        const list = document.createDocumentFragment();
        const seen = new Set();
        const spacing = ' \u00a0 \u00a0 \u00a0 ';
        entries.forEach((row, index) => {
            const id = String(row.id);
            if (!/^[1-9]\d*$/.test(id) || seen.has(id) || !['given', 'refused', 'external', 'ineligible', 'unknown'].includes(row.status)
                    || typeof row.date !== 'string' || !row.date) throw new Error('Invalid injection');
            seen.add(id);
            const group = make('fieldset');
            group.append(make('legend', labels.title + ' ' + (index + 1) + spacing +
                labels.date + ' ' + row.date + spacing + labels.weeks + ' ' + (row.weeks ?? 'Unknown')));
            eventDetails(group, row, labels);
            if (active && allowed.has('delete')) {
                const remove = command(program.commands.delete, () => removeEvent(row, remove));
                remove.className = 'event-delete';
                remove.setAttribute('aria-label', program.commands.delete + ' injection ' + (index + 1) + ', ' + row.date);
                group.append(remove);
            }
            if (row.status === 'given' || row.status === 'external' || row.reason) group.append(make('br'), labels.reason + ' ' + (row.reason ?? ''));
            list.append(group);
        });
        history.replaceChildren(list);
    }
    // A popup can notify the parent while an earlier refresh is in flight. Only the
    // newest response may replace the list. The parent answers stay mounted.
    let generation = 0;
    async function refresh() {
        const current = ++generation;
        try {
            const url = related('form/RhInjectionDisplay');
            url.searchParams.set('id', pregnancy.id);
            url.searchParams.set('format', 'native');
            const response = await fetch(url, {credentials: 'same-origin', cache: 'no-store', redirect: 'error',
                headers: {Accept: 'application/json'}});
            if (!response.ok) throw new Error('Unavailable');
            const entries = await response.json();
            if (current === generation) report(entries);
        } catch {
            if (current !== generation) return;
            // Preserve the last known entries, but prevent decisions based on stale records.
            for (const control of history.querySelectorAll('.event-delete')) control.disabled = true;
            error('The injection history may be out of date. Reopen the record before making further changes.');
        }
    }
    async function removeEvent(row, control) {
        if (!permits('delete') || control.disabled || !active || !history.contains(control)) return;
        if (!confirm('Delete the injection recorded on ' + row.date + '?')) return;
        control.disabled = true;
        try {
            const token = form.elements.namedItem('CSRF-TOKEN')?.value;
            const editor = form.elements.namedItem('structuredEditor')?.value;
            if (!token || !editor) throw new Error('Missing session');
            const data = new URLSearchParams({'CSRF-TOKEN': token, id: row.id, demographic_no: String(patient),
                prevention: 'RH', prevDate: row.date, delete: 'delete', workflowId: pregnancy.id, formId: String(source),
                nativeBaseline: baseline, structuredEditor: editor});
            const result = await fetch(new URL('prevention/AddPrevention', rootUrl), {method: 'POST',
                credentials: 'same-origin', headers: {'CSRF-TOKEN': token, 'X-Requested-With': 'XMLHttpRequest'},
                body: data, redirect: 'error'});
            if (!result.ok) throw new Error('Declined');
            await refresh();
        } catch {
            error('Could not confirm deletion. Check the injection list before repeating the request.');
        }
    }
    if (screen === 'history') {
        form.addEventListener('submit', event => event.preventDefault());
        section.append(history);
        report(context.injections);
        return;
    }
    render(program.panels[injection ? 1 : 0], section);
    function bindCaptions() {
        // Bind visible captions to the generated controls without changing the legacy spacing.
        for (const [key, node] of controls) {
            let previous = node.previousElementSibling;
            if (key === program.providerOverride.key) previous = previous?.previousElementSibling;
            if (previous?.matches('label') && key !== program.providerOverride.show) {
                previous.htmlFor = node.id;
                if (!context.names?.[key]) node.setAttribute('aria-label', previous.textContent.trim());
            }
            if (node.type === 'radio') node.setAttribute('aria-label', node.value);
            if (program.dates.includes(key)) {
                section.querySelector('[data-target="' + key + '"]').setAttribute('aria-label', 'Set ' + node.getAttribute('aria-label'));
            }
        }
    }
    function bindInjection() {
        hidden('prevention', 'RH');
        if (!readOnly) {
            if (typeof context.submissionToken !== 'string' || !context.submissionToken.trim()) {
                throw new Error('Missing prevention submission');
            }
            hidden('carlosPreventionSubmission', context.submissionToken);
        }
        const other = program.providerOverride;
        const provider = controls.get(other.key);
        const name = controls.get(other.show);
        const update = focus => {
            name.hidden = provider.value !== other.value;
            name.disabled = readOnly || name.hidden;
            name.required = !name.disabled;
            if (!name.hidden && focus) name.focus();
        };
        update(false);
        provider.addEventListener('change', () => update(true));
        controls.get('prevDate').required = true;
        controls.get('given').required = true;
        controls.get('reason_check').required = true;
        const reasonOther = controls.get('reasonOtherText');
        const requireReason = () => {
            reasonOther.required = form.elements.namedItem('reason_check').value === program.reasonValues.at(-1);
        };
        for (const radio of form.querySelectorAll('[name=reason_check]')) radio.addEventListener('change', requireReason);
        requireReason();
    }
    function bindPregnancy() {
        for (const pair of program.choicePairs) {
            const caption = controls.get(pair[1]).nextElementSibling;
            for (const key of pair) {
                const checkbox = controls.get(key);
                if (caption?.matches('label')) {
                    const answer = checkbox.nextSibling?.textContent.trim();
                    checkbox.setAttribute('aria-label', caption.textContent.trim() + ' ' + answer);
                }
                checkbox.addEventListener('change', () => {
                    const other = pair.find(k => k !== key);
                    if (permits('save') && checkbox.checked && controls.get(other).checked) {
                        controls.get(other).checked = false;
                        changed.add(other);
                    }
                });
            }
        }
        if (active) {
            report(context.injections);
            if (!readOnly) window.refreshInfo = refresh;
        }
    }
    bindCaptions();
    hidden('demographic_no', patient);
    if (!readOnly) hidden('nativeBaseline', baseline);
    hidden('formId', source);
    if (active) hidden('workflowId', pregnancy.id);
    if (injection) bindInjection();
    else bindPregnancy();
    if (readOnly) NativeAnswerText.watchHistory(section);
    window.addEventListener('beforeprint', () => NativeAnswerText.beforePrint(section));
    window.addEventListener('afterprint', () => NativeAnswerText.afterPrint(section));

    const payloadName = injection ? 'reason' : 'nativePatch';
    const payload = readOnly ? null : hidden(payloadName, '');
    let posting = false;
    function validDates(event) {
        for (const key of program.dates) {
            const input = controls.get(key);
            if (input && (changed.has(key) || injection) && !validDate(key, input.value)) {
                event.preventDefault();
                error('Enter a valid date (YYYY-MM-DD).');
                input.focus();
                return false;
            }
        }
        return true;
    }
    form.addEventListener('submit', event => {
        if (event.defaultPrevented || posting || !permits(injection ? 'inject' : 'save')) {
            event.preventDefault();
            return;
        }
        if (!validDates(event)) return;
        if (injection) {
            const choice = form.elements.namedItem('reason_check').value;
            payload.value = choice === program.reasonValues.at(-1) ? controls.get('reasonOtherText').value : choice;
        } else {
            const delta = Object.create(null);
            for (const key of changed) {
                const el = controls.get(key);
                delta[key] = el.type === 'checkbox' ? el.checked : el.value;
            }
            payload.value = JSON.stringify(delta);
        }
        posting = true;
        // Use the normal submit path, including the CARLOS request token and any host validation.
        window.setTimeout(() => { if (event.defaultPrevented) posting = false; }, 0);
    }, {capture: true});
});
