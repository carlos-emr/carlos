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

/** Runs every scenario of one form in one program and writes the evidence. The database, not the page, decides what was saved. */
const fs = require('node:fs');
const path = require('node:path');
const inputs = require('./inputs');
const checks = require('./checks');
const outputs = require('./outputs');
const evidence = require('./evidence');
const typed = require('./typed');
const visits = require('./visits');
const {applyIntended} = require('./worklist');
const {comparePages} = require('./measure');

const MAX_REFUSALS = 25;
const PRINTED = new Set(['first', 'second']);
const RESAVED = new Set(['second', 'all']);
const now = () => new Date().toISOString();
const recordOf = saved => saved && saved.row ? {id: saved.id, table: saved.table, row: saved.row, children: saved.children, digest: evidence.digest({row: saved.row, children: saved.children})} : null;

class Runner {
    constructor({program, root, tables, harness, log = console.log, only = null, print = true}) { Object.assign(this, {program, root, tables, harness, log, only, print}); }

    /** Column types of a control name in every configured program, so that one input fits all of them. */
    typesOf(workflow) {
        // The database takes a column whatever its letter case.
        const lower = columns => Object.fromEntries(Object.entries(columns).map(([name, type]) => [name.toLowerCase(), type]));
        const shapes = this.tables(workflow).map(({columns, child}) => ({columns: lower(columns), child}));
        // A child relation for ticks says nothing about a text that has no column.
        return name => shapes.map(s => s.columns[((workflow.columns || {})[name] || name).toLowerCase()] || (/^tinyint/.test(s.child) ? null : s.child)).filter(Boolean);
    }

    begin(workflow, variant, patient) {
        Object.assign(this, {workflow, variant, patient, pages: workflow.pages || [null], folder: evidence.folderOf(this.root, workflow, this.program.region, variant, this.program.id)});
        fs.mkdirSync(this.folder, {recursive: true});
        this.planFile = path.join(path.dirname(this.folder), 'inputs.json');
        this.plans = fs.existsSync(this.planFile) ? JSON.parse(fs.readFileSync(this.planFile, 'utf8')) : {base: this.program.id, kinds: {}, scenarios: {}};
    }

    keepPlans() { fs.writeFileSync(this.planFile, JSON.stringify(this.plans, null, 1) + '\n'); }

    /** Fixes the answers of every case from the pages of this program without saving anything. Answers on file stay as they are. */
    async plan(workflow, variant, patient) {
        this.begin(workflow, variant, patient);
        const missing = this.program.absent(workflow), controls = {};
        if (missing) { this.log(`absent  ${workflow.id}: ${missing}`); return 0; }
        for (const page of this.pages) {
            const view = await this.program.open(workflow, patient, {page});
            try {
                controls[page || 'form'] = await view.controls();
            } finally {
                await view.close();
            }
        }
        const names = [...inputs.scenariosFor(Object.values(controls).flat(), this.typesOf(workflow)), ...Object.keys(inputs.UNTOUCHED)];
        for (const scenario of names) for (const [page, list] of Object.entries(controls)) {
            if (!(scenario in inputs.UNTOUCHED) || page === (this.pages[0] || 'form')) this.planFor(scenario, page, list);
        }
        this.keepPlans();
        const left = inputs.uncovered(Object.values(controls).flat(), Object.values(this.plans.scenarios).map(pages => Object.assign({}, ...Object.values(pages))));
        this.log(`planned ${workflow.id} ${workflow.label} ${this.program.region} ${variant}: ${names.length} cases, ${Object.values(controls).flat().filter(c => c.type !== 'hidden').length} controls${left.length ? `, never chosen: ${left.join(', ')}` : ''}`);
        return Object.values(controls).some(list => !list.length) ? 1 : 0;
    }

