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

/** Adapters of the compared programs and the order in which their evidence is shown. */
const fs = require('node:fs');
const path = require('node:path');
const {WebProgram, View} = require('./web-program');

/** OSCAR 19 and the programs derived from it keep the chart's list and one address per page. */
class Oscar extends WebProgram {
    constructor(id, config, region) { super(id, config, region); this.suffix = '.jsp'; this.encounter = 'oscarEncounter'; this.historyList = 'oscarEncounter/formlist.jsp'; }

    async authenticate(page) {
        const {user, password, pin} = this.config.credentials;
        await page.goto(`${this.site.url}/index.jsp`, {waitUntil: 'load'});
        await page.fill('#username', user);
        await page.fill('#password2', password);
        await page.click('#pin2');
        await page.keyboard.type(pin, {delay: 40});   // the page's key handler copies each digit into the field it sends
        await Promise.all([page.waitForURL(/providercontrol|appointmentprovider/), page.keyboard.press('Enter')]);
    }

    address(workflow, patient, {record, page, query}) {
        const direct = page || workflow.direct;
        const url = direct ? new URL(`${this.site.url}/form/${direct}${this.suffix}`) :
            new URL(this.registered(workflow).v.replace(/demographic_no=$/, ''), `${this.site.url}/${this.encounter}/x`);
        for (const [name, value] of Object.entries({demographic_no: patient, formId: record, provNo: this.config.provider, ...query})) url.searchParams.set(name, value);
        return url.href;
    }

    async history(workflow, patient) {
        const page = await this.context.newPage();
        try {
            const response = await page.goto(`${this.site.url}/${this.historyList}?demographic_no=${patient}&limit1=0&limit2=10000`, {waitUntil: 'load'});
            if (!response.ok()) throw new Error(`the history list answered HTTP ${response.status()}`);
            // CARLOS marks the newest row in the text and writes the address with \x26 and \x3d.
            return await page.evaluate(label => [...document.querySelectorAll('a[onclick]')]
                .filter(a => a.textContent.replace('(current)', '').trim() === label)
                .map(a => a.getAttribute('onclick').replace(/\\x([0-9a-f]{2})/gi, (all, hex) => String.fromCharCode(parseInt(hex, 16))))
                .map(address => Number((/formId=(\d+)/i.exec(address) || [])[1])), workflow.label);
        } finally { await page.close(); }
    }
}

/** Original CARLOS before the migration: the same forms on extensionless addresses. */
class StockCarlos extends Oscar {
    constructor(id, config, region) { super(id, config, region); this.suffix = ''; this.encounter = 'encounter'; this.historyList = 'encounter/ViewFormlist'; }

    async authenticate(page) {
        const {user, password, pin} = this.config.credentials;
        await page.goto(`${this.site.url}/`, {waitUntil: 'load'});
        await page.fill('#username', user);
        await page.fill('#password', password);
        if (await page.locator('#pin').count()) await page.fill('#pin', pin);
        await Promise.all([page.waitForURL(/providercontrol|appointment/), page.locator('input[type="submit"],button[type="submit"]').first().click()]);
    }

    address(workflow, patient, options) {
        if (options.page || workflow.direct) return super.address(workflow, patient, options);
        const query = new URLSearchParams({formname: workflow.label, demographic_no: patient, formId: options.record, provNo: this.config.provider, appointmentNo: 0, ...options.query});
        return `${this.site.url}/form/forwardshortcutname?${query}`;
    }
}

const DATE_FORMATS = {'year-first': '%Y/%m/%d', 'month-first': '%m/%d/%Y', 'day-first': '%d/%m/%Y'};
const isYesNo = control => control.type === 'radio' && control.options.every(o => o.value === 'true' || o.value === 'false');

/**
 * Questions have the names of the original controls. Only where several pages of an original use one name for different answers, or where a name has
 * characters that a question cannot have, are they called otherwise: the storage of the package still has the first, the second is a pattern.
 */
function originalNames({fields}) {
    const nameOf = (item, {key = []}) => key.filter(part => typeof part === 'string').at(-1) || item.replace(/^value_(\w+)_$/, 'value($1)');
    return Object.fromEntries(Object.entries(fields).map(([item, field]) => [item, nameOf(item, field)]));
}

/** Shows a form of the engine with the names and answer kinds of the original page, so that one plan of inputs serves both. */
class NativeView extends View {
    constructor(program, page, workflow, patient) { super(program, page, workflow, patient); this.names = program.names(workflow); }

