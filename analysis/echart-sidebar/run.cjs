// SPDX-License-Identifier: AGPL-3.0-or-later
const fs = require('node:fs');
const assert = require('node:assert/strict');
const h = require('../../scripts/lib/playwright-harness');
const { releaseChartLocks, closeBrowserWithChartCleanup } = require('../../scripts/lib/chart-lock-cleanup');
const baseUrl = 'http://127.0.0.1:8095/carlos';
if (process.argv.length > 3 || (process.argv.length === 3 && !/^[123]$/.test(process.argv[2]))) {
    throw new Error('usage: node run.cjs [1|2|3]');
}
const start = Number(process.argv[2]);
const debug = !start;
const modes = ['stock', 'local', 'group'];
const sleep = ms => new Promise(resolve => setTimeout(resolve, ms));
const read = file => fs.readFileSync(file, 'utf8');
const cpu = pid => {
    const stat = read('/proc/' + pid + '/stat').split(' ');
    return (Number(stat[13]) + Number(stat[14])) * 10; // Linux USER_HZ = 100
};
function counters() {
    return [cpu(process.env.JVM), cpu(process.env.DB),
        Number(read('/sys/fs/cgroup/cpu.stat').match(/throttled_usec (\d+)/)[1]) / 1000];
}

async function signIn(browser, doctor) {
    const context = await browser.newContext({viewport: {width: 1440, height: 950}});
    const testUser = doctor ? 'carlosdoc' : 'chartlab';
    const page = await h.login(context, {...h.readConfig({baseUrl, env: {}}), testUser}, h.createRecorder());
    await page.close();
    return {context, provider: doctor ? '999998' : '1'};
}

// First animation frame with visible history and an editable note. Keep the observer out of the app.
function observe(mode) {
    window.labMode = mode;
    const lab = window.lab = {panels: {}};
    function sample() {
        const editor = document.querySelector('#caseManagementEntryForm textarea[name="caseNote_note"]');
        const now = Math.round(performance.now());
        if (document.querySelector('#encMainDiv .note-contents') && !lab.history) lab.history = now;
        if (lab.history && editor?.offsetHeight && !editor.disabled && !editor.readOnly && !lab.notes) lab.notes = now;
        const state = window.carlosNavbarLoadState;
        if (state?.scheduled) {
            for (const [name, item] of Object.entries(state.modules)) {
                if (item.status !== 'loading') lab.panels[name] ??= now;
            }
            if (!state.pending) lab.sidebar ??= now;
        }
        if (!lab.notes || !lab.sidebar) requestAnimationFrame(sample);
    }
    requestAnimationFrame(sample);
}

async function prepare(user, patient, mode, id) {
    const {context, provider} = user;
    const page = await context.newPage();
    await page.setExtraHTTPHeaders({'X-Open': String(id), 'X-Mode': mode});
    await page.addInitScript(observe, mode);
    const requests = [];
    const pending = new Set();
    const errors = [];
    page.on('request', r => {
        if (new URL(r.url()).pathname === '/carlos/status/SessionHeartbeat') return;
        if (r.url().startsWith(baseUrl + '/') && ['document', 'xhr', 'fetch'].includes(r.resourceType())) {
            requests.push(r);
            pending.add(r);
        }
    });
    page.on('requestfinished', r => pending.delete(r));
    page.on('response', r => {
        if (requests.includes(r.request()) && r.status() >= 400) errors.push(r.status());
    });
    page.on('requestfailed', r => { if (pending.delete(r)) errors.push('network'); });
    page.on('pageerror', e => { errors.push('script'); if (debug) console.error(e.message.slice(0, 100)); });
    const url = baseUrl + '/encounter/IncomingEncounter?chartView=legacy&demographicNo=' + patient +
        '&providerNo=' + provider + '&casetoEncounter=true';
    async function open() {
        await page.goto(url, {timeout: 90000});
        try {
            await page.waitForFunction(() => window.lab?.notes && window.lab.sidebar, null, {timeout: 60000});
        } catch (e) {
            console.error(await page.evaluate(() => [location.pathname, window.lab,
                window.carlosNavbarLoadState?.failed, document.querySelectorAll('.note-contents').length,
                document.querySelector('textarea[name=caseNote_note]')?.offsetHeight]), errors);
            throw e;
        }
        const deadline = Date.now() + 30000;
        while (pending.size && Date.now() < deadline) await sleep(5);
        assert.equal(pending.size, 0);
        const result = await page.evaluate(() => ({
            ...window.lab, load: Math.round(performance.getEntriesByType('navigation')[0].loadEventEnd),
            origin: performance.timeOrigin, failed: window.carlosNavbarLoadState.failed,
            patient: document.querySelector('#encMainDiv').dataset.chartPatient,
            issues: ['unresolvedIssues','resolvedIssues'].map(key => {
                const box = document.getElementById(key);
                return [box.innerText.trim(), box.querySelector('input[name=reloadUrl]')?.value.split('?')[0]];
            })
        }));
        const ends = requests.map(r => {
            const t = r.timing();
            return [new URL(r.url()).pathname.split('/').pop(), Math.round(t.startTime - result.origin + t.responseEnd)];
        });
        if (debug || id % 1000 <= 6) console.error(mode, provider, patient, result.failed, ends.length, errors);
        assert.equal(result.patient, String(patient));
        assert.deepEqual(result.failed, []);
        assert.deepEqual(errors, []);
        const expected = patient === 1 ? ['Safety', 'Health'] : ['Personal ID', 'Financial'];
        assert(result.issues[0][0].includes(expected[0]));
        if (provider === '1') assert.equal(result.issues[1][0], '');
        else assert(result.issues[1][0].includes(expected[1]));
        assert.equal(ends.filter(([name]) => name === 'displayIssues').length, 1);
        assert.equal(ends.filter(([name]) => name === 'displayResolvedIssues').length, mode === 'group' ? 0 : 1);
        if ((debug || id % 1000 <= 6) && mode === 'group') {
            for (const [idx, key] of ['unresolvedIssues', 'resolvedIssues'].entries()) {
                if (idx && provider === '1') continue;
                const path = '/carlos/encounter/' + (idx ? 'displayResolvedIssues' : 'displayIssues');
                assert.equal(result.issues[idx][1], path);
                const response = page.waitForResponse(r => new URL(r.url()).pathname === path);
                await page.evaluate(name => window.reloadNav(name), key);
                assert.equal((await response).status(), 200);
                await page.waitForFunction(name => window.carlosNavbarLoadState.modules[name].status === 'loaded', key);
                assert.equal((await page.locator('#' + key).innerText()).trim(), result.issues[idx][0]);
            }
        }
        assert.deepEqual(errors, []);
        const [tail, last] = ends.sort((a,b) => b[1]-a[1])[0];
        const {history, notes, load, sidebar, panels} = result;
        return {id, mode, provider, patient, history, notes, load, sidebar, last, tail, panels,
            requests: requests.length, errors: errors.length};
    }
    async function close() {
        await page.setExtraHTTPHeaders({});
        await releaseChartLocks(context, new URL(baseUrl), [page]);
        await page.close();
    }
    return {open, close};
}

