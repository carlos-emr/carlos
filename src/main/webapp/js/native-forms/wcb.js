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

/** BC billing owns all lookup destinations, calendar editing and disposition of new reports. */
SpecializedViews.register('bc-wcb', ({form, model, context, record, readOnly, sheet, status}) => {
    const {layout, claims, employers, locations, provider, user, today, fromBilling, serviceLocation, hideToBill} = context.wcb;
    const {geometry, accessibleNames, textCounters, patient, source, controller} = context;
    const controls = new Map();
    const host = new URL(form.action);
    const billingPath = '/billing/CA/BC/formwcb';
    if (host.origin !== location.origin || !host.pathname.endsWith(billingPath) ||
            !Array.isArray(locations) || !locations.length || readOnly !== (source > 0)) {
        throw new Error('Invalid WCB editor');
    }
    const base = host.pathname.slice(0, -billingPath.length);
    const lookups = new Map([
        ['w_feeitem', ['BillingFeeItem', 575]], ['w_extrafeeitem', ['BillingFeeItem', 575]],
        ['w_icd9', ['Icd9', 575]], ['w_bp', ['BodyPart', 650]], ['w_noi', ['NatureInjury', 800]]
    ]);
    const notice = message => {
        status.textContent = message;
        status.hidden = false;
        status.classList.replace('alert-info', 'alert-danger');
    };
    const calendar = new NativeCalendar(today, notice);
    const make = name => document.createElement(name);
    const button = (title, callback) => {
        const node = make('button');
        node.type = 'button';
        node.textContent = title;
        node.addEventListener('click', callback);
        return node;
    };
    const field = key => {
        const control = controls.get(key);
        if (!control) throw new Error('Missing WCB control');
        return control;
    };
    form.name = 'WCBForm';
    sheet.dataset.form = 'bc-wcb';
    const metadata = {
        demographic_no: patient, wcbFormId: source, w_servicelocation: serviceLocation,
        demographic_name: [record.w_lname, record.w_fname].join(' '), appointment_no: 0, appointment_date: today,
        method: 'save', providerview: provider, apptProvider_no: provider, user_no: user, billForm: 'GP',
        billRegion: 'BC', bNewForm: 1, status: 't', fromBilling: fromBilling ? 'true' : ''
    };
    for (const [name, value] of Object.entries(metadata)) {
        const input = make('input');
        input.type = 'hidden';
        input.name = name;
        input.value = value;
        form.append(input);
    }

    function lookup(key) {
        if (readOnly) return;
        const [service, width] = lookups.get(key);
        const url = new URL(base + '/billing/CA/BC/support/' + service, location.origin);
        url.search = new URLSearchParams({form: form.name, field: key, searchStr: field(key).value});
        const popup = window.open(url, key, 'width=' + width + ',height=400,scrollbars=yes,resizable=yes');
        if (!popup) return notice('The lookup was blocked. Allow pop-ups and try again.');
        popup.focus();
    }

    function choices(title, rows, caption) {
        if (readOnly) return;
        const dialog = make('dialog');
        dialog.className = 'wcb-choices';
        dialog.setAttribute('aria-label', title);
        const heading = make('h2');
        heading.textContent = title;
        dialog.append(heading);
        for (const row of rows) {
            const pick = button(caption(row), () => {
                // Validate the entire selection before altering an answer.
                for (const [key, value] of Object.entries(row)) {
                    const spec = model.fields.get(key);
                    if (!spec || spec.readOnly || field(key).disabled || typeof value !== 'string' ||
                            value.length > spec.maxlength ||
                            spec.type === 'select' && !locations.some(item => item.code === value) ||
                            spec.valueType === 'date' && value && !NativeCalendar.valid(value, spec)) {
                        dialog.close();
                        return notice('A previous value is not supported by this form. Existing answers were retained.');
                    }
                }
                for (const [key, value] of Object.entries(row)) field(key).value = value;
                dialog.close();
            });
            pick.className = 'btn btn-outline-primary text-start w-100 mb-1';
            dialog.append(pick);
        }
        const close = button('Cancel', () => dialog.close());
        close.className = 'btn btn-secondary mt-2';
        dialog.append(close);
        document.body.append(dialog);
        dialog.addEventListener('close', () => dialog.remove(), {once: true});
        dialog.showModal();
    }

    // Focus moves on mousedown, including the compatibility mouse events generated by a tap.
    // Keep the current layout until release so the same control receives both halves of a click.
    function onStableBlur(control, refresh) {
        let pressed = false;
        sheet.addEventListener('mousedown', event => {
            if (event.button !== 0 || document.activeElement !== control || event.target === control) return;
            pressed = true;
            const press = new AbortController();
            const release = event => {
                // Disabled targets can suppress mouseup. Keep all other targets stable through it.
                if (event.type === 'pointerup' && !event.target.closest?.(':disabled')) return;
                press.abort();
                pressed = false;
                if (document.activeElement !== control) refresh();
            };
            for (const type of ['pointerup', 'mouseup', 'pointercancel', 'dragend', 'blur']) {
                window.addEventListener(type, release, {signal: press.signal, capture: type !== 'blur'});
            }
        });
        control.addEventListener('blur', () => {
            if (!pressed) refresh();
        });
    }

    function configureCounter(control, key) {
        const {characters} = textCounters[key];
        const counter = make('output');
        counter.className = 'wcb-counter';
        counter.htmlFor.add(control.id);
        const refresh = () => {
            counter.textContent = control.value.length + ' / ' + characters;
            counter.hidden = control.value.length <= characters && document.activeElement !== control;
        };
        control.addEventListener('input', refresh);
        control.addEventListener('focus', refresh);
        onStableBlur(control, refresh);
        counter.hidden = true;
        return counter;
    }

    function applyAnswer(key, node, spec) {
        const {type, valueType} = spec;
        const answer = record[key] ?? '';
        if (type === 'select') {
            for (const {code, label} of locations) node.add(new Option(label, code));
            if (![...node.options].some(option => option.value === answer)) node.add(new Option(answer, answer));
        }
        node.value = valueType === 'date' ? answer.replaceAll('/', '-') : answer;
        if (spec.size) node.size = spec.size;
        if (spec.cols) node.cols = spec.cols;
        if (spec.rows) node.rows = spec.rows;
        if (spec.maxlength && type !== 'textarea') node.maxLength = spec.maxlength;
        if (valueType === 'date' || spec.readOnly || readOnly) node.readOnly = true;
    }
    function bindEditor(key, node, valueType) {
        if (valueType === 'date') {
            node.addEventListener('keydown', event => {
                if (event.key === 'Delete' || event.key === 'Backspace') {
                    event.preventDefault();
                    node.value = '';
                }
            });
            if (['w_workdate', 'w_estimatedate'].includes(key)) node.addEventListener('click', () => { node.value = ''; });
        }
        if (lookups.has(key)) node.addEventListener('keydown', event => {
            if (event.key === 'Enter' && !event.isComposing) {
                event.preventDefault();
                lookup(key);
            }
        });
    }
    function input(key) {
        const spec = model.fields.get(key);
        if (!spec || controls.has(key) || !accessibleNames[key]) throw new Error('Incompatible WCB field');
        const {type, valueType} = spec;
        const flag = ['radio', 'checkbox'].includes(type);
        const node = make(['select', 'textarea'].includes(type) ? type : 'input');
        const group = layout.groups[key];
        node.id = 'item-' + key;
        node.name = group?.name ?? key;
        node.setAttribute('aria-label', accessibleNames[key]);
        controls.set(key, node);
        if (node instanceof HTMLInputElement) node.type = type;
        if (flag) {
            node.value = group?.value ?? '1';
            node.checked = record[key] === true;
        } else {
            applyAnswer(key, node, spec);
        }
        if (readOnly && (flag || type === 'select')) node.disabled = true;
        if (!readOnly) bindEditor(key, node, valueType);
        return node;
    }

    function dateTool(key) {
        const tool = button('', () => {
            const control = field(key);
            calendar.open({value: control.value, bounds: model.fields.get(key), apply: value => { control.value = value; }});
        });
        tool.className = 'wcb-date';
        tool.dataset.target = key;
        tool.setAttribute('aria-label', 'Choose date for ' + accessibleNames[key]);
        tool.disabled = readOnly;
        const image = make('img');
        image.src = base + '/images/cal.gif';
        image.alt = 'Calendar';
        tool.append(image);
        return tool;
    }

    // Same finite geometry vocabulary as the generic renderer. Never interpret markup or event code.
    const tags = new Set(['table', 'tbody', 'tr', 'td', 'b', 'br', 'span', 'p', 'label', 'small']);
    const attributes = new Set(['height', 'width', 'align', 'valign', 'colspan', 'cellpadding', 'cellspacing', 'border']);
    function container(spec) {
        const node = make(spec.tag);
        if (spec.target) node.htmlFor = 'item-' + spec.target;
        for (const child of spec.items) {
            const part = build(child);
            node.append(part);
            if (!readOnly && textCounters[child.key]) node.append(configureCounter(part, child.key));
        }
        return node;
    }
    function build(spec) {
        if (typeof spec === 'string') return document.createTextNode(spec);
        let node;
        if (spec.kind === 'field') node = input(spec.key);
        else if (spec.kind === 'icon' && spec.icon === 'calendar') node = dateTool(spec.target);
        else if (spec.kind === 'element' && tags.has(spec.tag)) node = container(spec);
        else throw new Error('Unsupported WCB element');
        for (const [key, value] of Object.entries(spec.attrs ?? {})) {
            if (!attributes.has(key)) throw new Error('Invalid WCB decoration');
            node.setAttribute(key, value);
        }
        for (const name of spec.classes ?? []) node.classList.add('wc-' + name);
        return node;
    }
    for (const spec of geometry.pages[0].items) sheet.append(build(spec));
    if (controls.size !== model.fields.size) throw new Error('Incomplete WCB editor');

    const bind = (selector, values, activate) => {
        const nodes = sheet.querySelectorAll(selector);
        if (nodes.length !== values.length) throw new Error('Incomplete WCB controls');
        nodes.forEach((node, index) => activate(node, values[index]));
    };
    const asLink = (node, callback) => {
        if (readOnly) return;
        const action = button('', callback);
        action.className = 'wcb-lookup';
        while (node.firstChild) action.append(node.firstChild);
        node.replaceWith(action);
        return action;
    };
    bind('.wc-link', layout.lookups, (node, key) => {
        const link = asLink(node, () => lookup(key));
        link?.setAttribute('aria-label', 'Search for ' + accessibleNames[key]);
    });
    if (!readOnly) {
        const quick = sheet.querySelector('.wc-code');
        // Keep the caption without nesting the fee input's label inside the picker button.
        quick.replaceChildren(quick.textContent);
        asLink(quick, () => choices('WCB code', layout.fees.map(([code]) => ({w_feeitem: code})),
            row => layout.fees.find(pair => pair[0] === row.w_feeitem).join(' – ')));
        const employer = row => [row.w_empname, row.w_opaddress, row.w_opcity, row.w_emparea, row.w_empphone].filter(Boolean).join(' ');
        if (employers.length) asLink(field('w_empname').labels[0], () => choices('Previous employers', employers, employer));
        if (claims.length) asLink(field('w_wcbno').labels[0], () => choices('Previous claims', claims,
            row => [row.w_wcbno, row.w_doi, row.w_empname].filter(Boolean).join(' – ')));
    }
    const needed = field('formNeeded');
    const billingReport = readOnly && context.wcb.showReport === true;
    const visibility = () => bind('.wc-condition', layout.conditions, (node, key) => {
        const parent = field(key);
        node.hidden = !(needed.checked || billingReport) || (parent !== needed && !parent.checked);
    });
    function hasSavedAnswer(row) {
        return [...row.querySelectorAll('input, textarea, select')].some(control => {
            if (control.type === 'radio' || control.type === 'checkbox') return control.checked;
            return control.value !== '';
        });
    }
    // History can contain answers behind a cleared parent. Keep the recorded flags locked and
    // the default print unchanged. Reveal those answers in context without running billing logic.
    function offerSavedDetails() {
        const hidden = [];
        bind('.wc-condition', layout.conditions, (row, key) => {
            if (row.hidden) hidden.push({row, parent: field(key), saved: hasSavedAnswer(row)});
        });
        if (!hidden.some(item => item.saved)) return;
        const details = hidden.filter(item => item.parent === needed || item.parent.checked || item.saved);
        const show = 'Show saved details';
        const toggle = button(show, () => {
            const expand = toggle.getAttribute('aria-expanded') === 'false';
            for (const {row} of details) row.hidden = !expand;
            toggle.setAttribute('aria-expanded', String(expand));
            toggle.textContent = expand ? 'Restore report view' : show;
        });
        toggle.className = 'wcb-lookup';
        toggle.dataset.action = 'savedDetails';
        toggle.setAttribute('aria-expanded', 'false');
        toggle.title = 'Review and print saved answers without changing the report or billing.';
        needed.after(toggle);
    }
    visibility();
    if (readOnly) offerSavedDetails();
    else form.addEventListener('change', event => {
        if (event.target === needed && !event.target.checked &&
                !field('w_feeitem').value && field('w_extrafeeitem').value) {
            field('w_feeitem').value = field('w_extrafeeitem').value;
            field('w_extrafeeitem').value = '';
        }
        visibility();
    });
    const check = sheet.querySelector('.wc-alert-label');
    if (readOnly) {
        check.remove();
    } else {
        const inspect = make('input');
        inspect.type = 'button';
        inspect.value = '';
        inspect.title = check.textContent;
        inspect.setAttribute('aria-label', check.textContent);
        inspect.addEventListener('click', () => {
            const diagnosis = field('w_diagnosis');
            if (/[^\x20-\x7e]/.test(diagnosis.value)) {
                diagnosis.focus();
                window.alert('Diagnosis requires plain ASCII characters for WCB billing.');
            }
        });
        check.replaceWith(inspect);
    }
    bind('.wc-screen-only', layout.actions, (node, operation) => {
        if (controller.operations.includes(operation) && (readOnly || hideToBill && operation === 'saveandbill')) {
            if (node.nextSibling?.nodeType === Node.TEXT_NODE) node.nextSibling.remove();
            node.remove();
            return;
        }
        const btn = make('input');
        btn.value = node.textContent;
        btn.dataset.action = operation;
        if (controller.operations.includes(operation)) {
            btn.type = 'submit';
            btn.name = operation;
        } else {
            btn.type = 'button';
            if (operation === 'print') btn.addEventListener('click', () => window.print());
            else if (operation === 'cancel') btn.addEventListener('click', () => window.close());
            else throw new Error('Invalid WCB operation');
        }
        node.replaceWith(btn);
    });

    // A native textarea prints only its visible rows. Use flowing text on paper, including for Ctrl+P.
    const printed = new Map();
    window.addEventListener('beforeprint', () => {
        for (const control of controls.values()) {
            if (control.type !== 'textarea' && !(control.type === 'text' && control.scrollWidth > control.clientWidth)) continue;
            if (printed.has(control)) continue;
            const copy = make('span');
            copy.className = 'wcb-print-answer';
            copy.textContent = control.value;
            control.after(copy);
            printed.set(control, copy);
        }
    });
    window.addEventListener('afterprint', () => {
        for (const copy of printed.values()) copy.remove();
        printed.clear();
    });

    let submitted = false;
    const problem = (control, message) => {
        notice(message);
        if (control.offsetWidth) control.focus();
        window.alert(message);
    };
    function validateClaim() {
        if (!/^\d*$/.test(field('w_wcbno').value)) {
            return {node: field('w_wcbno'), message: 'Claim # has to be numeric.'};
        }
        for (const [key, node] of controls) {
            const spec = model.fields.get(key);
            const label = accessibleNames[key].trim().replace(/:$/, '');
            if (spec.maxlength && node.value.length > spec.maxlength) {
                return {node, message: label + ' must be no more than ' + spec.maxlength + ' characters. Your text has been retained.'};
            }
            if (layout.ascii.includes(key) && /[^\x20-\x7e\r\n]/.test(node.value)) {
                return {node, message: label + ' requires plain ASCII characters for WCB billing. Your text has been retained.'};
            }
            const date = spec.valueType === 'date' || key === 'w_dob';
            if (date && (node.value || ['w_servicedate', 'w_doi', 'w_dob'].includes(key)) && !NativeCalendar.valid(node.value, spec)) {
                return {node, message: key === 'w_dob' ? 'Check the birth date in this chart before saving.' :
                    'Choose a valid ' + label + ' before saving.'};
            }
        }
        return null;
    }
    form.addEventListener('submit', event => {
        if (submitted || readOnly || form.inert || !controller.operations.includes(event.submitter?.name)) {
            event.preventDefault();
            return;
        }
        const invalid = validateClaim();
        if (invalid) {
            event.preventDefault();
            problem(invalid.node, invalid.message);
            return;
        }
        status.hidden = true;
        submitted = true;
    });
});