    async run(workflow, variant, patient) {
        this.begin(workflow, variant, patient);
        const missing = this.program.absent(workflow);
        if (missing) return [this.write('inventory', {status: 'absent', reason: missing, proof: 'SQL on the installed database', findings: []})];
        const results = [], started = now();
        const inventory = await this.inventory(started);
        results.push(inventory);
        if (inventory.status === 'blocked') return results;
        const scenarios = inputs.scenariosFor(Object.values(this.controls).flat(), this.typesOf(workflow)).filter(s => !this.only || this.only.includes(s));
        let record = 0;
        const observed = {};
        for (const scenario of scenarios) {
            const at = now();
            try {
                const result = await this.scenario(scenario, record);
                if (result.record) { record = result.record.id; observed[scenario] = result; }
                results.push(this.write(scenario, {started: at, ...result}, result.files));
            } catch (error) {
                results.push(this.write(scenario, {started: at, status: 'blocked', reason: `harness or program stopped: ${error.message.split('\n')[0]}`, findings: [], browser: this.program.noise()}));
            }
            this.keepPlans();
        }
        if (!this.only || this.only.includes('untouched')) {
            const at = now(), result = await this.untouched().catch(error => ({status: 'blocked', reason: `harness or program stopped: ${error.message.split('\n')[0]}`, findings: []}));
            results.push(this.write('untouched', {started: at, browser: this.program.noise(), ...result}, result.files));
            this.keepPlans();
        }
        if (!this.only || this.only.includes('history')) results.push(await this.older(observed));
        for (const [scenario, page, work] of [...typed.entriesFor(workflow, this.program.region).map(e => [`typed-${e.name}`, e.page, print => typed.run(this.program, workflow, patient, e, print)]),
            ...visits.visitsFor(workflow, this.program.region).map(v => [`visit-${v.name}`, null, print => visits.run(this.program, workflow, patient, v, print)])]) {
            if (this.only && !this.only.includes(scenario)) continue;
            const at = now(), files = [], print = async (view, name) => {
                const prints = await this.printed(view, page || 'form', name, files);
                return {prints, documents: prints.filter(p => p.wordFile).map(p => JSON.parse(fs.readFileSync(path.join(this.folder, p.wordFile), 'utf8')))};
            };
            const result = await work(print).catch(error => ({status: 'blocked', reason: `harness or program stopped: ${error.message.split('\n')[0]}`, findings: []}));
            results.push(this.write(scenario, {started: at, ...result, browser: this.program.noise()}, files));
        }
        return results;
    }

    write(scenario, result, files = []) {
        const findings = applyIntended(result.findings || [], {workflow: this.workflow.id, programs: [this.program.id], kind: 'run'});
        const {files: ignored, ...rest} = result;
        const record = evidence.write(this.root, this.workflow, {workflow: this.workflow.id, label: this.workflow.label, wave: this.workflow.wave, region: this.program.region,
            variant: this.variant, program: this.program.id, build: this.program.version, settings: this.program.settings, sourceMode: this.program.sourceMode, scenario, started: now(), harness: this.harness,
            ...rest, status: result.status || evidence.statusOf(findings, true), findings, finished: now()}, files);
        this.log(`${record.status.padEnd(7)} ${evidence.caseKey(record)}${record.reason ? ' - ' + record.reason : ''}${findings.length ? ` - ${findings.length} findings: ` + Object.entries(Object.groupBy(findings, f => `${f.check}/${f.kind}`)).map(([k, v]) => `${k} ${v.length}`).join(', ') : ''}`);
        return record;
    }