async function withCleanup(run, cleanups) {
    const failures = [];
    try {
        await run();
    } catch (error) {
        failures.push(error);
    }
    const results = await Promise.allSettled(cleanups.map(cleanup => Promise.resolve().then(cleanup)));
    for (const result of results) {
        if (result.status === 'rejected') failures.push(result.reason);
    }
    if (failures.length === 1) throw failures[0];
    if (failures.length) throw new AggregateError(failures, 'Benchmark and cleanup errors');
}

async function main() {
    const chromePath = process.env.CHROME_PATH || process.env.CHROME_BIN || process.env.CARLOS_SMOKE_CHROMIUM
        || process.env.CHROMIUM_PATH || process.env.CHROMIUM || '/usr/bin/chromium';
    const browser = await h.launchBrowser({chromePath, headless: true}, {logoutOnClose: false});
    await withCleanup(async () => {
        const users = [await signIn(browser, true), await signIn(browser, false)];
        let seq = (start || 0) * 1000;
        async function batch(mode, cases, warm = false) {
            const pages = await Promise.all(cases.map(([user, patient]) =>
                prepare(users[user], patient, mode, ++seq)));
            await withCleanup(async () => {
                const before = counters();
                const t = performance.now();
                // Let every page settle before releasing its lock, even when its sibling failed.
                const opened = await Promise.allSettled(pages.map(p => p.open()));
                const failed = opened.filter(r => r.status === 'rejected').map(r => r.reason);
                if (failed.length === 1) throw failed[0];
                if (failed.length) throw new AggregateError(failed, 'Chart open errors');
                const rows = opened.map(r => r.value);
                const elapsed = Math.round(performance.now() - t);
                const [java, db, throttled] = counters().map((n,i) => Math.round(n - before[i]));
                if (!warm) console.log(JSON.stringify({start, java, db, throttled, elapsed, rows}));
            }, pages.map(p => p.close));
        }
        for (const mode of modes) {
            await batch(mode, [[0,1]], true);
            await batch(mode, [[1,12]], true);
        }
        if (debug) return;
        const idle = counters();
        await sleep(3000);
        console.error('3s idle', counters().map((v,i) => v - idle[i]), read('/proc/loadavg').trim());
        const cases = [[[0,1]], [[1,12]], [[0,12]], [[1,1]], [[0,1],[1,12]], [[0,12],[1,1]]];
        for (let round = 0; round < 2; round++) {
            for (const [i, c] of cases.entries()) {
                for (let step = 0; step < 3; step++) {
                    await batch(modes[(start - 1 + i + (round ? 2-step : step)) % 3], c);
                }
            }
        }
    }, [() => closeBrowserWithChartCleanup(browser, new URL(baseUrl))]);
}
main().catch(e => {console.error(e); process.exitCode = 1;});
