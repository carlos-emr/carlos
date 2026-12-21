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

// The server supplies complete field labels and the positions of any repeatable defaults.
// No answer values or language-dependent guesses enter the disclosure dialog.
class NativePrintDisclosure {
    static validate(context) {
        const {printOmissions: labels, printDisclosure: notice, printCorrectionUnavailable: blocked} = context;
        if (labels === undefined && notice === undefined && blocked === undefined) return;
        if (!Array.isArray(labels) || labels.length > 10000 ||
                labels.some(label => typeof label !== 'string' || !label.trim() || label.length > 8192))
            throw new Error('Invalid print coverage');
        if (blocked !== undefined && typeof blocked !== 'boolean') throw new Error('Invalid print status');
        if (notice === undefined && !blocked) return; // Older responses contain a flat list.
        const keys = ['title', 'detail', 'caption', 'cancel', 'proceed', 'unavailable', 'reason'];
        if (!keys.every(key => typeof notice?.[key] === 'string' && notice[key].trim() && notice[key].length <= 1024))
            throw new Error('Invalid print notice');
        const indexes = notice.indexes;
        if (!Array.isArray(indexes) || indexes.length > labels.length ||
                indexes.some((n, i) => !Number.isInteger(n) || n < 0 || n >= labels.length || (i && n <= indexes[i - 1])))
            throw new Error('Invalid print disclosure group');
    }

    static refresh(context, result) {
        NativePrintDisclosure.validate(result);
        if (Object.hasOwn(result, 'printOmissions')) {
            for (const key of ['printOmissions', 'printDisclosure', 'printCorrectionUnavailable']) {
                context[key] = result[key];
            }
        } else if (Object.hasOwn(context, 'printOmissions')) {
            // The save is still confirmed, but never reuse stale print coverage.
            delete result.printUrl;
        }
    }

    static review(context, print) {
        const {printOmissions: labels, printDisclosure: notice, printCorrectionUnavailable: blocked} = context;
        if (!blocked && !labels?.length) return print();
        const title = blocked ? notice.unavailable : notice?.title ?? 'Some answers will not appear in the report';
        const box = makeDialog('print-coverage', title);
        if (blocked) box.append(element('p', null, notice.reason));
        if (labels.length) {
            box.append(element('p', null, notice?.detail ??
                'The following answers are saved in the chart. The official print template has no space for them.'));
            this.#answers(box, labels, notice);
        }
        const footer = element('footer');
        footer.append(makeButton(notice?.cancel ?? 'Cancel', null, () => box.close()));
        if (!blocked) footer.append(makeButton(notice?.proceed ?? 'Continue to print', 'print', () => {
            box.close();
            print();
        }));
        box.append(footer);
        box.showModal();
    }

    static #answers(box, labels, notice) {
        const grouped = new Set(notice?.indexes);
        const primary = element('ul');
        const defaults = element('ul');
        labels.forEach((label, index) => {
            const list = grouped.size > 1 && grouped.has(index) ? defaults : primary;
            list.append(element('li', null, label));
        });
        if (primary.childElementCount) box.append(primary);
        if (defaults.childElementCount) {
            const details = element('details');
            details.append(element('summary', null, notice.caption + ' (' + grouped.size + ')'), defaults);
            box.append(details);
        }
    }
}