    /** What the original page offers, reconciled with the columns that keep it. */
    async inventory(started) {
        this.controls = {};
        const pages = {}, files = [], problems = [];
        for (const page of this.pages) {
            const view = await this.program.open(this.workflow, this.patient, {page});
            try {
                const name = page || 'form';
                const controls = await view.controls().catch(() => []);
                pages[name] = {url: view.url.replace(this.program.site.url, ''), status: view.status, title: await view.page.title(), dialogs: view.dialogs, controls, defaults: await view.state().catch(() => ({})),
                    buttons: await view.agent('buttons', '.').catch(() => [])};
                this.controls[name] = controls;
                if (view.status >= 400 || !controls.some(c => c.type !== 'hidden')) problems.push(`${name}: HTTP ${view.status}, ${controls.length} controls`);
                files.push(...await view.shoot(this.folder, `new-${name}`, true));
            } finally {
                await view.close();
            }
        }
        const shape = this.program.db.columns(this.workflow.table || this.program.registered(this.workflow).t);
        const columnOf = name => (this.workflow.columns || {})[name] || name;
        const names = new Set(Object.values(this.controls).flat().map(c => columnOf(c.name))), visible = new Set(Object.values(this.controls).flat().filter(c => c.type !== 'hidden').map(c => columnOf(c.name)));
        const reconciliation = {columns: Object.keys(shape).length, controls: visible.size,
            controlsWithoutColumn: this.workflow.children ? undefined : [...visible].filter(n => !(n in shape)),
            controlsWithOtherLetterCase: [...visible].filter(n => !(n in shape) && Object.keys(shape).some(c => c.toLowerCase() === n.toLowerCase())),
            columnsWithoutControl: Object.keys(shape).filter(c => !visible.has(c)), columnsPostedHidden: Object.keys(shape).filter(c => names.has(c) && !visible.has(c))};
        const registered = this.program.registered(this.workflow);
        // hidden = 0 means that the chart's menu does not show the form. Its address works all the same.
        return this.write('inventory', {started, registration: registered ? {...registered, inMenu: Number(registered.h) > 0} : null, pages, columnTypes: shape, reconciliation, findings: [], browser: this.program.noise(),
            status: problems.length ? 'blocked' : 'pass', reason: problems.join('; ') || undefined}, files);
    }

    planFor(scenario, page, controls) {
        const types = this.typesOf(this.workflow), all = this.plans.scenarios[scenario] ||= {}, plan = all[page] ||= {};
        const kinds = this.plans.kinds[page] ||= {}, planned = () => inputs.planInputs(controls, scenario, types, kinds, this.workflow.rules);
        const calculate = scenario in inputs.UNTOUCHED && !this.workflow.pages ? () => inputs.fewest(controls, planned(), this.workflow.rules) : planned, fresh = calculate();
        const earlier = Object.entries(all).filter(([p]) => p !== page).map(([, values]) => values);
        for (const [key, value] of Object.entries(fresh)) if (!(key in plan)) plan[key] = earlier.find(p => key in p)?.[key] ?? value;
        return {plan, kinds, fresh: calculate};
    }

    /** Fills one page and saves it. A value that the page refuses is replaced by the next kind of value and recorded. */
    async enter(view, scenario, page) {
        const known = Object.fromEntries((this.controls[page] || []).map(c => [c.key, c.dateFormat])), dated = c => ({...c, dateFormat: c.dateFormat || known[c.key]});
        const controls = (await view.controls()).map(dated), {plan, kinds, fresh} = this.planFor(scenario, page, controls), rejected = [];
        for (let turn = 0; turn <= MAX_REFUSALS; turn++) {
            const values = Object.fromEntries(controls.filter(c => !c.readOnly && c.key in plan).map(c => [c.key, plan[c.key]]));
            const notApplied = scenario === 'blank' ? {} : await view.fill(values);
            const shown = await view.state(), current = (await view.controls()).map(dated), saved = await view.save();
            if (saved.id || !saved.focused || turn === MAX_REFUSALS) return {controls: current, inputs: values, notApplied, shown, saved, rejected};
            const control = controls.find(c => c.name === saved.focused);
            if (!control || !inputs.isText(control) || !(control.key in plan) || plan[control.key] === '') return {controls: current, inputs: values, notApplied, shown, saved, rejected};
            rejected.push({control: control.key, value: plan[control.key], message: saved.dialogs.at(-1) || null});
            // A plan on file may be older than what another case has learned about this field.
            const previous = plan[control.key];
            const currentKind = kinds[control.key] || inputs.kindOf(control, this.typesOf(this.workflow)(control.name)[0]);
            if (!(control.key in kinds) || fresh()[control.key] === previous) {
                const nextKind = inputs.NEXT_KIND[currentKind];
                if (!nextKind) return {controls: current, inputs: values, notApplied, shown, saved, rejected};
                kinds[control.key] = nextKind;
            }
            const nextValue = fresh()[control.key];
            if (nextValue === previous) return {controls: current, inputs: values, notApplied, shown, saved, rejected};
            plan[control.key] = nextValue;
        }
    }

