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
 * One running program that serves the original or the migrated forms. All four adapters share this interface:
 *
 *   signIn()                                  start a browser session; every request that is not to this machine is refused
 *   open(workflow, patient, {record, page})   a View of a new (record 0) or saved form
 *   savedRow(workflow, id)                    {id, table, columns, row, children}, read by SQL
 *   history(workflow, patient)                record numbers that the program's own list offers
 *   View: controls(), state(), fill(values), save(), print(folder, name), shoot(folder, name), close()
 *
 * An adapter only says how to sign in, which address opens a form and where the history list is.
 */
const fs = require('node:fs');
const path = require('node:path');
const {chromium} = require('playwright');
const {installAgent} = require('./page-agent');
const {Database} = require('./database');
const {STYLES, measure, identity} = require('./measure');

const LOCAL = new Set(['127.0.0.1', 'localhost']);
const WIDTH = 1280;
const MAX_STEPS = 12;
const PATIENCE = Number(process.env.NF_ACCEPTANCE_PATIENCE) || 1;   // a busy machine needs longer waits; they never change a result, only a case that would be blocked
const MARGIN = {top: '0.4in', bottom: '0.4in', left: '0.4in', right: '0.4in'};   // Chrome's default
const settle = (page, limit = 2500 * PATIENCE) => Promise.race([page.waitForLoadState('networkidle').catch(() => {}), new Promise(done => setTimeout(done, limit))]);
const file = name => name.replace(/[^A-Za-z0-9.-]+/g, '-');

class View {
    constructor(program, page, workflow, patient) {
        Object.assign(this, {program, page, workflow, patient, dialogs: [], popups: [], names: program.names(workflow)});
        page.on('dialog', dialog => { this.dialogs.push(`${dialog.type()}: ${dialog.message()}`); return dialog.accept().catch(() => {}); });
        page.on('popup', popup => this.popups.push(popup));
    }
    // nosemgrep: javascript.playwright.security.audit.playwright-evaluate-arg-injection.playwright-evaluate-arg-injection -- local acceptance harness invoking its own window.nfAgent methods
    agent(method, ...args) { return this.page.evaluate(([name, values]) => window.nfAgent[name](...values), [method, args]); }