// Only host-authorized application paths are used for chart data, never
// URLs embedded in definitions. POST via XHR uses the CARLOS CSRF interceptor.
class NativeTools {
    constructor(form, changes, message) {
        this.form = form;
        this.changes = changes;
        this.view = changes.view;
        this.context = this.view.model.context;
        this.message = message;
        this.uncertainMeasurements = new Map();
        this.calendar = new NativeCalendar(this.context.today, message);
        const ctx = this.context;
        if (ctx.observations) this.observations = new NativeObservations(this);
        this.#checkReports(ctx);
        this.#checkLinks(ctx);
        if ((ctx.measurementsUrl || ctx.importUrl) && String(ctx.demographicNo) !== form.elements.namedItem('demographic_no').value)
            throw new Error('Invalid measurement context');
        this.ageIndex = NativeTools.ageUnitIndex(ctx.initialAgeUnit);
        this.showAge();
        this.shortcuts();
        this.imports();
        if (ctx.timing) this.timing = new NativeTiming(this, ctx.timing);
        if (ctx.providerTarget || ctx.providerLookupUrl || ctx.syncTargets || ctx.syncTargetsByPage || ctx.demographicSync)
            this.directory = new NativeDirectory(this);
        if (ctx.referralUrl) {
            if (!this.view.geometry?.referral) throw new Error('Unbound referral service');
            if (!this.view.readOnly) this.referral = new NativeReferral(this, this.view.geometry.referral);
        }
    }
    #checkReports(ctx) {
        this.reportKeys = new Set(['printUrl']);
        if (ctx.fullReportUrl) this.reportKeys.add('fullReportUrl');
        NativePrintDisclosure.validate(ctx);
        const graphs = ctx.graphs ?? [];
        if (!Array.isArray(graphs) || graphs.length > 32) throw new Error('Invalid graph list');
        for (const {label, urlKey} of graphs) {
            if (typeof label !== 'string' || !label.trim() || label.length > 256 ||
                    typeof urlKey !== 'string' || !/^[A-Za-z][A-Za-z0-9]{0,63}Url$/.test(urlKey) ||
                    this.reportKeys.has(urlKey) || ['notesUrl', 'measurementsUrl', 'importUrl', 'aboutUrl'].includes(urlKey))
                throw new Error('Invalid graph binding');
            this.reportKeys.add(urlKey);
        }
        for (const key of ['notesUrl', 'measurementsUrl', 'importUrl', ...this.reportKeys]) {
            if (ctx[key]) NativeTools.local(ctx[key]);
        }
        if (ctx.printPages) {
            const {submitMethod, pageKeys} = ctx.printDialog ?? {};
            const reserved = new Set(['method', 'demographicNo', 'formId', 'CSRF-TOKEN', 'action', 'requestSubmit', 'elements']);
            const token = key => typeof key === 'string' && /^[A-Za-z][A-Za-z0-9_-]{0,63}$/.test(key);
            if (!token(submitMethod) || !Array.isArray(pageKeys) || pageKeys.length !== ctx.pageUrls?.length ||
                    new Set(pageKeys).size !== pageKeys.length || pageKeys.some(key => !token(key) || reserved.has(key)))
                throw new Error('Invalid print selection');
        }
    }
    #checkLinks(ctx) {
        if (Object.hasOwn(ctx, 'plannerUrl')) NativeTools.local(ctx.plannerUrl);
        if (ctx.aboutUrl) {
            const link = new URL(ctx.aboutUrl);
            if (link.protocol !== 'https:' || link.username || link.password || link.search || link.hash)
                throw new Error('Invalid information link');
        }
        if (ctx.geometry?.navigation?.mode === 'variant') {
            for (const key of ['alternateUrl', 'consultationUrl']) if (ctx[key]) NativeTools.local(ctx[key]);
        } else if (ctx.pageNumber !== undefined) {
            const pages = this.view.panels.length;
            if (!Number.isSafeInteger(ctx.pageNumber) || ctx.pageNumber < 1 || ctx.pageNumber > pages ||
                    !Array.isArray(ctx.pageUrls) || ![pages, pages + 1].includes(ctx.pageUrls.length))
                throw new Error('Invalid page route');
            ctx.pageUrls.forEach(NativeTools.local);
        }
    }
    static local(path) {
        if (typeof path !== 'string' || !/^\/(?!\/)/.test(path) || /[\\\s]/.test(path) ||
            new URL(path, location.origin).origin !== location.origin) throw new Error('Invalid local route');
        return path;
    }
    static post(url, params, autosave = false) {
        return NativeTools.request(url, params, {autosave});
    }
    // A committed in-place save must reload its revision, even on a newly opened form.
    // Only the existing chart route belongs in history. Never copy the draft or editor token.
    static updateSavedLocation(form, {endpoint, formId} = {}) {
        try {
            const route = NativeTools.local(endpoint ?? form.getAttribute('action'));
            if (!route.endsWith('/form/formname')) throw new Error('Invalid save endpoint');
            const url = new URL('forwardname', location.origin + route);
            for (const name of ['form_link', 'demographic_no', 'formId', 'appointmentNo']) {
                const input = form.elements.namedItem(name);
                // The encounter chart uses zero when the visit has no appointment.
                if (name === 'appointmentNo' && (!input?.value || input.value === '0')) continue;
                if (!input?.value || name !== 'form_link' && !/^[1-9]\d*$/.test(input.value))
                    throw new Error('Invalid saved chart reference');
                url.searchParams.set(name, input.value);
            }
            if (formId !== undefined && url.searchParams.get('formId') !== String(formId))
                throw new Error('Saved revision mismatch');
            history.replaceState(formId === undefined ? null : {formId}, '', url);
            return '';
        } catch {
            return ' Reload could open an older revision. Reopen the saved form from the chart.';
        }
    }
    static request(url, params, {autosave = false, pdf = false, manual = false}) {
        return new Promise((resolve, reject) => {
            const request = new XMLHttpRequest();
            request.open('POST', NativeTools.local(url));
            request.timeout = 60000;
            request.setRequestHeader('Content-Type', 'application/x-www-form-urlencoded;charset=UTF-8');
            if (manual) request.setRequestHeader('X-Native-Manual', '1');
            if (pdf) request.responseType = 'blob';
            if (autosave) request.setRequestHeader('X-Native-Autosave', '1');
            request.onload = () => {
                // A PDF rendering failure can follow a committed save. Keep its receipt headers.
                if (pdf || manual) return resolve(request);
                if (request.status !== 200) return reject(new Error('Request rejected'));
                try {
                    const data = JSON.parse(request.responseText);
                    if (!data || typeof data !== 'object' || Array.isArray(data)) throw new Error('Missing result');
                    resolve(data);
                } catch {
                    reject(new Error('Invalid server response'));
                }
            };
            request.onerror = request.onabort = request.ontimeout = () => reject(new Error('Request failed'));
            request.send(new URLSearchParams(params).toString());
        });
    }
    static today() {
        const now = new Date();
        return new Date(now.valueOf() - now.getTimezoneOffset() * 60000).toISOString().slice(0, 10);
    }
    // Evaluate the current clinic day at entry, including when a form stays open overnight.
    clinicDay() {
        const {clinicTimeZone, today} = this.context;
        if (!clinicTimeZone) return today || NativeTools.today();
        const formatter = new Intl.DateTimeFormat('en-CA', {
            timeZone: clinicTimeZone, year: 'numeric', month: '2-digit', day: '2-digit'
        });
        const parts = Object.fromEntries(formatter.formatToParts(new Date()).map(part => [part.type, part.value]));
        return [parts.year, parts.month, parts.day].join('-');
    }
    static ageUnitIndex(unit = 'day') {
        const index = ['day', 'week', 'month', 'year'].indexOf(unit);
        if (index < 0) throw new Error('Invalid age unit');
        return index;
    }
    // Same completed civil units as CivilAgeCalculator. Use date-only UTC
    // arithmetic to keep days stable at daylight saving time boundaries.
    static age(birth, reference) {
        if (!birth || !reference || Definition.calendarDate(birth) !== birth ||
                Definition.calendarDate(reference) !== reference || reference < birth) return null;
        const days = (Date.parse(reference) - Date.parse(birth)) / 86400000;
        const [y, m, d] = birth.split('-').map(Number);
        const [year, month, day] = reference.split('-').map(Number);
        const last = new Date(Date.UTC(year, month, 0)).getUTCDate();
        const months = (year - y) * 12 + month - m - (day < Math.min(d, last) ? 1 : 0);
        const labels = ['day', 'week', 'month', 'year'];
        return [days, Math.floor(days / 7), months, Math.floor(months / 12)]
            .map((n, index) => n + ' ' + labels[index] + (n === 1 ? '' : 's'));
    }
    showAge() {
        const values = NativeTools.age(this.context.birthDate, this.context.today);
        for (const node of this.form.querySelectorAll('.age-unit'))
            node[node.tagName === 'INPUT' ? 'value' : 'textContent'] = values?.[this.ageIndex] ?? this.context.age ?? 'N/A';
        this.ageIndex = (this.ageIndex + 1) % 4;
    }
    date(key, action) {
        if (!this.changes.editable(key)) return;
        const field = this.view.model.fields.get(key);
        const current = this.view.read(key);
        if (action === 'clear' || action === 'toggle' || action === 'today') {
            const setToday = action === 'today' || (action === 'toggle' && !current);
            this.changes.setText(key, setToday ? Definition.formatDate(this.clinicDay(), field) : '');
            return;
        }
        const stamp = this.timing?.dateTimes.has(key) ? NativeTiming.split(current) : null;
        this.calendar.open({
            value: stamp?.day ?? Definition.calendarDate(current, field),
            time: stamp?.clock,
            bounds: stamp ? NativeTiming.bounds : field,
            apply: (iso, time) => {
                if (this.changes.editable(key) && !this.form.inert)
                    this.changes.setText(key, Definition.formatDate(iso, field) + (stamp ? ' ' + time : ''));
            }
        });
    }
    shortcuts() {
        const {measurements = {}, toCentimetres = [], toKilograms = []} = this.context;
        const fields = this.view.model.fields;
        for (const key of [...toCentimetres, ...toKilograms, ...Object.keys(measurements)]) {
            if (fields.get(key)?.type !== 'text' || fields.get(key).readOnly) throw new Error('Invalid shortcut target');
        }
        for (const [key, field] of fields) {
            const measure = measurements[key];
            const weight = field.measurement === 'WT' || toKilograms.includes(key);
            const length = ['HT', 'HEAD'].includes(field.measurement) || toCentimetres.includes(key);
            if (!measure && !weight && !length) continue;
            for (const input of this.view.controls(key)) input.addEventListener('dblclick', () => {
                if (!this.changes.editable(key) || input.readOnly) return;
                if (measure) return this.openMeasurement(key, measure);
                this.convert(key, weight);
            });
        }
    }
    convert(key, weight, growth = false) {
        const raw = this.view.read(key).trim();
        let result;
        if (weight) {
            if (!NativeChanges.decimal(raw, {}) || Number(raw) < 0) return window.alert('Enter a value in pounds.');
            result = Math.round(Number(raw) * 0.4536 * 10) / 10;
        } else if (growth && /^\d+(?:\.\d+)?"$/.test(raw)) {
            result = Math.round(Number(raw.slice(0, -1)) * 2.54 * 10) / 10;
        } else {
            const parts = /^(\d+)'(\d+(?:\.\d+)?)?"?$/.exec(raw);
            if (!parts || Number(parts[2]) >= 12) return window.alert("Enter height in feet'inches format.");
            result = Math.round((Number(parts[1]) * 30.48 + Number(parts[2] ?? 0) * 2.54) * 10) / 10;
        }
        if (!Number.isFinite(result) || (growth && (result <= 0 ||
                String(result).length > this.view.model.fields.get(key).maxlength)))
            return window.alert('Enter a valid measurement.');
        if (window.confirm('Change ' + raw + (weight ? ' pounds' : '') + ' to ' + result + (weight ? ' kg?' : ' cm?')))
            this.changes.setText(key, String(result));
    }
    introduction() {
        const rows = this.context.introduction;
        if (!Array.isArray(rows) || !rows.length || !rows.every(({kind, text}) =>
            ['h2', 'p', 'li'].includes(kind) && typeof text === 'string' && text.trim()))
            return window.alert('The introduction is unavailable.');
        const box = makeDialog('introduction', 'About');
        let list = null;
        for (const {kind, text} of rows) {
            if (kind === 'li') {
                if (!list) {
                    list = element('ul');
                    box.append(list);
                }
                list.append(element('li', null, text));
            } else {
                list = null;
                box.append(element(kind, null, text));
            }
        }
        const footer = element('footer');
        footer.append(makeButton('Close', null, () => box.close()));
        box.append(footer);
        box.showModal();
    }
    help(node) {
        if (node.reference) {
            const links = this.context.referenceLinks;
            if (links && Object.hasOwn(links, node.reference)) {
                const url = new URL(links[node.reference]);
                if (url.protocol !== 'https:' || url.username || url.password || url.hash || url.search)
                    throw new Error('Invalid clinical reference');
                return this.popup(url.href, true);
            }
            return window.alert('The historical reference is unavailable. Consult the current clinical guidance.');
        }
        if (node.notes) return this.popup(this.context.notesUrl);
        return this.openMeasurement(node.target, this.view.model.fields.get(node.target).measurement);
    }
    popup(url, external = false, features) {
        if (!url) return window.alert('This reference is unavailable. Please contact support.');
        if (external) return window.open(url, '_blank', 'noopener,noreferrer');
        const opened = window.open(NativeTools.local(url), '_blank', features);
        if (!opened) return window.alert('The window was blocked. Allow pop-ups for this site and try again.');
        opened.opener = null;
    }
    report(key) {
        if (NativeChartRefresh.blocksReport(this.context, this.changes.pending.size)) return;
        if (!this.reportKeys.has(key)) return window.alert('Report unavailable.');
        const url = this.context[key];
        if (!url) return window.alert('Save and reopen this record to view the report.');
        if (key !== 'printUrl') return this.popup(url);
        const print = () => this.context.printPages ? this.printPages(url) : this.popup(url);
        return NativePrintDisclosure.review(this.context, print);
    }
    printPages(url) {
        const {title = 'Print', reminder, selectAll = 'All pages'} = this.context.printDialog ?? {};
        const box = makeDialog('print-pages', title);
        if (reminder) box.append(element('p', null, reminder));
        const target = element('form');
        target.method = 'post';
        target.target = '_blank';
        target.action = NativeTools.local(url);
        const add = (name, value) => {
            const node = element('input');
            node.type = 'hidden';
            node.name = name;
            node.value = value;
            target.append(node);
        };
        add('method', this.context.printDialog.submitMethod);
        add('formId', this.form.elements.namedItem('formId').value);
        add('demographicNo', this.form.elements.namedItem('demographic_no').value);
        const choice = (text, name) => {
            const label = element('label');
            const node = element('input');
            node.type = 'checkbox';
            node.className = 'form-check-input';
            if (name) {
                node.name = name;
                node.value = 'true';
            }
            label.append(node, ' ', text);
            target.append(label);
            return node;
        };
        const all = choice(selectAll);
        const pages = this.context.pageUrls.map((_, i) =>
            choice(this.context.pageLabels?.[i] ?? 'Page ' + (i + 1), this.context.printDialog.pageKeys[i]));
        all.addEventListener('change', () => pages.forEach(p => {p.checked = all.checked;}));
        for (const page of pages) page.addEventListener('change', () => {all.checked = pages.every(p => p.checked);});
        const footer = element('footer');
        footer.append(makeButton('Cancel', null, () => box.close()), makeButton('Print', 'print', () => {
            if (!pages.some(p => p.checked)) return window.alert('Choose at least one page.');
            const csrf = this.form.elements.namedItem('CSRF-TOKEN');
            if (csrf && !target.elements.namedItem('CSRF-TOKEN')) add('CSRF-TOKEN', csrf.value);
            target.requestSubmit();
            box.close();
        }));
        box.append(target, footer);
        box.showModal();
    }
    async chartText({method, note, issueType, singleLine, noteType = issueType}) {
        if (!method) return note;
        const {importUrl, demographicNo} = this.context;
        const params = {method, demographicNo};
        if (issueType) params.issueType = issueType;
        const result = await NativeTools.post(importUrl, params);
        if (typeof result.note !== 'string' || (noteType && result.noteType !== noteType))
            throw new Error('Invalid chart section');
        // Match CARLOS' single-line consultation paste preference without evaluating note content.
        return singleLine ? result.note.replace(/[ \r\n]+/g, ' ').replace(/^ /, '') : result.note;
    }
    imports() {
        const {imports = {}, importUrl} = this.context;
        for (const [key, options] of Object.entries(imports)) {
            if (this.view.model.fields.get(key)?.type !== 'textarea' || !Array.isArray(options))
                throw new Error('Invalid import destination');
            const actions = element('div', 'native-imports');
            for (const option of options) {
                const {label, note, method, issueType, singleLine, noteType} = option;
                if (!label || (method && !importUrl) || (Boolean(method) === (typeof note === 'string')) ||
                        (issueType !== undefined && (!method || typeof issueType !== 'string' || !issueType)) ||
                        (noteType !== undefined && (!method || issueType || typeof noteType !== 'string' || !noteType)) ||
                        (singleLine !== undefined && typeof singleLine !== 'boolean'))
                    throw new Error('Invalid import option');
                const button = makeButton(label, null, async () => {
                    if (!this.changes.editable(key) || this.form.inert) return;
                    const box = makeDialog('importing', label);
                    box.append(element('p', null, 'Retrieving chart information…'));
                    box.showModal();
                    try {
                        const text = await this.chartText(option);
                        if (!box.open) return;
                        if (this.form.inert || !this.changes.editable(key))
                            return this.message('The form is no longer editable. No changes were made.', true);
                        if (!text.trim()) return this.message('No matching chart information was found.');
                        const prior = this.view.read(key);
                        const separator = prior && !prior.endsWith('\n') ? '\n' : '';
                        const result = prior + separator + text.replace(/\r\n?/g, '\n');
                        const limit = this.view.model.fields.get(key).maxlength;
                        // Check the complete value before assigning. Sparse JSON patches use LF.
                        if ((limit && result.length > limit) || this.changes.exceedsTextLimit(key, result))
                            return this.message('The chart text would exceed the field size. No changes were made.', true);
                        this.changes.setText(key, result);
                    } catch {
                        this.message('Chart information could not be imported. Check your access and try again.', true);
                    } finally {
                        box.close();
                    }
                });
                button.dataset.import = key;
                button.disabled = !this.changes.editable(key);
                actions.append(button);
            }
            if (this.view.geometry) this.view.geometry.slot('imports', key, actions);
            else this.view.inputs.get(key).before(actions);
        }
    }
    // The chart endpoint does not expose an idempotency token. Keep an uncertain
    // write in this editor until a fresh chart read and explicit clinician review.
    async saveMeasurement(query, type, appointmentNo, known, params, editable) {
        const identity = JSON.stringify([type, appointmentNo, params.dateObserved, params.value, params.instruction]);
        const pending = this.uncertainMeasurements.get(identity);
        if (pending) {
            const latest = await NativeTools.post(query('getMeasurementsByType', {measurementType: type}), {});
            if (!editable()) return 'locked';
            const rows = Object.entries(latest);
            if (!rows.length || !rows.every(([id, row]) => id === '-1' ? row === 'No Results Found'
                    : typeof row?.dataField === 'string')) throw new Error('Cannot verify measurements');
            const found = rows.some(([id, row]) => !pending.has(id) && row.dataField === params.value
                && row.dateObservedLocal === params.dateObserved && row.measuringInstruction === params.instruction);
            if (found) {
                if (!window.confirm('A matching measurement is now on the chart. Use it without adding another?'))
                    return 'review';
                this.uncertainMeasurements.delete(identity);
                return 'matched';
            }
            if (!window.confirm('The chart does not yet show this measurement. Verify the chart before retrying. Retry this save?'))
                return 'review';
        }
        this.uncertainMeasurements.set(identity, pending ?? new Set(Object.keys(known)));
        const result = await NativeTools.post(query('saveMeasurement', {appointmentNo, type}), params);
        if (typeof result.success !== 'boolean') throw new Error('Unknown measurement result');
        // A definite rejection did not insert a row and can be retried normally.
        this.uncertainMeasurements.delete(identity);
        return result.success ? 'saved' : 'rejected';
    }
    openMeasurement(key, type) {
        return this.measure(key, type).catch(() => {
            window.alert('Unable to open measurements. Close any open dialog and try again.');
        });
    }
    static #measurementLabel(row, birthDate, when) {
        const age = NativeTools.age(birthDate, when);
        const ageText = age ? age.find((label, i) => Number.parseInt(label, 10) <= [7, 4, 12, Infinity][i]) : '';
        const ageSuffix = ageText ? ' - Age: ' + ageText : '';
        return row.dataField + ' ' + (row.measuringInstruction ?? '') + (when ? ' (' + when + ageSuffix + ')' : '');
    }
    async measure(key, type) {
        const {measurementsUrl, demographicNo, appointmentNo = 0, birthDate} = this.context;
        const kinds = {
            WT: ['Weight', 'in kg'], HT: ['Height', 'in cm'], HEAD: ['Head circumference', 'in cm'],
            BP: ['Blood pressure', ''], HR: ['Heart rate', 'in BPM']
        };
        if (!Object.hasOwn(kinds, type) || !measurementsUrl)
            return window.alert('Measurements are unavailable. Please contact support.');
        const [name, units] = kinds[type];
        const box = makeDialog('measurements', name);
        const notice = element('p', 'text-body-secondary', 'Loading measurements…');
        notice.setAttribute('role', 'status');
        notice.id = 'measurement-status';
        const cancel = makeButton('Cancel', 'xmark', () => box.close());
        box.append(notice, cancel);
        box.showModal();
        const query = (action, args) => measurementsUrl + '?' + new URLSearchParams({action, demographicNo, ...args});
        try {
            const data = await NativeTools.post(query('getMeasurementsByType', {measurementType: type}), {});
            if (!box.open) return;
            const observations = element('div', 'observations');
            const value = element('input', 'form-control form-control-sm');
            value.type = 'text';
            value.value = this.view.read(key);
            value.id = 'currentMeasurementValue';
            const instruction = element('span', null, units);
            const observed = element('input', 'form-control form-control-sm');
            observed.placeholder = 'YYYY-MM-DD';
            observed.autocomplete = 'off';
            const observationRange = {minYear: 1000, maxYear: 9999};
            observed.required = true;
            observed.id = 'currentMeasurementObservationDate';
            observed.value = this.clinicDay();
            const current = element('label', null, 'Current value ');
            current.append(value, ' ', instruction);
            const date = element('label', null, 'Observation date ');
            date.append(observed);
            let selected = false;
            const clearError = input => {
                if (!input.hasAttribute('aria-invalid')) return;
                input.removeAttribute('aria-invalid');
                input.removeAttribute('aria-describedby');
                notice.textContent = '';
            };
            const invalid = (input, message) => {
                clearError(input === value ? observed : value);
                notice.textContent = message;
                input.setAttribute('aria-invalid', 'true');
                input.setAttribute('aria-describedby', notice.id);
                input.focus();
            };
            value.addEventListener('input', () => {
                clearError(value);
                instruction.textContent = units;
                selected = false;
            });
            observed.addEventListener('input', () => {
                clearError(observed);
                selected = false;
            });
            const chooseDate = makeButton('Select observation date', 'calendar-days', () => {
                if (!this.changes.editable(key)) return;
                this.calendar.open({
                    value: observed.value, bounds: observationRange,
                    apply: iso => {
                        if (observed.value === iso) return;
                        observed.value = iso;
                        clearError(observed);
                        selected = false;
                    }
                });
            });
            chooseDate.disabled = !this.changes.editable(key);
            const addObservation = row => {
                if (!row || typeof row.dataField !== 'string') throw new Error('Invalid measurement');
                const when = row.dateObservedLocal ?? '';
                const label = NativeTools.#measurementLabel(row, birthDate, when);
                observations.append(makeButton(label, null, () => {
                    value.value = row.dataField;
                    observed.value = when;
                    clearError(value);
                    clearError(observed);
                    instruction.textContent = row.measuringInstruction ?? units;
                    selected = true;
                }, 'observation'));
            };
            if (!Object.keys(data).length) throw new Error('Missing measurements');
            for (const [id, row] of Object.entries(data)) {
                if (id === '-1' && row === 'No Results Found') continue;
                addObservation(row);
            }
            notice.textContent = '';
            const editable = this.changes.editable(key);
            const footer = element('footer');
            footer.append(cancel);
            value.disabled = observed.disabled = !editable;
            const validMeasurement = save => {
                if (value.value && type !== 'BP' && !NativeChanges.decimal(value.value, {})) {
                    invalid(value, 'Enter a numeric measurement.');
                    return false;
                }
                if (save && !selected) {
                    if (!value.value.trim()) {
                        invalid(value, 'Enter a measurement.');
                        return false;
                    }
                    if (!NativeCalendar.valid(observed.value, observationRange)) {
                        invalid(observed, 'Enter a valid observation date (YYYY-MM-DD).');
                        return false;
                    }
                }
                return true;
            };
            const lockedMessage = outcome => outcome === 'saved'
                ? 'The chart measurement was saved. The form is no longer editable and the answer was not recorded.'
                : 'The form is no longer editable. No changes were made.';
            const accept = async save => {
                if (!this.changes.editable(key) || this.form.inert) return;
                if (!validMeasurement(save)) return;
                if (save && !selected) {
                    const lock = event => event.preventDefault();
                    const canWrite = () => !this.form.inert && this.changes.editable(key) && box.open;
                    box.addEventListener('cancel', lock);
                    box.inert = true;
                    notice.textContent = 'Saving measurement…';
                    try {
                        const outcome = await this.saveMeasurement(query, type, appointmentNo, data, {
                            value: value.value, instruction: instruction.textContent, dateObserved: observed.value
                        }, canWrite);
                        if (outcome === 'review' || outcome === 'rejected') {
                            notice.textContent = 'Could not confirm that the measurement was saved. Check the chart before retrying.';
                            return;
                        }
                        if (!canWrite() || outcome === 'locked') {
                            box.close();
                            return this.message(lockedMessage(outcome), true);
                        }
                        this.message(outcome === 'matched' ? 'Existing chart measurement selected. Save the form to record this answer.'
                            : 'Measurement saved. Save the form to record this answer.');
                    } catch {
                        notice.textContent = 'Could not confirm that the measurement was saved. Save again to check the chart before retrying.';
                        return;
                    } finally {
                        box.inert = false;
                        box.removeEventListener('cancel', lock);
                    }
                }
                if (value.value !== this.view.read(key)) this.changes.setText(key, value.value);
                box.close();
            };
            if (editable) footer.append(makeButton('Okay', 'check', () => accept(false)),
                makeButton('Save', 'floppy-disk', () => accept(true), 'btn btn-sm btn-primary'));
            box.append(current, date, chooseDate, observations, footer);
        } catch {
            notice.textContent = 'Unable to load measurements. Check your access and try again.';
        }
    }
}