    async scenario(scenario, base) {
        const {program, workflow, patient} = this, findings = [], notes = [], pages = {}, files = [];
        let record = base, previous = base ? program.savedRow(workflow, base) : null, blocked = null, refused;
        for (const page of this.pages) {
            const name = page || 'form', view = await program.open(workflow, patient, {record, page});
            let entry;
            try {
                entry = view.status < 400 ? await this.enter(view, scenario, name) : {saved: {reason: `HTTP ${view.status}`}, controls: [], shown: {}, inputs: {}};
            } finally {
                await view.close();
            }
            pages[name] = {controls: undefined, inputs: entry.inputs, notApplied: entry.notApplied, rejected: entry.rejected, shown: entry.shown, dialogs: entry.saved.dialogs, newId: entry.saved.id, answered: entry.saved.status, posted: entry.saved.posted && entry.saved.posted.length};
            this.controls[name] = entry.controls;
            if (entry.saved.unchanged && (record || page !== this.pages.at(-1))) { pages[name].unchanged = true; continue; }
            const refusal = entry.saved.unchanged ? entry.saved.reason : !entry.saved.id && [...entry.saved.messages || [], ...entry.saved.dialogs || []].findLast(text => /^(alert|message): /.test(text)) || undefined;
            // No blank record can exist then. A refusal of answers leaves the case open, but two programs can agree on it.
            if (refusal && (entry.saved.unchanged || scenario === 'blank')) return {status: 'absent', refusal, reason: `${name} cannot be saved: ${refusal}`, proof: 'the answer of the opened page to Save', findings, pages, browser: program.noise(), files};
            // Text that does not fit may be refused, as long as the page says so.
            if (refusal && scenario === 'too-long') return {status: 'pass', refusal, reason: `${name} refuses it: ${refusal}`, findings, pages, browser: program.noise(), files};
            if (!entry.saved.id) { blocked = `${name} was not saved: ${entry.saved.reason}${(entry.saved.dialogs || []).length ? ` (${entry.saved.dialogs.at(-1)})` : ''}`; refused = refusal; break; }
            if (entry.saved.status >= 400) findings.push({check: 'saved', control: name, kind: 'error-after-storing', expected: 'an answer that confirms the save', actual: `HTTP ${entry.saved.status}`});
            if (entry.saved.added) notes.push({check: 'stored', kind: 'several-rows', expected: 1, actual: entry.saved.added.length});
            const saved = program.savedRow(workflow, entry.saved.id);
            const number = this.pages.indexOf(page) + 1;
            findings.push(...checks.checkStored(entry.controls, entry.shown, saved, number).map(f => ({...f, page: name})));
            if (previous) {
                // An unticked box sends nothing, so a control of the page counts as answered whether or not it was sent.
                const posted = new Set([...entry.saved.posted, ...entry.controls.map(c => c.name)].flatMap(name => checks.placesOf((workflow.columns || {})[name] || name, number))), prefix = saved.children.map(c => c.table + '.');
                const carried = checks.checkSame('carried', previous, saved, column => !posted.has(column) && !prefix.some(p => column.startsWith(p) && posted.has(column.slice(p.length)))).map(f => ({...f, page: name}));
                // Nothing and an empty text are the same missing answer; the row in the evidence still shows which of the two it is.
                const none = f => !f.expected && !f.actual;
                findings.push(...carried.filter(f => !none(f)));
                notes.push(...carried.filter(none).map(f => ({...f, kind: 'empty-text'})));
            }
            record = entry.saved.id;
            previous = saved;
        }
        if (blocked) return {status: 'blocked', reason: blocked, refusal: refused, findings, notes, pages, browser: program.noise(), files};
        for (const page of this.pages) {
            const name = page || 'form', view = await program.open(workflow, patient, {record, page});
            let reopened;
            try {
                reopened = await view.state();
                // A field that several pages share shows what the last of them saved.
                if (!pages[name]) continue;
                const later = this.pages.slice(this.pages.indexOf(page) + 1).map(p => pages[p || 'form']?.shown || {}), expected = {...pages[name].shown};
                for (const key of Object.keys(expected)) for (const shown of later) if (key in shown) expected[key] = shown[key];
                const compared = checks.checkShown('reopened', this.controls[name], expected, reopened);
                findings.push(...compared.findings.map(f => ({...f, page: name})));
                notes.push(...compared.notes.map(f => ({...f, page: name})));
                pages[name].reopened = reopened;
                files.push(...await view.shoot(this.folder, `${scenario}-${name}`));
            } finally {
                await view.close();
            }
            const [first, now] = ['new', scenario].map(when => JSON.parse(fs.readFileSync(path.join(this.folder, `${when}-${name}.look.json`), 'utf8')));
            if (comparePages(first, now).isOther) throw new Error(`${now.url} is not the page that ${first.url} showed`);
        }
        const saved = program.savedRow(workflow, record);
        if (RESAVED.has(scenario)) findings.push(...await this.resave(record, saved));
        const prints = this.print && PRINTED.has(scenario) ? await this.prints(scenario, record, files) : undefined;
        // The statement and the page numbers are demanded of the new forms whatever the originals did (COR-94).
        if (program.printsHostText) findings.push(...(prints || []).filter(p => p.file && p.hostText !== 'complete').map(p => ({check: 'print', page: p.page, control: p.button, kind: 'host-text-missing', expected: 'complete', actual: p.hostText})));
        // On the paper of the originals many boxes cut their text (COR-149, COR-171, COR-174); the new forms leave nothing out.
        const papers = (prints || []).filter(p => p.wordFile);
        if (program.printsHostText && papers.length) {
            const words = papers.flatMap(p => JSON.parse(fs.readFileSync(path.join(this.folder, p.wordFile), 'utf8')).map(w => w.text));
            for (const [name, {reopened}] of Object.entries(pages)) findings.push(...checks.checkPaper(reopened || {}, words).map(f => ({...f, page: name})));
        }
        return {findings, notes, pages, base: base || null, record: recordOf(saved), prints, browser: program.noise(), files};
    }