    /** The common name of a control of this page. The programs spell a few names with other capital letters. */
    rename(key) { const [, name, number = ''] = /^(.*?)(#\d+)?$/.exec(key); return (this.names(name) || name) + number; }
    /** The controls under their common names, and in `own` the way back to those of the page. */
    async controls() {
        this.own = new Map();
        return this.dated((await this.agent('controls')).map(control => {
            const common = this.rename(control.key), key = this.own.has(common) ? control.key : common;
            this.own.set(key, control);
            return this.asOriginal({...control, key, name: this.rename(control.name)});
        }));
    }
    asOriginal(control) { return control; }
    /** Dates that the page only checks in its script get their format from the worklist, by the original name. */
    dated(controls) {
        // nosemgrep: javascript.lang.security.audit.detect-non-literal-regexp.detect-non-literal-regexp -- rules.dates comes from repository-owned acceptance/workflows.json
        const {dates, dateFormat} = this.workflow.rules || {}, isDate = dates && new RegExp(`^(?:${dates})$`);
        return controls.map(c => isDate && !c.dateFormat && c.type === 'text' && isDate.test(c.name) ? {...c, dateFormat} : c);
    }
    async state() {
        if (!this.own) await this.controls();
        const state = await this.agent('state');
        return Object.fromEntries([...this.own].filter(([, c]) => c.key in state).map(([key, c]) => [key, this.shownAs(c, state[c.key])]));
    }
    async fill(values) {
        if (!this.own) await this.controls();
        const wanted = Object.entries(values).filter(([key]) => this.own.has(key)).map(([key, value]) => [key, this.own.get(key), value]);
        const refused = await this.agent('fill', Object.fromEntries(wanted.map(([, control, value]) => [control.key, this.enteredAs(control, value)])));
        await Promise.all(this.popups.splice(0).map(popup => popup.close().catch(() => {})));
        return Object.fromEntries(wanted.filter(([, control]) => control.key in refused).map(([key, control]) => [key, refused[control.key]]));
    }
    shownAs(control, value) { return value; }
    enteredAs(control, value) { return value; }

    async messages() { return (await this.agent('messages').catch(() => [])).map(text => `message: ${text}`); }

    /** Types a text with the keyboard. What a box does not take, it does not take. */
    async type(key, text) {
        if (!this.own) await this.controls();
        if (!await this.agent('mark', this.own.get(key)?.key || key)) throw new Error(`the page has no control ${key}`);
        const box = this.page.locator('[data-nf-typed]');
        if (!await box.isEditable()) throw new Error(`${key} cannot be typed into`);
        await box.click();
        await box.press('Control+a');
        await box.press('Delete');
        await box.pressSequentially(text);
        await box.press('Tab');
    }

    /** Presses the first button with this wording and leaves the answer, a new window or a document, time to arrive. */
    async use(wording) {
        const [button] = await this.agent('buttons', wording);
        if (!button) throw new Error(`the page has no button ${wording}`);
        const before = this.popups.length;
        await this.agent('press', button.index).catch(() => {});
        for (let waited = 0; this.popups.length === before && waited < 3000; waited += 100) await new Promise(done => setTimeout(done, 100));
        await Promise.all(this.popups.slice(before).map(popup => settle(popup)));
    }

    /**
     * Presses Save, or the button with the given wording, as a person would. No id means that the program did not store anything; the dialogs
     * then say why, and `elsewhere` names the addresses to which the page went instead.
     */
    async save(wording = this.workflow.save || this.program.saveWording) {
        const {db, table} = await this.program.storage(this.workflow);
        const before = db.ids(table, this.patient).at(-1) || 0, from = this.dialogs.length;
        const [button] = await this.agent('buttons', wording);
        if (!button) {
            const [waiting] = await this.agent('buttons', wording, true);
            return {id: null, unchanged: Boolean(waiting), reason: waiting ? 'Save is disabled as long as nothing is changed' : 'the page has no visible Save button', dialogs: [], messages: await this.messages()};
        }
        const posts = [], note = r => { if (r.isNavigationRequest() && r.method() === 'POST') posts.push(r); };
        this.page.context().on('request', note);
        try {
            const {request, ...result} = await this.press(button, before, from), elsewhere = posts.filter(r => r !== request).map(r => new URL(r.url()).pathname);
            return {...result, ...elsewhere.length && {elsewhere}};
        } finally { this.page.context().off('request', note); }
    }

    async press(button, before, from) {
        const {db, table} = await this.program.storage(this.workflow);
        const sent = this.page.waitForRequest(r => this.program.isSave(r), {timeout: 60000 * PATIENCE}).catch(() => null);
        let request = null;
        sent.then(r => { request = r; });
        await this.agent('press', button.index).catch(() => {});
        // An alert without a request is a refusal; nothing more will come.
        const refused = () => this.dialogs.slice(from).some(text => text.startsWith('alert'));
        for (let waited = 0; !request && waited < (refused() ? 800 : this.program.saveTimeout * PATIENCE); waited += 50) await new Promise(done => setTimeout(done, 50));
        const result = {id: null, request, dialogs: this.dialogs.slice(from)};
        if (!request) return {...result, messages: await this.messages(), reason: 'nothing was sent', focused: await this.agent('focused').then(name => name && this.rename(name)).catch(() => null)};
        const response = await request.response();
        result.status = response ? response.status() : null;
        result.posted = this.program.postedNames(request).map(name => this.rename(name));
        await this.page.waitForLoadState('load').catch(() => {});
        const added = db.ids(table, this.patient).filter(id => id > before);
        result.id = added.at(-1) || null;
        if (added.length > 1) result.added = added;
        if (!result.id) Object.assign(result, {reason: `HTTP ${result.status} and no new row`, messages: await this.messages()});
        return result;
    }

    /** Heading, questions and words of the page and, if wanted, the size, font and colours of every control and cell. */
    async look(measured) {
        const root = this.page.locator(this.program.sheet).first();
        // nosemgrep: javascript.playwright.security.audit.playwright-evaluate-code-injection.playwright-evaluate-code-injection -- identity and measure are static repository helper functions from ./measure.js
        const same = await root.evaluate(identity), sizes = measured && await root.evaluate(measure, STYLES);
        return {url: this.page.url().replace(this.program.site.url, ''), ...same, questions: [...new Set(same.questions.map(name => this.rename(name)))],
            ...sizes, ...sizes && {controls: sizes.controls.map(entry => ({...entry, name: this.rename(entry.name)}))}};
    }

    /** Pictures of the whole page; a page that shows its questions step by step is captured once per step. What the page is goes beside the picture. */
    async shoot(folder, name, measured = false) {
        // The Rourke guides of original CARLOS show one of four pages at a time and have a tab that shows them all.
        const whole = this.page.locator('#tab-list a[href="#tab-all"]');
        if (await whole.count()) await whole.first().click();
        const files = [path.join(folder, `${file(name)}.look.json`)], address = this.page.url();
        fs.writeFileSync(files[0], JSON.stringify(await this.look(measured)) + '\n');
        for (let step = 1; step <= MAX_STEPS; step++) {
            const target = path.join(folder, `${file(name)}${step > 1 ? `-step${step}` : ''}.png`);
            await this.page.screenshot({path: target, fullPage: true, animations: 'disabled', caret: 'hide'});
            files.push(target);
            const [next] = await this.agent('buttons', '^\\W*next\\b');
            if (!next) break;
            const shown = await this.agent('step');
            await this.agent('press', next.index);
            if (this.page.url() !== address || await this.agent('step').catch(() => shown) === shown) break;
        }
        return files;
    }

    /** Uses every print button and returns the documents a clinician would get: the program's PDF or the browser's print. */
    async print(folder, name) {
        const files = [], context = this.page.context();
        let received = null, busy = 0;
        const intercept = async route => {
            if (!(route.request().isNavigationRequest() || this.program.isReport(route.request())) || !LOCAL.has(new URL(route.request().url()).hostname)) return route.fallback();
            busy++;
            const response = await route.fetch({timeout: 90000 * PATIENCE}).catch(error => ({error}));
            busy--;
            if (response.error) { received = {failed: response.error.message.split('\n')[0]}; return route.abort(); }
            const body = await response.body();
            if (body.subarray(0, 5).toString('latin1') !== '%PDF-') { if (response.status() >= 400) received = {failed: `HTTP ${response.status()}`}; return route.fulfill({response, body}); }
            received = {body};
            if (!route.request().isNavigationRequest()) return route.fulfill({response, body});
            return route.fulfill({status: 200, contentType: 'text/html', body: '<title>PDF kept by the acceptance harness</title>'});
        };
        const buttons = (await this.agent('buttons', [this.program.printWording, this.workflow.reports].filter(Boolean).join('|'))).slice(0, 12);
        await context.route('**/*', intercept);
        try {
            for (const [n, button] of buttons.entries()) {
                received = null;
                const view = n ? await this.program.open(this.workflow, this.patient, this.opened) : this;
                const target = path.join(folder, `${file(name)}-${n + 1}-${file(button.text.toLowerCase())}.pdf`);
                await view.agent('press', button.index).catch(() => {});
                let kind = null, paper = null;
                await new Promise(done => setTimeout(done, 700));
                const asked = await view.agent('printDialog').catch(() => false);
                for (let waited = 0; !kind && (waited < 8000 * PATIENCE || busy && waited < 100000 * PATIENCE); waited += 250) {
                    await new Promise(done => setTimeout(done, 250));
                    if (received) kind = received.failed ? 'failed' : 'program PDF';
                    else {
                        for (const page of [view.page, ...view.popups]) {
                            if (!page.isClosed() && await page.evaluate(() => window.nfAgent && window.nfAgent.prints > 0).catch(() => false)) { kind = 'browser print'; paper = page; }
                        }
                    }
                }
                if (kind === 'program PDF') fs.writeFileSync(target, received.body);
                else if (kind === 'browser print') await paper.pdf({path: target, format: 'Letter', printBackground: true, preferCSSPageSize: true, margin: MARGIN});
                files.push({button: button.text, does: button.does, kind: kind || 'nothing printed', asked: asked || undefined, reason: received && received.failed || undefined,
                    styles: kind === 'browser print' ? await paper.evaluate(() => window.nfAgent.printStyles()).catch(() => undefined) : undefined,
                    alsoSends: kind === 'browser print' ? await paper.evaluate(() => window.nfAgent.sentAfterPrint).catch(() => undefined) : undefined,
                    path: kind && kind !== 'failed' ? target : undefined, dialogs: view.dialogs.slice()});
                await Promise.all(view.popups.splice(0).map(popup => popup.close().catch(() => {})));
                if (view !== this) await view.close();
            }
        } finally { await context.unroute('**/*', intercept); }
        return files;
    }

    async close() {
        await Promise.all(this.popups.map(popup => popup.close().catch(() => {})));
        await this.page.close({runBeforeUnload: false}).catch(() => {});
    }
}

class WebProgram {
    constructor(id, config, region) {
        Object.assign(this, {id, config, region, site: config.regions[region], version: config.version, sourceMode: 'browser',
            saveWording: '^\\s*save\\s*$', printWording: 'print|pdf', saveTimeout: 5000, sheet: 'body', blocked: [], errors: [], failures: []});
        if (!this.site) throw new Error(`${id} has no ${region} installation`);
        const site = new URL(this.site.url);
        if (!LOCAL.has(site.hostname) || !['http:', 'https:'].includes(site.protocol)) throw new Error('Expected a local HTTP or HTTPS installation');
        this.origin = site.origin;
        this.db = new Database(this.site.database);
    }

    /** Settings that change results, read from the installation and never assumed. A setting that cannot be read stops the run. */
    readSettings() {
        return Object.fromEntries((this.site.settings || []).map(({name, file, pattern, sql, directory}) => {
            if (directory) return [name, fs.readdirSync(directory).sort().join(' ')];
            if (sql) return [name, this.db.query(sql)[0].v];
            const found = [...fs.readFileSync(file, 'utf8').matchAll(new RegExp(pattern, 'gm'))].at(-1);
            if (!found) throw new Error(`Setting ${name} was not found in ${file}`);
            return [name, found[1]];
        }));
    }

    async signIn() {
        this.settings = this.readSettings();
        this.browser = await chromium.launch({headless: true});
        this.context = await this.browser.newContext({viewport: {width: WIDTH, height: 1000}, deviceScaleFactor: 1, locale: 'en-CA', timezoneId: 'UTC', colorScheme: 'light'});
        this.context.setDefaultTimeout(60000 * PATIENCE);   // the first request compiles the page
        await this.context.addInitScript(installAgent, this.saveWording);
        await this.context.route(url => !LOCAL.has(url.hostname) && /^(https?|wss?):$/.test(url.protocol),
            route => { this.blocked.push(new URL(route.request().url()).origin); return route.abort(); });
        this.context.on('weberror', e => this.errors.push(e.error().message));
        this.context.on('response', r => { if (r.status() >= 400) this.failures.push(`${r.status()} ${r.request().method()} ${new URL(r.url()).pathname}`); });
        const page = await this.context.newPage();
        await this.authenticate(page);
        await page.close();
    }

    /** What the browser reported since the last call: {errors, failures, blocked}. */
    noise() {
        const once = list => [...new Set(list.splice(0))];
        return {errors: once(this.errors), failures: once(this.failures), blocked: once(this.blocked)};
    }

    view(tab, workflow, patient) { return new View(this, tab, workflow, patient); }

    async open(workflow, patient, {record = 0, page = null, query = {}} = {}) {
        // A registered form can supply an absolute address. Check it after the adapter resolves it.
        const url = new URL(this.address(workflow, patient, {record, page, query}));
        if (url.origin !== this.origin || !['http:', 'https:'].includes(url.protocol)) throw new Error('Form address is outside the configured installation');
        const tab = await this.context.newPage(), view = this.view(tab, workflow, patient);
        const response = await tab.goto(url.href, {waitUntil: 'load'});
        await settle(tab);
        // Some questionnaires open with their instructions; the questions and Save come with a link.
        for (const step of workflow.opens || []) {
            const link = tab.locator(`a[href*="${step}"]`).first();
            if (await link.count()) await link.click({timeout: 10000 * PATIENCE});
        }
        view.opened = {record, page, query};
        view.status = response.status();
        view.url = tab.url();
        return view;
    }

    registered(workflow) {
        this.menu ||= Object.fromEntries(this.db.query('SELECT form_name n, form_value v, form_table t, hidden h FROM encounterForm').map(r => [r.n, r]));
        return this.menu[workflow.label] || null;
    }
    /** Why a workflow has no counterpart in this program and province, or null if it has one. */
    absent(workflow) {
        const table = workflow.table || this.registered(workflow)?.t;
        if (!table) return `encounterForm has no row named "${workflow.label}"`;
        return Object.keys(this.db.columns(table)).length ? null : `the database has no table ${table}`;
    }
    /** Common name of a control: that of its column, which every program has, when only capital letters differ. */
    names(workflow) {
        const table = workflow.table || this.registered(workflow)?.t, columns = new Map(Object.keys(table ? this.db.columns(table) : {}).map(name => [name.toLowerCase(), name]));
        return name => columns.get(name.toLowerCase());
    }
    async storage(workflow) { return {db: this.db, table: workflow.table || this.registered(workflow).t}; }

    savedRow(workflow, id) {
        const table = workflow.table || this.registered(workflow).t;
        return {id, table, aliases: workflow.columns, columns: this.db.columns(table), row: this.db.row(table, id), children: (workflow.children || [])
            .filter(child => this.db.columns(child.table)[child.value]).map(child => ({table: child.table, type: this.db.columns(child.table)[child.value], values: this.db.child(child, id)}))};
    }

    /** A document that is not requested by opening an address. */
    isReport() { return false; }
    isSave(request) { return request.method() === 'POST' && request.isNavigationRequest(); }
    postedNames(request) { return [...new Set(new URLSearchParams(request.postData() || '').keys())]; }

    async close() { if (this.browser) await this.browser.close(); }
}

module.exports = {WebProgram, View, settle, file};