// Open the viewer during the user's click. A blocked or closed window must not
// lose a delivered report or force a second save to retrieve the same PDF.
class NativeReport {
    constructor(status) {
        this.status = status;
        window.addEventListener('pagehide', () => this.release());
    }

    release() {
        clearTimeout(this.timer);
        if (this.url) URL.revokeObjectURL(this.url);
        this.url = null;
        this.link?.remove();
    }

    open() {
        this.release();
        this.viewer = null;
        try {
            const viewer = window.open('', '_blank');
            if (!viewer) return;
            this.viewer = viewer;
            viewer.opener = null;
            viewer.document.title = 'Preparing report';
            viewer.document.body.textContent = 'Preparing the PDF…';
        } catch {
            this.close();
        }
    }

    waiting() {
        try {
            return this.viewer && !this.viewer.closed && this.viewer.location.href === 'about:blank';
        } catch {
            return false;
        }
    }

    close() {
        if (this.waiting()) this.viewer.close();
        this.viewer = null;
    }

    static async pdf(response) {
        const blob = response.response;
        if (response.status !== 200 || !(blob instanceof Blob) ||
                blob.type.split(';')[0] !== 'application/pdf' || await blob.slice(0, 5).text() !== '%PDF-' ||
                !(await blob.slice(-1024).text()).trimEnd().endsWith('%%EOF'))
            throw new Error('Invalid report');
        return blob;
    }