    /** The first page of a new record is answered and saved twice. Every other question must stay what it was, on every page and on paper. */
    async untouched() {
        const {program, workflow, patient} = this, [first] = this.pages, name = first || 'form', pages = {}, files = [], findings = [], saves = [], entered = [], steps = [], touched = new Set();
        for (const step of Object.keys(inputs.UNTOUCHED)) {
            const view = await program.open(workflow, patient, {record: saves.length ? saves[0].id : 0, page: first});
            let entry;
            try {
                entry = await this.enter(view, step, name);
            } finally {
                await view.close();
            }
            steps.push({step, inputs: entry.inputs, notApplied: entry.notApplied, rejected: entry.rejected, dialogs: entry.saved.dialogs, id: entry.saved.id});
            if (!entry.saved.id) return {status: entry.saved.unchanged ? 'absent' : 'blocked', reason: `${name} was not saved: ${entry.saved.reason}`, proof: 'the answer of the opened page to Save', findings, steps, files};
            saves.push(program.savedRow(workflow, entry.saved.id));
            entered.push(entry);
            const wrong = checks.checkStored(entry.controls, entry.shown, saves.at(-1), 1).map(f => ({...f, page: name}));
            findings.push(...wrong);
            // What the page itself shows at Save, for example a sum, is an answer too, as long as it was stored like that.
            for (const c of entry.controls) if (c.key in entry.inputs || entry.shown[c.key] && !wrong.some(f => f.control === c.key)) touched.add(c.name);
        }
        const columns = new Set([...touched].flatMap(control => checks.placesOf((workflow.columns || {})[control] || control, 1)));
        findings.push(...checks.checkUntouched(...saves, column => columns.has(column) || columns.has(column.replace(/^[^.]*\./, ''))));
        for (const page of this.pages) {
            const at = page || 'form', view = await program.open(workflow, patient, {record: saves[1].id, page});
            try {
                pages[at] = {inputs: page === first ? entered[1].inputs : {}, ...page === first && {shown: entered[1].shown}, reopened: await view.state()};
                files.push(...await view.shoot(this.folder, `untouched-${at}`));
            } finally {
                await view.close();
            }
        }
        let prints;
        if (this.print) {
            const view = await program.open(workflow, patient, {record: saves[1].id, page: first});
            try {
                prints = await this.printed(view, name, `untouched-${name}`, files);
            } finally {
                await view.close();
            }
        }
        return {findings, pages, steps, saves: saves.map(recordOf), record: recordOf(saves[1]), prints, files};
    }

