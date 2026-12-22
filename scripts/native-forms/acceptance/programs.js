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
const {WebProgram} = require('./web-program');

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

/**
 * The generic engine, written against docs/native-forms/spec/runtime.md. Its page describes itself in #native-form-data,
 * saves by JSON request and has no per-form address. Question identifiers are the names of the original controls.
 */
class NativeEngine extends StockCarlos {
    constructor(id, config, region) { super(id, config, region); this.saveTimeout = 10000; }

    address(workflow, patient, {record, page, query}) {
        const number = page && workflow.pages ? workflow.pages.indexOf(page) + 1 : null;
        return `${this.site.url}/form/native?${new URLSearchParams({form: workflow.package, demographic_no: patient, formId: record || 'new', ...number && {page: `page-${number}`}, ...query})}`;
    }
    isSave(request) { return request.method() === 'POST' && /\/form\/nativeSave$/.test(new URL(request.url()).pathname); }
    /** Only what the clinician changed is sent, so every other column has to be carried from the earlier revision. */
    postedNames(request) {
        const body = JSON.parse(request.postData());
        return [...Object.keys(body.set || {}), ...Object.keys(body.rows || {})];
    }
}

const ADAPTERS = {oscar19: Oscar, 'oscar-pro': Oscar, 'stock-carlos': StockCarlos, 'native-engine': NativeEngine};

function createProgram(id, configuration, region) {
    const config = configuration.programs[id];
    if (!config) throw new Error(`No program ${id} in the configuration`);
    return new ADAPTERS[config.adapter](id, config, region);
}

module.exports = {createProgram, ADAPTERS};