    present(blob) {
        this.url = URL.createObjectURL(blob);
        this.link = element('a', 'alert-link', 'Download PDF');
        this.link.href = this.url;
        this.link.download = 'form.pdf';
        this.status.append(' ', this.link);
        this.timer = setTimeout(() => {
            if (this.link.isConnected) this.status.append(' The download link has expired.');
            this.release();
        }, 120000);
        let opened = false;
        if (this.waiting()) {
            try {
                this.viewer.location.replace(this.url);
                opened = true;
            } catch {
                this.close();
            }
        }
        if (!opened) this.status.append(' The viewer could not open. Use the download link.');
    }
}

// The picker receives a host path and the current recipient search text.
// Only its active, same-origin result window can return a complete selection.
class NativeReferral {
    constructor(tools, spec) {
        this.tools = tools;
        this.spec = spec;
        this.keys = [spec.key, spec.name, spec.address, spec.phone, spec.fax];
        this.url = NativeTools.local(tools.context.referralUrl);
        if (tools.context.autosave || !tools.context.sparse || /[?#]/.test(this.url))
            throw new Error('Invalid recipient lookup');
        Object.defineProperty(window, 'receiveNativeReferral', {
            value: (source, selection) => this.receive(source, selection)
        });
    }

    ready() {
        return !this.tools.form.inert && this.keys.every(key => this.tools.changes.editable(key));
    }

    open() {
        if (!this.ready()) return window.alert('The recipient cannot be edited on this form.');
        const url = new URL(this.url, location.origin);
        url.searchParams.set('nativeReferral', '1');
        url.searchParams.set('submit', 'Search');
        url.searchParams.set('keyword', this.tools.view.read(this.spec.name));
        if (this.popup && !this.popup.closed) this.popup.close();
        this.snapshot = this.keys.map(key => this.tools.view.read(key));
        this.popup = window.open(url.href, '_blank', 'width=600,height=600,scrollbars=yes,resizable=yes');
        if (!this.popup) window.alert('The window was blocked. Allow pop-ups for this site and try again.');
    }

    receive(source, selection) {
        if (!this.popup || source !== this.popup || source.closed || !this.ready()) return false;
        const url = new URL(source.location.href);
        if (url.origin !== location.origin || url.pathname !== this.url ||
                url.searchParams.get('nativeReferral') !== '1') return false;
        if (!Array.isArray(selection) || selection.length !== this.keys.length) return false;
        const [number, name, address, phone, fax] = selection;
        const values = [number, name, address, phone, fax];
        const limits = [10, 60, 170, 40, 40];
        if (values.some((value, index) => typeof value !== 'string' || value.length > limits[index] ||
                value.includes('\0') || (index !== 2 && /[\r\n]/.test(value))) ||
                (number && (!/^\d+$/.test(number) || Number(number) < 1 || Number(number) > 2147483647)))
            return false;
        if (this.keys.some((key, index) => this.snapshot[index] !== this.tools.view.read(key))) return false;
        this.popup = null;
        this.keys.forEach((key, index) => this.tools.changes.setText(key, values[index]));
        return true;
    }
}

// Clinic-local times have no offset in the historical columns. Resolve both
// sides of a clock change and calculate only when the instant is unambiguous.
class NativeTiming {
    static bounds = {minYear: 1900, maxYear: 9900};

    constructor(tools, {times, dateTimes, elapsed, withSeconds = false}) {
        this.tools = tools;
        const {view, context} = tools;
        const plain = key => {
            const field = view.model.fields.get(key);
            return field?.type === 'text' && !field.readOnly && !field.valueType && !field.measurement;
        };
        const stamps = [...times, ...dateTimes];
        if (!context.sparse || !NativeCalendar.valid(context.today) || !context.clinicTimeZone ||
                !Array.isArray(times) || !Array.isArray(dateTimes) || !Array.isArray(elapsed) ||
                new Set(stamps).size !== stamps.length || !stamps.every(plain) ||
                !dateTimes.every(key => view.geometry?.calendars.has(key)))
            throw new Error('Invalid timing workflow');
        this.formatter = new Intl.DateTimeFormat('en-CA', {
            timeZone: context.clinicTimeZone, calendar: 'gregory', numberingSystem: 'latn', hourCycle: 'h23',
            year: 'numeric', month: 'numeric', day: 'numeric', hour: 'numeric', minute: 'numeric', second: 'numeric'
        });
        if (typeof withSeconds !== 'boolean' || (withSeconds && (dateTimes.length || elapsed.length)))
            throw new Error('Invalid clock precision');
        this.withSeconds = withSeconds;
        this.times = new Set(times);
        this.dateTimes = new Set(dateTimes);
        const endpoint = keys => Array.isArray(keys) && (keys.length === 1 ? this.dateTimes.has(keys[0]) :
            keys.length === 2 && view.model.fields.get(keys[0])?.valueType === 'date' && this.times.has(keys[1]));
        const destinations = new Set(stamps);
        for (const rule of elapsed) {
            const {start, end, outputs, format} = rule;
            if (!endpoint(start) || !endpoint(end) || !Array.isArray(outputs) ||
                    !['split', 'hours', 'clock'].includes(format) || outputs.length !== (format === 'split' ? 2 : 1))
                throw new Error('Invalid elapsed interval');
            for (const key of outputs) {
                if (!plain(key) || destinations.has(key)) throw new Error('Invalid elapsed destination');
                destinations.add(key);
            }
            if (view.readOnly) continue;
            const input = view.inputs.get(outputs[0]);
            input.title = 'Double-click or press Alt+Enter to calculate the elapsed time.';
            input.setAttribute('aria-keyshortcuts', 'Alt+Enter');
            input.addEventListener('dblclick', () => this.calculate(rule));
            input.addEventListener('keydown', event => {
                if (event.altKey && event.key === 'Enter' && !event.isComposing) {
                    event.preventDefault();
                    this.calculate(rule);
                }
            });
        }
    }

    // A four-digit military clock entry remains unchanged in storage.
    static clock(value) {
        const m = /^(?:([01]?\d|2[0-3]):|([01]\d|2[0-3]))([0-5]\d)$/.exec(value);
        return m ? (m[1] ?? m[2]).padStart(2, '0') + ':' + m[3] : '';
    }

    static split(value) {
        const [date, time, extra] = value.split(' ');
        const day = /^\d{1,2}([/-])\d{1,2}\1\d{4}$/.test(date)
            ? Definition.calendarDate(date.replaceAll('-', '/'), NativeTiming.bounds) : '';
        return {day, clock: extra === undefined ? NativeTiming.clock(time) : ''};
    }

    validationError(firstSave) {
        for (const key of [...this.times, ...this.dateTimes]) {
            if (!this.tools.changes.active(key) || (!firstSave && !this.tools.changes.pending.has(key))) continue;
            const value = this.tools.view.read(key);
            if (!value) continue;
            const issue = this.#timeError(key, value);
            if (issue) return issue;
        }
    }
    #timeError(key, value) {
        if (this.dateTimes.has(key)) {
            const {day, clock} = NativeTiming.split(value);
            if (!day || !clock) return {key, message: 'Enter a valid date and time (dd/mm/yyyy HH:mm).'};
        } else if (!NativeTiming.clock(value)) {
            if (this.withSeconds && /^(?:[01]?\d|2[0-3]):[0-5]\d:[0-5]\d$/.test(value)) return null;
            return {key, message: this.withSeconds ? 'Enter a valid time (HH:mm or HH:mm:ss).' :
                'Enter a valid time on the 24-hour clock (HH:mm).'};
        }
        return null;
    }

    project(ms) {
        const parts = Object.fromEntries(this.formatter.formatToParts(ms).map(p => [p.type, Number(p.value)]));
        return Date.UTC(parts.year, parts.month - 1, parts.day, parts.hour, parts.minute, parts.second);
    }

    instant(keys) {
        const raw = keys.map(key => this.tools.view.read(key)).join(' ');
        const {day, clock} = NativeTiming.split(raw);
        if (!day || !clock) return {error: 'Enter valid start and end dates and times before calculating.'};
        const local = Date.parse(day + 'T' + clock + ':00Z');
        const offsets = new Set([local - 86400000, local, local + 86400000].map(ms => this.project(ms) - ms));
        const matches = [...offsets].map(offset => local - offset).filter(ms => this.project(ms) === local);
        if (matches.length !== 1) {
            const reason = matches.length ? 'ambiguous' : 'not possible';
            return {error: 'The time is ' + reason + ' in ' + this.tools.context.clinicTimeZone +
                '. Verify the clock change and enter the duration manually.'};
        }
        return {ms: matches[0]};
    }

    calculate({start, end, outputs, format}) {
        const {changes, view, form} = this.tools;
        if (form.inert || !outputs.every(key => changes.editable(key))) return;
        const first = this.instant(start), last = this.instant(end);
        if (first.error || last.error) {
            window.alert(first.error ?? last.error);
            view.focus((first.error ? start : end).at(-1));
            return;
        }
        const total = (last.ms - first.ms) / 60000;
        if (total < 0) return window.alert('The end must not precede the start. No duration was changed.');
        if (!Number.isInteger(total)) return window.alert('Verify the clock change and enter the duration manually.');
        const hours = String(Math.floor(total / 60)), minutes = String(total % 60);
        const values = format === 'split' ? [hours, minutes] :
            [format === 'clock' ? hours + ':' + minutes.padStart(2, '0') : hours];
        if (outputs.some((key, i) => values[i].length > view.model.fields.get(key).maxlength))
            return window.alert('The interval is too long for this field. Check both dates and times.');
        outputs.forEach((key, i) => changes.setText(key, values[i]));
    }
}

// Both chart copying and directory lookups are opt-in. Validate the complete
// proposed change before touching any answer, including the field widths.
class NativeDirectory {
    constructor(tools) {
        this.tools = tools;
        const {providerTarget, providerLookupUrl, syncTargetsByPage, demographicSync, sparse, autosave} = tools.context;
        const geometry = tools.view.geometry;
        const groups = syncTargetsByPage ?? (tools.context.syncTargets ? [tools.context.syncTargets] : []);
        if (!Array.isArray(groups) || (groups.length && groups.length !== tools.view.panels.length) ||
                groups.length !== (geometry?.sync?.size ?? 0) || groups.some((keys, index) => !Array.isArray(keys) ||
                    !keys.length || keys.some(key => tools.view.model.fields.get(key)?.page !== index + 1)))
            throw new Error('Invalid demographic pages');
        this.syncTargets = groups[(tools.context.pageNumber ?? 1) - 1];
        const syncTargets = groups.flat();
        const {secondaryProvider, secondaryProviderUrl} = tools.context;
        const targets = [...syncTargets, ...[providerTarget, secondaryProvider].filter(Boolean)];
        if (!sparse || autosave || geometry?.provider !== providerTarget ||
                geometry?.secondaryProvider !== secondaryProvider ||
                !targets.length || new Set(targets).size !== targets.length || targets.some(key => {
                    const field = tools.view.model.fields.get(key);
                    return field?.type !== 'text' || field.readOnly || field.valueType || field.measurement;
                })) throw new Error('Invalid directory fields');
        if (demographicSync && (!syncTargets?.length || Object.keys(demographicSync).length !== syncTargets.length ||
                !syncTargets.every(key => Object.hasOwn(demographicSync, key) && typeof demographicSync[key] === 'string')))
            throw new Error('Invalid demographic updates');
        this.lookups = new Map();
        for (const [key, path] of [[providerTarget, providerLookupUrl], [secondaryProvider, secondaryProviderUrl]]) {
            if (!path) continue;
            const url = new URL(NativeTools.local(path), location.origin);
            const chart = tools.form.elements.namedItem('demographic_no')?.value;
            if (!chart || url.searchParams.getAll('demographic_no').length !== 1 ||
                    url.searchParams.get('demographic_no') !== chart ||
                    !key || url.searchParams.getAll('fieldname').length !== 1 ||
                    url.searchParams.get('fieldname') !== key ||
                    url.searchParams.get('nativeProvider') !== '1') throw new Error('Unbound provider lookup');
            this.lookups.set(key, url);
        }
        if (this.lookups.size && !tools.view.readOnly) Object.defineProperty(window, 'receiveNativeProvider', {
            value: (source, name) => this.receive(source, name)
        });
    }