    /** Save without a change: the new revision must be the old one. */
    async resave(record, saved) {
        const findings = [];
        let last = record;
        for (const page of this.pages) {
            const view = await this.program.open(this.workflow, this.patient, {record: last, page});
            let result;
            try {
                result = await view.save();
            } finally {
                await view.close();
            }
            if (result.unchanged) continue;
            if (!result.id) return [{check: 'resaved', control: page || 'form', kind: 'not-saved', expected: 'a new revision', actual: result.reason}];
            last = result.id;
        }
        if (last !== record) findings.push(...checks.checkSame('resaved', saved, this.program.savedRow(this.workflow, last)));
        const again = this.program.savedRow(this.workflow, record);
        findings.push(...checks.checkSame('older-row-unchanged', saved, again));
        return findings;
    }

    async prints(scenario, record, files) {
        const result = [];
        for (const page of this.pages) {
            const name = page || 'form', view = await this.program.open(this.workflow, this.patient, {record, page});
            try {
                result.push(...await this.printed(view, name, `${scenario}-${name}`, files));
            } finally {
                await view.close();
            }
        }
        return result;
    }

    /** Every document that the print buttons of one opened page give, with its words and pictures beside it. */
    async printed(view, page, name, files) {
        const result = [];
        for (const made of await view.print(this.folder, `${name}-print`)) {
            const entry = {page, button: made.button, does: made.does, kind: made.kind, styles: made.styles, alsoSends: made.alsoSends, reason: made.reason, dialogs: made.dialogs};
            if (made.path) {
                const document = outputs.readPdf(made.path), {host} = outputs.hostText(document.words, {kind: made.kind, pages: document.pages, statement: this.program.settings.confidentialityStatement}), words = made.path.replace(/\.pdf$/, '.words.json');
                fs.writeFileSync(words, JSON.stringify(document.words) + '\n');
                const images = outputs.pictures(made.path);
                Object.assign(entry, {file: path.basename(made.path), pageCount: document.pages, words: document.words.length, hostText: host, wordFile: path.basename(words), images: images.map(f => path.basename(f))});
                files.push(made.path, words, ...images);
            }
            result.push(entry);
        }
        return result;
    }

    /** An earlier revision still shows its own answers after later ones, and the program's list offers every revision. */
    async older(observed) {
        const started = now(), scenario = ['second', 'first', 'blank'].find(s => observed[s]);
        if (!scenario) return this.write('history', {started, status: 'blocked', reason: 'no scenario stored a record', findings: []});
        const {pages, record} = observed[scenario], findings = [], shown = {};
        for (const page of this.pages) {
            const name = page || 'form', view = await this.program.open(this.workflow, this.patient, {record: record.id, page});
            try {
                shown[name] = {reopened: await view.state()};
            } finally {
                await view.close();
            }
            findings.push(...checks.checkShown('older', this.controls[name], pages[name].reopened, shown[name].reopened).findings.map(f => ({...f, page: name})));
        }
        findings.push(...checks.checkSame('older-row-unchanged', record, this.program.savedRow(this.workflow, record.id)));
        const listed = await this.program.history(this.workflow, this.patient), newest = this.program.db.ids(record.table, this.patient).at(-1);
        if (this.program.registered(this.workflow) && !listed.includes(newest)) findings.push({check: 'history', control: 'list', kind: 'newest-not-listed', expected: newest, actual: listed});
        return this.write('history', {started, findings, pages: shown, record, listed, browser: this.program.noise()});
    }
}

module.exports = {Runner};