    rename(key) { const [, item, number = ''] = /^(.*?)(#\d+)?$/.exec(key); return (this.names[item] || item) + number; }

    /** The controls as the original would have them, and the engine's own beside them. The page data say how a date is written. */
    async controls() {
        await this.agent('setOnePage', Boolean(this.opened && this.opened.page));
        const orders = await this.page.evaluate(() => {
            const {questions, layout: {controls = {}}} = JSON.parse(document.getElementById('native-form-data').textContent);
            return Object.fromEntries(Object.entries(questions).filter(([id, q]) => q.type === 'date' || controls[id]?.date).map(([id]) => [id, controls[id]?.date?.order || 'year-first']));
        });
        this.own = new Map();
        return this.dated((await this.agent('controls')).map(control => {
            const key = this.rename(control.key), name = this.rename(control.name), {options, ...rest} = control;
            this.own.set(key, control);
            if (isYesNo(control)) return {...rest, key, name, type: 'checkbox', value: 'true'};
            return {...control, key, name, ...control.name in orders && {dateFormat: DATE_FORMATS[orders[control.name]]}};
        }));
    }
    async look(measured) {
        const look = await super.look(measured), named = list => list.map(entry => ({...entry, name: this.rename(entry.name)}));
        return {...look, questions: [...new Set(look.questions.map(name => this.rename(name)))], ...measured && {controls: named(look.controls)}};
    }
    async state() {
        if (!this.own) await this.controls();
        const state = await super.state();
        return Object.fromEntries([...this.own].filter(([, c]) => c.key in state).map(([key, c]) => [key, isYesNo(c) ? state[c.key] === 'true' : state[c.key]]));
    }
    async type(key, text) {
        if (!this.own) await this.controls();
        return super.type(this.own.get(key)?.key || key, text);
    }
    async fill(values) {
        if (!this.own) await this.controls();
        const wanted = {}, back = {};
        for (const [key, value] of Object.entries(values)) {
            const control = this.own.get(key);
            if (!control) continue;
            back[control.key] = key;
            wanted[control.key] = isYesNo(control) ? value ? 'true' : null : value;
        }
        return Object.fromEntries(Object.entries(await super.fill(wanted)).map(([key, reason]) => [back[key], reason]));
    }
}

/**
 * The generic engine, written against docs/native-forms/spec/runtime.md. Its page describes itself in #native-form-data
 * and saves by JSON request. The configuration names the folder with the installed generations as site.forms.
 */
class NativeEngine extends StockCarlos {
    constructor(id, config, region) { super(id, config, region); this.saveTimeout = 10000; this.sheet = '.nf-sheet'; this.printsHostText = true; }

    /** Folder of the release that new records of a form use, or null if the installed generation has none. */
    installed(workflow) {
        const root = path.join(this.site.forms, 'generations', fs.readFileSync(path.join(this.site.forms, 'CURRENT'), 'utf8').trim());
        const entry = JSON.parse(fs.readFileSync(path.join(root, 'policy.json'), 'utf8')).packages.find(p => p.id === workflow.package && p.state === 'active');
        return entry ? path.join(root, entry.path) : null;
    }
    absent(workflow) { return super.absent(workflow) || (this.installed(workflow) ? null : `the installed generation has no active package ${workflow.package}`); }
    names(workflow) { return originalNames(JSON.parse(fs.readFileSync(path.join(this.installed(workflow), 'assets/storage.json'), 'utf8'))); }
    view(tab, workflow, patient) { return new NativeView(this, tab, workflow, patient); }

    address(workflow, patient, {record, page, query}) {
        const number = page && workflow.pages ? workflow.pages.indexOf(page) + 1 : null;
        return `${this.site.url}/form/native?${new URLSearchParams({form: workflow.package, demographic_no: patient, formId: record || 'new', ...number && {page: `page-${number}`}, ...query})}`;
    }
    isSave(request) { return request.method() === 'POST' && /\/form\/nativeSave$/.test(new URL(request.url()).pathname); }
    isReport(request) { return /\/form\/nativeReport$/.test(new URL(request.url()).pathname); }
    /** Only what the clinician changed is sent, so every other column has to be carried from the earlier revision. */
    postedNames(request, workflow) {
        const {set = {}, rows = {}, refresh = []} = JSON.parse(request.postData()), names = this.names(workflow);
        return [...Object.keys(set), ...Object.keys(rows), ...refresh].map(item => names[item] || item);
    }
}

const ADAPTERS = {oscar19: Oscar, 'oscar-pro': Oscar, 'stock-carlos': StockCarlos, 'native-engine': NativeEngine};

function createProgram(id, configuration, region) {
    const config = configuration.programs[id];
    if (!config) throw new Error(`No program ${id} in the configuration`);
    return new ADAPTERS[config.adapter](id, config, region);
}

module.exports = {createProgram, originalNames, ADAPTERS};