    accepts(key, value) {
        const {form, view, changes} = this.tools;
        return !form.inert && changes.editable(key) && typeof value === 'string' && !/[\0\r\n]/.test(value) &&
            value.length <= (view.model.fields.get(key).maxlength ?? 255);
    }

    sync() {
        const {context: {demographicSync}, view, changes} = this.tools;
        const {syncTargets} = this;
        if (!syncTargets.every(key => this.accepts(key, demographicSync[key])))
            return window.alert('Chart details do not fit this form. Review and enter them manually. No fields were changed.');
        const updates = syncTargets.filter(key => view.read(key) !== demographicSync[key]);
        if (updates.some(key => changes.pending.has(key)) &&
                !window.confirm('Replace your edited demographic details with the current chart values?')) return;
        for (const key of updates) changes.setText(key, demographicSync[key]);
    }

    open(key = this.tools.context.providerTarget) {
        const url = this.lookups.get(key);
        if (!url || !this.accepts(key, '')) return window.alert('Provider lookup is unavailable.');
        if (this.popup && !this.popup.closed) this.popup.close();
        this.url = url;
        this.activeKey = key;
        this.snapshot = this.tools.view.read(key);
        this.popup = window.open(this.url.href, '_blank', 'width=300,height=600,scrollbars=yes,resizable=yes');
        if (!this.popup) window.alert('The window was blocked. Allow pop-ups for this site and try again.');
    }

    receive(source, name) {
        const key = this.activeKey;
        if (!this.popup || source !== this.popup || source.closed || !this.accepts(key, name) || !name.trim() ||
                this.tools.view.read(key) !== this.snapshot) return false;
        const url = new URL(source.location.href);
        if (url.origin !== this.url.origin || url.pathname !== this.url.pathname ||
                url.searchParams.getAll('demographic_no').length !== 1 ||
                url.searchParams.get('demographic_no') !== this.url.searchParams.get('demographic_no') ||
                url.searchParams.get('nativeProvider') !== '1' || url.searchParams.get('fieldname') !== key) return false;
        this.popup = null;
        this.tools.changes.setText(key, name);
        return true;
    }
}

// A row owns its date, conversions and derived answers. Calculations run
// only on explicit request and never rewrite an imported value on open.
class NativeGrowth {
    constructor(tools) {
        this.tools = tools;
        this.changes = tools.changes;
        this.view = this.changes.view;
        const context = this.changes.model.context;
        this.spec = context.growth;
        const {rows, birthDate, referenceDate, agePeriodDays, sex, selections} = this.spec;
        if (!context.sparse || context.autosave || context.geometry.navigation.mode !== 'single' ||
                !this.changes.model.definition.actions.includes('browserPrint') ||
                (!this.view.readOnly && context.reportAction !== 'preview') ||
                !['F', 'M', ''].includes(sex) || typeof birthDate !== 'string' ||
                ![365, 30.5].includes(agePeriodDays) || !Array.isArray(rows) || !rows.length || rows.length > 256)
            throw new Error('Invalid growth chart');
        this.keys = new Set();
        this.numbers = new Map();
        if (referenceDate) this.bind(referenceDate, true);
        for (const row of rows) {
            this.bind(row.date, true);
            this.changes.calendarOnly(row.date);
            this.bind(row.age, false, () => this.age(row), true);
            this.bind(row.weight, false, () => tools.convert(row.weight, true, true));
            this.bind(row.height, false, () => tools.convert(row.height, false, true));
            if (row.head) this.bind(row.head, false, () => tools.convert(row.head, false, true));
            if (row.bmi) this.bind(row.bmi, false, () => this.bmi(row));
        }
        this.selections = new Set(selections.flat());
        const buttons = Array.from(tools.form.querySelectorAll('.growth-print'), n => n.dataset.selection);
        if (!buttons.length || new Set(buttons).size !== buttons.length || buttons.length !== this.selections.size ||
                buttons.some(code => !this.selections.has(code))) throw new Error('Incomplete graph choices');
    }
    bind(key, date, action, zero = false) {
        const field = this.changes.model.fields.get(key);
        if (this.keys.has(key) || field?.type !== 'text' || field.readOnly || field.page !== 1 ||
                (date ? field.valueType !== 'date' || field.dateFormat !== 'yyyy/mm/dd' ||
                    !this.view.geometry.calendars.has(key) : field.valueType !== undefined))
            throw new Error('Invalid growth field');
        this.keys.add(key);
        if (date) return;
        this.numbers.set(key, zero);
        if (this.view.readOnly) return;
        const input = this.view.inputs.get(key);
        const run = () => {
            if (this.changes.editable(key)) action();
        };
        input.addEventListener('dblclick', run);
        input.addEventListener('keydown', event => {
            if (event.key === 'Enter' && event.altKey && !event.isComposing) {
                event.preventDefault();
                if (!event.repeat) run();
            }
        });
        input.setAttribute('aria-keyshortcuts', 'Alt+Enter');
    }
    validate(firstSave) {
        for (const [key, zero] of this.numbers) {
            const value = this.view.read(key);
            if (value && (firstSave || this.changes.pending.has(key)) && !NativeGrowth.valid(value, zero))
                return {key, message: zero ? 'Enter a non-negative age.' : 'Enter a positive decimal measurement.'};
        }
        return null;
    }
    static valid(value, zero = false) {
        return /^(?:\d+(?:[.]\d*)?|[.]\d+)$/.test(value) &&
            Number.isFinite(Number(value)) && (zero || Number(value) > 0);
    }
    result(key, value) {
        if (!NativeGrowth.valid(value, this.numbers.get(key)) || value.length > this.changes.model.fields.get(key).maxlength)
            return window.alert('This result cannot be stored. Check the measurements. The original value was retained.');
        this.changes.setText(key, value);
    }
    age(row) {
        const field = this.changes.model.fields.get(row.date);
        const end = Definition.calendarDate(this.view.read(row.date), field);
        const reference = this.spec.referenceDate ? this.view.read(this.spec.referenceDate) : '';
        const start = Definition.calendarDate(reference || this.spec.birthDate, field);
        if (!start || !end || end < start)
            return window.alert('Check the birth or due date and the observation date. Age was not changed.');
        const days = (Date.parse(end) - Date.parse(start)) / 86400000;
        const age = Math.floor(days * 10 / this.spec.agePeriodDays) / 10;
        this.result(row.age, age.toFixed(1));
    }
    bmi(row) {
        const weight = this.view.read(row.weight), height = this.view.read(row.height);
        if (!NativeGrowth.valid(weight) || !NativeGrowth.valid(height))
            return window.alert('Enter a positive height in centimetres and weight in kilograms. BMI was not changed.');
        const metres = Number(height) / 100;
        this.result(row.bmi, String(Math.round(Number(weight) * 10 / metres / metres) / 10));
    }
}

// Commands are closed data operations. They run only on explicit interaction,
// preserving imported calculations and the spelling of untouched legacy dates.
class NativeRecordCommands {
    constructor(tools) {
        this.tools = tools;
        const {view, context} = tools;
        const page = context.pageNumber;
        const panel = view.panels[page - 1];
        this.reports = new Set(['page', ...Array.from(panel.querySelectorAll('[data-selection]'), b => b.dataset.selection)]);
        if (context.reportAction !== 'preview' && !view.readOnly) throw new Error('Missing preview contract');
        this.invalid = new Map();
        for (const [key, rule] of view.geometry.commands ?? []) {
            const input = view.inputs.get(key);
            if (!panel.contains(input) || view.readOnly) continue;
            if (rule.op === 'site-default') {
                if (!context.hospitalDefault) continue;
                input.classList.add('gl-calculated');
            }
            if (rule.op === 'weight-unit') {
                this.unit(key, input, rule.inputs[0]);
                continue;
            }
            input.addEventListener('dblclick', () => this.execute(key, rule));
            input.addEventListener('keydown', event => {
                if (event.key !== 'F4' || event.isComposing || event.repeat) return;
                event.preventDefault();
                this.execute(key, rule);
            });
            input.setAttribute('aria-keyshortcuts', 'F4');
        }
        for (const score of context.scores ?? []) {
            if (view.model.fields.get(score.output)?.page === page) this.score(score);
        }
    }
    validate(firstSave) {
        const {view, changes} = this.tools;
        for (const [key, field] of view.model.fields) {
            if (field.valueType !== 'decimal' || !changes.active(key) || (!firstSave && !changes.pending.has(key))) continue;
            const value = view.read(key);
            if (value && !/^(?:\d+(?:[.]\d*)?|[.]\d+)$/.test(value))
                return {key, message: 'Enter a non-negative numeric measurement.'};
        }
        return this.invalid.values().next().value ?? null;
    }
    fits(key, value) {
        return this.tools.changes.editable(key) && value.length <= (this.tools.view.model.fields.get(key).maxlength ?? 255);
    }
    assign(key, value) {
        if (!this.fits(key, value)) return window.alert('The result does not fit. Check the entry and enter a value manually.');
        this.tools.changes.setText(key, value);
    }
    unit(key, input, target) {
        const {view, form, changes} = this.tools;
        let previous = input.value;
        input.addEventListener('change', () => {
            if (form.inert || !changes.editable(key) || input.value === previous) return;
            const raw = view.read(target).trim();
            if (raw) {
                const current = input.value;
                const result = (Number(raw) * (current === 'lbs' ? 2.20462262185 : 1 / 2.20462262185)).toFixed(3);
                if (!['kg', 'lbs'].includes(previous) || !['kg', 'lbs'].includes(current) ||
                        !NativeChanges.decimal(raw, {}) || !(Number(raw) > 0) ||
                        !NativeChanges.decimal(result, {}) || !(Number(result) > 0) || !this.fits(target, result)) {
                    input.value = previous;
                    changes.change(key);
                    return window.alert('Weight could not be converted. Check the weight and original units.');
                }
                changes.setText(target, result);
            }
            previous = input.value;
        });
    }
    choose(key, choices) {
        const {view, form, changes} = this.tools;
        const dialog = element('dialog', 'native-dialog');
        const input = view.inputs.get(key);
        dialog.setAttribute('aria-label', input.getAttribute('aria-label'));
        for (const choice of choices) {
            dialog.append(makeButton(choice, null, () => {
                if (dialog.open && !form.inert && changes.editable(key)) this.assign(key, choice);
                dialog.close();
            }, 'btn btn-link'));
        }
        dialog.append(makeButton('Cancel', null, () => dialog.close(), 'btn btn-secondary'));
        dialog.addEventListener('close', () => {
            dialog.remove();
            input.focus();
        }, {once: true});
        document.body.append(dialog);
        dialog.showModal();
    }
    execute(key, rule) {
        const {changes, form, view} = this.tools;
        if (form.inert || !changes.editable(key)) return;
        const input = rule.inputs ?? [];
        const values = input.map(k => view.read(k).trim());
        const [a, b] = values;
        switch (rule.op) {
            case 'literal': return this.assign(key, rule.text);
            case 'choose': return this.choose(key, rule.choices);
            case 'site-choices': {
                const choice = this.tools.context.hospitalDefault;
                const list = choice ? [...new Set([choice, ...rule.choices])] : rule.choices;
                return this.choose(key, list);
            }
            case 'site-default': return this.assign(key, this.tools.context.hospitalDefault);
            case 'pounds':
            case 'feet': return this.tools.convert(key, rule.op === 'pounds', true);
            case 'bmi':
            case 'bmi-confirm': {
                if (!values.every(v => NativeChanges.decimal(v, {}) && Number(v) > 0))
                    return window.alert('Enter weight in kilograms and height in centimetres.');
                if (rule.op === 'bmi-confirm' && !window.confirm('Before calculating BMI be sure that both the height and weight units are metric.')) return;
                const result = Math.round(Number(a) * 10 / (Number(b) / 100) ** 2) / 10;
                if (!Number.isFinite(result) || result <= 0) return window.alert('Check weight and height.');
                return this.assign(key, String(result));
            }
            case 'add-days':
            case 'weeks':
            case 'years': return this.#dateShortcut(key, rule, input, values);
            default: throw new Error('Unknown shortcut');
        }
    }
    #dateShortcut(key, rule, input, values) {
        const {view} = this.tools;
        const dates = values.map((v, i) => Definition.calendarDate(v, view.model.fields.get(input[i])));
        if (dates.some(value => !value)) return window.alert({
            'add-days': 'Enter a valid last menstrual period.',
            weeks: 'Enter a valid visit date and estimated due date.',
            years: 'Enter a valid date of birth on AR1 and estimated due date on AR2.'
        }[rule.op]);
        const [start, end] = dates;
        if (rule.op === 'add-days') {
            const result = new Date(Date.parse(start) + rule.days * 86400000).toISOString().slice(0, 10);
            const field = view.model.fields.get(key);
            if (!Definition.calendarDate(result, field)) return window.alert('The calculated date is outside the supported range.');
            return this.assign(key, Definition.formatDate(result, field));
        }
        if (rule.op === 'weeks') {
            const days = rule.days + (Date.parse(start) - Date.parse(end)) / 86400000;
            if (days < 0) return window.alert('Visit precedes the pregnancy start. Check the dates.');
            return this.assign(key, Math.floor(days / 7) + 'w+' + days % 7);
        }
        if (start > end) return window.alert('Date of birth is after the estimated due date.');
        const years = Number(end.slice(0, 4)) - Number(start.slice(0, 4)) - Number(end.slice(5) < start.slice(5));
        return this.assign(key, String(years));
    }
    score({output, terms}) {
        const {view, changes} = this.tools;
        const result = view.inputs.get(output);
        const note = element('span', 'text-danger');
        note.setAttribute('role', 'status');
        result.after(note);
        const unchanged = (value, previous, above) => {
            // A repeated click or an undo must not replace an imported score.
            return above !== undefined && /^\d+$/.test(value) && /^\d+$/.test(previous)
                ? Number(value) === Number(previous) : value === previous;
        };
        const points = (value, key, radio, {weight, above, equals}) => {
            if (above !== undefined && (!/^\d+$/.test(value.trim()) || Number(value) > 2147483647))
                this.invalid.set(output, {key, message: 'Enter a whole number of drinks before calculating this score.'});
            if (radio || (above !== undefined ? Number(value) > above : value === equals)) return weight;
            return 0;
        };
        const update = changed => {
            const states = new Map();
            let total = 0;
            let modified = false;
            this.invalid.delete(output);
            for (const term of terms) {
                const {key, above} = term;
                const field = view.model.fields.get(key);
                const group = field.group ?? key;
                const value = view.read(key) ?? '';
                const radio = field.type === 'radio';
                const chosen = radio ? value : value.trim() !== '';
                const previous = changes.record[key] ?? (radio ? false : '');
                const same = unchanged(value, previous, above);
                modified ||= !same;
                states.set(group, chosen || states.get(group));
                if (!chosen) continue;
                total += points(value, key, radio, term);
            }
            const answered = [...states.values()].filter(Boolean).length;
            const partial = answered > 0 && answered < states.size;
            note.textContent = this.invalid.get(output)?.message ?? (partial ? 'Incomplete score. Review unanswered items.' : '');
            const calculated = answered ? String(total) : '';
            const score = modified ? calculated : changes.record[output] ?? '';
            if (changed && !this.invalid.has(output) && view.read(output) !== score) this.assign(output, score);
            if (!changed) this.invalid.delete(output);
        };
        if (view.readOnly) return;
        for (const {key} of terms) {
            const field = view.model.fields.get(key);
            const input = view.inputs.get(key);
            input.addEventListener(field.type === 'radio' ? 'click' : 'change', () => update(true));
            if (field.type !== 'radio' || field.readOnly) continue;
            input.setAttribute('aria-keyshortcuts', 'Delete');
            input.title = [input.title, 'Press Delete to clear the selected answer.'].filter(Boolean).join(' ');
            input.addEventListener('keydown', event => {
                if (event.key !== 'Delete' || event.defaultPrevented || event.isComposing || event.repeat ||
                    !input.checked || input.readOnly || this.tools.form.inert || !changes.editable(key)) return;
                event.preventDefault();
                input.checked = false;
                changes.change(key);
                view.decorate(field.group, {[key]: false});
                update(true);
            });
        }
        update(false);
    }
}

// Approved visit helpers have no form names. Only their explicit, reviewable
// changes to existing answers enter a sparse write. Mounting never recalculates.
class NativeObservations {
    #doseReviews = new Map();
    #doseNotice;

    constructor(tools) {
        this.tools = tools;
        this.view = tools.view;
        this.changes = tools.changes;
        const {observations: spec} = tools.context;
        if (!this.view.geometry || !tools.context.sparse) throw new Error('Observation layout unavailable');
        this.#toolbar(tools, spec);
        for (const item of spec.conversions) this.conversion(item);
        for (const item of spec.pickers) this.picker(item, spec.menus[item.menu]);
        for (const keys of spec.opposites) this.opposites(keys);
        for (const {levels, outputs} of spec.priorities) this.priority(levels, outputs);
        this.#bindEstimates(spec);
    }
    #toolbar(tools, spec) {
        const bar = document.querySelector('#sheet > .native-actions');
        if (!bar) throw new Error('Linked action toolbar missing');
        const controls = element('span', 'observation-actions');
        const links = element('span', 'observation-links');
        for (const button of [...bar.children]) {
            if (controls.childElementCount) controls.append(' ');
            controls.append(button);
        }
        bar.replaceChildren(controls, links);
        for (const {action, label} of spec.links) {
            if (!['order', 'reference'].includes(action) || !label?.trim()) throw new Error('Invalid linked action');
            const path = NativeTools.local(tools.context[action + 'Url']);
            const button = makeButton(label, null, () => tools.popup(path, false, 'width=960,height=700,scrollbars=yes'), 'observation-link');
            button.disabled = this.view.readOnly && action === 'order';
            if (links.childElementCount) links.append('\u00a0\u00a0 ');
            links.append(button);
        }
    }
    #bindEstimates(spec) {
        const estimateInputs = new Set(spec.estimates.map(rule => rule.input));
        for (const {keys, format} of spec.formats) {
            if (!Object.hasOwn(NativeObservations.formats, format)) throw new Error('Invalid visit format');
            for (const key of keys) {
                if (!estimateInputs.has(key)) this.on(key, 'text', () => this.check(key, format));
            }
        }
        for (const rule of spec.estimates) this.estimate(rule);
    }

    static formats = {
        decimal: [/^\d{2,3}(?:\.\d)?$/, 'Enter two to three digits and optionally one decimal place.'],
        'single-decimal': [/^\d(?:\.\d)?$/, 'Enter one digit and optionally one decimal place.'],
        'blood-pressure': [/^\d{2,3}\/\d{2,3}$/, 'Use systolic/diastolic format.'],
        whole: [/^\d{2,3}$/, 'Enter two or three digits.'],
        integer: [/^\d{2,4}$/, 'Enter two to four digits.'],
        fraction: [/^0\.\d{3,4}$/, 'Enter a decimal in 0.000 or 0.0000 format.']
    };
    field(key, type) {
        const field = this.view.model.fields.get(key);
        if (field?.type !== type || field.readOnly || field.valueType || !this.view.inputs.has(key))
            throw new Error('Invalid observation target');
        return this.view.inputs.get(key);
    }
    on(key, type, handler) {
        const input = this.field(key, type);
        input.addEventListener('change', () => {
            if (!this.tools.form.inert && this.changes.editable(key)) handler(input);
        });
    }
    check(key, format) {
        const value = this.view.read(key);
        const [pattern, hint] = NativeObservations.formats[format];
        if (value && !pattern.test(value)) {
            window.alert(hint);
            this.view.focus(key);
        }
    }
    flag(key, checked) {
        const input = this.field(key, 'checkbox');
        if (this.changes.editable(key)) {
            input.checked = checked;
            this.changes.mark(key);
        }
    }
    opposites(pair) {
        if (pair.length !== 2 || pair[0] === pair[1]) throw new Error('Invalid answer pair');
        pair.forEach((key, index) => this.on(key, 'checkbox', input => this.flag(pair[1-index], !input.checked)));
    }
    priority(levels, outputs) {
        if (levels.length !== outputs.length || !levels.length || levels[0].length)
            throw new Error('Invalid clinical priority');
        const select = index => outputs.forEach((key, i) => this.flag(key, i === index));
        outputs.forEach((key, i) => this.on(key, 'checkbox', input => select(input.checked ? i : -1)));
        for (const key of levels.flat()) this.on(key, 'checkbox', () => {
            const highest = levels.findLastIndex(group => group.some(k => this.view.read(k)));
            select(Math.max(0, highest));
        });
    }
    conversion({key, unit, width, maxLength, tabIndex}) {
        const target = this.field(key, 'text');
        if (unit !== 'lb') throw new Error('Unsupported unit conversion');
        const input = element('input', 'unit-input');
        input.type = 'text';
        input.dataset.conversion = key;
        input.size = width;
        input.inputMode = 'decimal';
        input.tabIndex = tabIndex;
        input.maxLength = maxLength;
        input.disabled = !this.changes.editable(key);
        input.setAttribute('aria-label', (target.getAttribute('aria-label') || 'Weight') + ' in pounds');
        input.addEventListener('change', () => {
            if (!input.value || this.tools.form.inert || !this.changes.editable(key)) return;
            const pounds = Number(input.value);
            // Keep the exact historic conversion factor, operation order and nearest tenth.
            const kg = Math.round(pounds * 10 * 0.4536) / 10;
            if (!/^\d+(?:\.\d+)?$/.test(input.value) || pounds <= 5 || kg >= 1000 ||
                String(kg).length > target.maxLength) {
                window.alert('Enter a valid weight in pounds. The kilogram value was not changed.');
                input.focus();
                return;
            }
            this.changes.setText(key, String(kg));
        });
        this.view.geometry.slot('convert', key, input);
    }
    // Keep unresolved choices separate from chart answers and the shared save/error status.
    // Only the immediate dialog may present the two conflicting alternatives.
    #refreshDoseNotice() {
        if (![...this.#doseReviews.values()].some(review => review.pending)) {
            this.#doseNotice?.remove();
            this.#doseNotice = null;
            return;
        }
        if (this.#doseNotice) return;
        this.#doseNotice = element('p', 'alert alert-danger dose-review',
            'A dose selection remains unresolved. Verify the intended dose manually.');
        this.#doseNotice.setAttribute('role', 'alert');
        this.tools.form.before(this.#doseNotice);
    }
    #watchDose(key, target) {
        target.addEventListener('input', event => {
            const review = this.#doseReviews.get(key);
            if (!review || event.isComposing || this.tools.form.inert || !this.changes.editable(key)) return;
            const value = target.value;
            // Retain the value present at the conflict so undo and clear restore the warning.
            review.pending = !value.trim() || value.trim() === review.original || !target.validity.valid
                || value.length > target.maxLength || this.changes.exceedsTextLimit(key, value);
            this.#refreshDoseNotice();
        });
    }
    // A rejected menu choice is not a chart answer. Acknowledge the entries that will actually
    // be saved, including blanks. Keep the review pending until a successful navigation.
    doseReview() {
        const entries = [];
        let first;
        for (const [key, review] of this.#doseReviews) {
            if (!review.pending) continue;
            first ??= key;
            const input = this.view.inputs.get(key);
            const value = input.value.trim() ? '“' + input.value + '”' : '(blank)';
            entries.push(input.getAttribute('aria-label') + '   ' + value);
        }
        return entries.length ? {key: first, entries: entries.join('\n')} : null;
    }
    picker({key, yes, no}, menu) {
        const target = this.field(key, 'text');
        this.opposites([yes, no]);
        const picker = element('select', 'dose-picker');
        picker.disabled = !this.changes.editable(key);
        picker.dataset.picker = key;
        picker.setAttribute('aria-label', menu.heading);
        picker.add(new Option(menu.heading, ''));
        for (const choice of menu.choices) {
            if (!choice.label || choice.label.length > target.maxLength ||
                (typeof choice.target === 'boolean') === Boolean(choice.conflict)) throw new Error('Invalid dose option');
            picker.add(new Option(choice.label, String(picker.options.length)));
        }
        if (menu.choices.some(choice => choice.conflict)) this.#watchDose(key, target);
        picker.addEventListener('change', () => {
            const choice = menu.choices[picker.selectedIndex - 1];
            picker.selectedIndex = 0;
            if (!choice || this.tools.form.inert || !this.changes.editable(key)) return;
            if (choice.conflict) {
                const message = 'The previous form showed “' + choice.label + '” but encoded “' +
                    choice.conflict + '”. Verify the intended dose and enter it manually. No selection was applied.';
                this.#doseReviews.set(key, {original: target.value.trim(), pending: true});
                this.#refreshDoseNotice();
                window.alert(message);
                target.focus();
                return;
            }
            this.changes.setText(key, choice.label);
            this.flag(yes, choice.target);
            this.flag(no, !choice.target);
            if (this.#doseReviews.delete(key)) this.#refreshDoseNotice();
        });
        this.view.geometry.slot('picker', key, picker);
    }
    static validCreatinine(value) {
        return NativeObservations.formats.whole[0].test(value) && Number(value) > 0;
    }
    static creatinineHint = 'Enter two or three digits for a positive creatinine in µmol/L, or clear it.';
    validate() {
        for (const {input, output} of this.tools.context.observations.estimates) {
            const change = this.changes.pending.get(input);
            if (!change) continue;
            const raw = this.view.read(input);
            if (raw && !NativeObservations.validCreatinine(raw)) {
                return {key: input, message: NativeObservations.creatinineHint};
            }
            // A form action can run before blur. Never pair new input with an older estimate.
            if (this.view.read(output) && (this.changes.pending.get(output) ?? 0) < change) {
                return {key: output, message: 'Review or clear eGFR after changing creatinine.'};
            }
        }
        return null;
    }
    // This is the legacy 186 MDRD estimate. Its approved input is serum
    // creatinine in µmol/L. Use the clinic's calendar year at the edit.
    static mdrd(creatinine, sex, dob, day) {
        if (!NativeObservations.validCreatinine(creatinine)) return '';
        const birth = Definition.calendarDate((dob ?? '').replaceAll('/', '-'));
        const age = Number(day.slice(0, 4)) - Number(birth.slice(0, 4));
        const code = sex?.trim().toUpperCase();
        if (!birth || !['F', 'M'].includes(code) || !Number.isFinite(age) || age < 18 || age > 85) return '';
        return String(Math.round(Math.min(186 * (Number(creatinine) / 88.4) ** -1.154 *
            age ** -0.203 * (code === 'F' ? 0.742 : 1), 90)));
    }
    estimate({input, output, method, unit}) {
        if (method !== 'mdrd-186' || unit !== 'umol/L') throw new Error('Unsupported estimate');
        this.field(output, 'text');
        // Preserve the clinician's answer for the original creatinine, even after a blur
        // calculated a different estimate or an invalid value temporarily blocked saving.
        let original;
        this.field(input, 'text').addEventListener('input', event => {
            if (this.tools.form.inert || !this.changes.editable(input)
                || event.target.value !== (this.changes.record[input] ?? '')) return;
            this.changes.pending.delete(input);
            if (original) {
                this.view.setText(output, original.value);
                if (original.edited) this.changes.mark(output);
                else this.changes.pending.delete(output);
                original = undefined;
            }
        });
        this.on(input, 'text', source => {
            if (!this.changes.pending.has(input)) return;
            const raw = source.value;
            if (raw && !NativeObservations.validCreatinine(raw)) {
                window.alert(NativeObservations.creatinineHint + ' The previous eGFR has not been recalculated.');
                this.view.focus(input);
                return;
            }
            const {clientSex, clientDOB} = this.tools.context.rowDetails;
            const result = NativeObservations.mdrd(raw, clientSex, clientDOB, this.tools.clinicDay());
            original ??= {value: this.view.read(output), edited: this.changes.pending.has(output)};
            this.changes.setText(output, result);
            if (raw && !result) this.tools.message('No estimate available. Review creatinine, age and recorded sex.', true);
        });
    }
}

// The host supplies editor-only proposals. Keep the stored record separate from the displayed draft.
class NativeChartRefresh {
    static blocksReport(context, unsaved = false) {
        if (!context.pendingChartRefresh && !unsaved) return false;
        window.alert('Save your changes before opening a report for this record.');
        return true;
    }

    static review(model, readOnly) {
        const {context, fields} = model;
        const proposal = context.chartRefresh;
        if (proposal === undefined) return null;
        if (readOnly || !context.sparse) throw new Error('Invalid chart refresh');
        if (proposal.identityMismatch === true) {
            context.identityMismatch = true;
            if (Object.keys(proposal).length === 1) return null;
        }
        const {changes, display, labels, version} = proposal;
        if (!/^[0-9a-f]{64}$/.test(version) || !Object.keys(changes).length)
            throw new Error('Invalid chart refresh');
        const affected = Object.entries(changes).map(([key, value]) => {
            if (fields.get(key)?.type !== 'text' || typeof value !== 'string' || !value.trim() ||
                    typeof labels[key] !== 'string' || !labels[key].trim())
                throw new Error('Invalid chart field');
            return labels[key];
        });
        for (const [key, value] of Object.entries(display)) {
            if (!this.validDisplay(key, value)) throw new Error('Invalid chart display');
        }
        const prompt = 'Synchronizing demographic information\nUse the current chart values for ' +
            affected.join(', ') + '?\nReview the changes and save manually to record them.';
        if (!window.confirm(prompt)) return null;
        Object.assign(context, display);
        context.pendingChartRefresh = true;
        return {version, changes};
    }

    static validDisplay(key, value) {
        if (key === 'birthDate') return typeof value === 'string' && /^\d{4}-\d\d-\d\d$/.test(value);
        if (key === 'initialAgeUnit') return ['day', 'month', 'year'].includes(value);
        return ['birthDateUnavailable', 'identityMismatch'].includes(key) && typeof value === 'boolean';
    }
}

// Interactive saves must stay on the current chart until the server acknowledges
// the committed revision. The draft lives only in the controls on this page.
class NativeManualSave {
    // Capture answers, not successful form controls. Sparse controls and repeated
    // views are unnamed, and an inactive page can still receive a scripted edit.
    static observe(view, changes) {
        const revision = changes.revision;
        const answers = [];
        for (const key of view.inputs.keys()) {
            for (const field of view.controls(key)) {
                answers.push({key, field, value: field.value, checked: field.checked, selected: field.selectedIndex});
            }
        }
        return () => answers.filter(({key, field, value, checked, selected}) =>
            field.value !== value || field.checked !== checked || field.selectedIndex !== selected ||
            (field === view.inputs.get(key) && changes.pending.get(key) > revision)
        ).map(({key, field}) => this.laterAnswer(view, key, field));
    }
    static laterAnswer(view, key, field) {
        const page = view.panels.findIndex(panel => panel.contains(field)) + 1;
        const name = field.getAttribute('aria-label') || key;
        const label = name + (name === key ? '' : ' (' + key + ')') + (page ? ' — page ' + page : '');
        if (['checkbox', 'radio'].includes(field.type)) {
            return {label, value: field.checked ? 'Checked' : 'Unchecked'};
        }
        return {label, value: field.value || '(cleared)'};
    }
    static async send(form, chartVersion) {
        const endpoint = NativeTools.local(form.getAttribute('action'));
        const params = new URLSearchParams();
        for (const [key, value] of new FormData(form)) {
            // Match application/x-www-form-urlencoded for multi-line legacy fields.
            // Escaped newlines inside nativePatch are JSON and stay untouched.
            if (typeof value !== 'string') throw new Error('Unexpected form part');
            params.append(key, value.replaceAll(/\r\n?|\n/g, '\r\n'));
        }
        if (chartVersion) params.append('nativeChartRefresh', chartVersion);
        const response = await NativeTools.request(endpoint, params, {manual: true});
        if (response.status !== 200) return {error: this.failure(response)};
        const contentType = response.getResponseHeader('Content-Type') ?? '';
        if (response.responseURL !== new URL(endpoint, location.origin).href ||
                contentType.split(';')[0].trim().toLowerCase() !== 'application/json')
            throw new Error('Missing save receipt');
        const result = JSON.parse(response.responseText);
        this.verify(result, params, endpoint);
        return result;
    }
    static verify(result, params, endpoint) {
        const identifier = id => Number.isSafeInteger(id) && id > 0 && id <= 2147483647;
        if (!identifier(result?.formId) || !identifier(result.patient) ||
                String(result.formId) === params.get('formId') ||
                String(result.patient) !== params.get('demographic_no') ||
                result.action !== params.get('submit') || !['save', 'exit'].includes(result.action))
            throw new Error('Unexpected saved revision');
        if (result.action === 'exit') {
            if (Object.hasOwn(result, 'redirect')) throw new Error('Unexpected redirect');
            return;
        }
        const url = new URL(NativeTools.local(result.redirect), location.origin);
        const query = url.searchParams;
        if (!endpoint.endsWith('/form/formname') || url.pathname !== new URL('forwardname', location.origin + endpoint).pathname ||
                url.hash || !query.get('form_link') || query.get('saved') !== 'true' ||
                !params.has('nextPage') && query.get('form_link') !== params.get('form_link') ||
                query.get('demographic_no') !== String(result.patient) || query.get('formId') !== String(result.formId) ||
                query.get('appointmentNo') !== params.get('appointmentNo') ||
                new Set(query.keys()).size !== query.size || query.size !== (params.has('appointmentNo') ? 5 : 4))
            throw new Error('Unexpected saved form location');
    }
    static failure(response) {
        if (response.status === 409) return 'This form has changed. Check the latest saved record before continuing.';
        if (response.status === 400) return 'CARLOS could not accept this submission. Check the form before continuing.';
        if (response.status === 503 && response.getResponseHeader('Content-Type')?.startsWith('text/html')) {
            const errorPage = new DOMParser().parseFromString(response.responseText, 'text/html');
            const notice = errorPage.querySelector('#native-form-time, #native-form-storage')?.textContent.trim();
            if (notice) return notice;
        }
        return '';
    }
}

if (typeof module !== 'undefined') {
    module.exports = NativeTools;
    module.exports.NativeChartRefresh = NativeChartRefresh;
    module.exports.NativeManualSave = NativeManualSave;
}
