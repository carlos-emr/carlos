#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-only */
'use strict';

/*
 * Small server for looking at native forms and testing the browser runtime without CARLOS.
 *
 *   node scripts/native-form-browser/server.js page-data.json [port]     shows one page data file (saves are answered, nothing is kept)
 *   node scripts/native-form-browser/server.js authoring-directory [port]
 *
 * It serves the real scripts and style sheets of this checkout with the content security policy of the form page.
 * FAKE data only.
 */
const fs = require('node:fs');
const http = require('node:http');
const path = require('node:path');
const {pageData} = require('./page-data.js');

const WEBAPP = path.join(__dirname, '../../src/main/webapp');
const CONTEXT = '/carlos';
const TYPES = {'.js': 'text/javascript', '.css': 'text/css', '.woff2': 'font/woff2', '.png': 'image/png', '.jpg': 'image/jpeg', '.pdf': 'application/pdf'};
const POLICY = "default-src 'none'; script-src 'self'; script-src-attr 'none'; style-src 'self'; img-src 'self' blob: data:; font-src 'self' data:; " +
    "connect-src 'self'; frame-src 'self' blob:; object-src 'none'; base-uri 'none'; form-action 'none'";
const CSRF = 'FAKE-CSRF-TOKEN';
const PDF = Buffer.from('%PDF-1.4\n1 0 obj<</Type/Catalog/Pages 2 0 R>>endobj\n2 0 obj<</Type/Pages/Kids[3 0 R]/Count 1>>endobj\n' +
    '3 0 obj<</Type/Page/Parent 2 0 R/MediaBox[0 0 300 200]>>endobj\ntrailer<</Root 1 0 R>>\n%%EOF\n');

const escape = text => text.replace(/[&<>"]/g, character => '&#' + character.charCodeAt(0) + ';');

function page(data) {
    // "</script>" and comments inside the block would end it.
    const json = JSON.stringify(data).replace(/</g, '\\u003c');
    return `<!DOCTYPE html>
<html lang="${data.form.language}"><head><meta charset="utf-8"><title>${escape(data.form.title)}</title>
<meta name="viewport" content="width=device-width, initial-scale=1.0">
<link rel="stylesheet" href="${CONTEXT}/library/bootstrap/5.3.8/css/bootstrap.min.css">
<link rel="stylesheet" href="${CONTEXT}/css/fontawesome-all.min.css">
<link rel="stylesheet" href="${CONTEXT}/share/css/global.css">
<link rel="stylesheet" href="${CONTEXT}/css/native-form/form.css">
<script defer src="${CONTEXT}/form/form-completion.js"></script>
<script type="module" src="${CONTEXT}/js/native-form/runtime.js"></script></head>
<body class="native-form-page"><header class="native-form-patient" id="native-form-patient">FAKE-Moss, FAKE-Robin</header><main id="native-form"></main><script type="application/json" id="native-form-data">${json}</script></body></html>`;
}

/** Saves as the engine does, as far as the browser can see it: receipts, stale editors, row keys, new tokens. */
class Backend {
    constructor() {
        this.forms = new Map();
        this.requests = [];
        this.queue = {};
        this.isSignedOut = false;
        this.invoked = {};
        /** What operations that write have entered in the chart: once for each receipt. */
        this.chart = new Map();
        this.isRenumbering = false;
        /** Refuses every message that a window is still open. */
        this.isForgetful = false;
    }

    /** Address of a page with this data. */
    add(data, {assets} = {}) {
        const key = 'f' + (this.forms.size + 1);
        // Only a test of the address that says "still open" has it, so that the others can count what the page sends.
        const urls = Object.fromEntries(['save', 'draft', 'invoke', 'report', ...data.isWatched ? ['window'] : []].map(name =>
            [name, `${CONTEXT}/form/native${name[0].toUpperCase()}${name.slice(1)}?form=${key}&demographic_no=1`]));
        const form = {key, assets, data: {...data, urls: {...urls, asset: `${CONTEXT}/form/nativeAsset?form=${key}&path=`, history: '', form: `${CONTEXT}/form/native?form=${key}`,
            latest: `${CONTEXT}/form/native?form=${key}&formId=latest`}}, revision: 0, receipts: new Map(), nextKey: 100, record: null, draft: null, waiting: {...data.waiting},
            rowKeys: Object.fromEntries(Object.keys(data.groups).map(group => [group, (data.answers.rows[group] ?? []).map(({key}) => key)]))};
        this.forms.set(key, form);
        return `${CONTEXT}/form/native?form=${key}&formId=${data.record.id ?? 'new'}`;
    }

    /** Behaviour of the next requests of a kind, in order: a function (request, answer) or one of the named ones. */
    next(kind, ...behaviours) { this.queue[kind] = behaviours; }

    bodies(kind) { return this.requests.filter(request => request.kind === kind).map(({body}) => body); }

    answer(kind, form, body) {
        switch (kind) {
            case 'nativeSave': return this.save(form, body);
            case 'nativeDraft':
                form.draft = body.action === 'keep' ? body : null;
                return [200, {saved: body.action === 'keep' ? '2026-06-15T10:20:30' : null}];
            case 'nativeInvoke': {
                const reply = this.invoked[body.operation] ?? {state: 'ok', rows: [], message: null};
                if (reply.state === 'ok' && form.data.behaviour.operations[body.operation].writes) this.chart.set(body.receipt, body.input);
                return [200, reply];
            }
            case 'nativeWindow': return this.isForgetful && body.open ? [422, {error: {code: 'invalid', message: ''}}] : [200, {open: body.open}];
            case 'nativeReport': return [200, PDF];
            default: return [404, {error: {code: 'notFound', message: ''}}];
        }
    }

    save(form, body) {
        const content = JSON.stringify(body);
        const known = form.receipts.get(body.receipt);
        if (known) return known.content === content ? known.reply : [409, {error: {code: 'conflict', message: ''}}];
        if (body.token !== 'token-' + form.revision) return [409, {error: {code: 'stale', message: ''}}];
        form.revision++;
        for (const [group, rows] of Object.entries(body.rows)) form.rowKeys[group] = rows.map(({key}) => key.startsWith('new-') ? String(form.nextKey++) : key);
        // A store can give every row of a new revision a new key, as the mapped tables of older forms do.
        if (this.isRenumbering) for (const group in form.rowKeys) form.rowKeys[group] = form.rowKeys[group].map(() => String(form.nextKey++));
        for (const [item, page] of Object.entries(form.waiting)) if (item in body.set || page && (!body.page || page === body.page)) delete form.waiting[item];
        const {then = body.submission === 'saveExit' ? 'exit' : 'stay', readOnlyAfter} = form.data.behaviour.lifecycle?.submissions?.[body.submission] ?? {};
        form.record = {id: String(500 + form.revision), isNew: false, isReadOnly: readOnlyAfter === true, isLatest: true, created: '2026-06-15T09:00:00', edited: '2026-06-15T10:00:00',
            author: 'FAKE Author', origin: 'carlos', complete: body.submission !== 'save', page: body.page};
        const reply = [200, {record: form.record, token: readOnlyAfter ? null : 'token-' + form.revision, then, effects: [], notices: [], rowKeys: structuredClone(form.rowKeys), waiting: {...form.waiting}}];
        form.receipts.set(body.receipt, {content, reply});
        return reply;
    }

    async handle(request, response) {
        const url = new URL(request.url, 'http://localhost');
        const send = (status, type, content) => {
            response.writeHead(status, {'Content-Type': type, 'Content-Security-Policy': POLICY, 'Cache-Control': 'no-store', 'X-Content-Type-Options': 'nosniff'});
            response.end(content);
        };
        if (!url.pathname.startsWith(CONTEXT + '/')) return send(404, 'text/plain', '');
        const route = url.pathname.slice(CONTEXT.length + 1);
        if (route === 'csrfguard') return send(200, 'text/javascript', `var masterTokenValue = "${CSRF}";`);
        if (route === 'lookup') return send(200, 'text/html', `<!DOCTYPE html><title>List</title><button id="choose">FAKE Kestrel</button><script src="${CONTEXT}/lookup.js"></script>`);
        if (route === 'lookup.js') return send(200, 'text/javascript', url.searchParams.has('x') ? '' : "document.getElementById('choose').onclick = () => { opener.receiveNativeReferral(window, ['77', 'FAKE Kestrel', 'FAKE street', '555-0100', '']); window.close(); };");
        const form = this.forms.get(url.searchParams.get('form'));
        if (route === 'form/native' && form) {
            const record = form.record && url.searchParams.get('formId') !== 'new' ? form.record : form.data.record;
            const token = form.record?.isReadOnly ? null : 'token-' + form.revision;
            return send(200, 'text/html; charset=utf-8', page({...form.data, record, editor: {...form.data.editor, token: form.data.editor.token && token}}));
        }
        if (route === 'form/nativeAsset' && form?.assets) {
            const file = path.join(form.assets, path.normalize('/' + url.searchParams.get('path')));
            return fs.existsSync(file) ? send(200, TYPES[path.extname(file)] ?? 'application/octet-stream', fs.readFileSync(file)) : send(404, 'text/plain', '');
        }
        if (request.method === 'POST' && form) {
            const chunks = [];
            for await (const chunk of request) chunks.push(chunk);
            const kind = route.replace('form/', '');
            if (this.isSignedOut) {
                response.writeHead(302, {Location: CONTEXT + '/logoutPage'});
                return response.end();
            }
            if (request.headers['csrf-token'] !== CSRF || request.headers['x-requested-with'] !== 'XMLHttpRequest') return send(403, 'text/html', '<h1>Refused</h1>');
            const body = JSON.parse(Buffer.concat(chunks).toString('utf8'));
            this.requests.push({kind, body});
            const answer = () => this.answer(kind, form, body);
            const [status, content] = await (this.queue[kind]?.shift() ?? (reply => reply()))(answer, body, response) ?? [];
            if (status === undefined) return undefined;
            return Buffer.isBuffer(content) ? send(status, 'application/pdf', content)
                : typeof content === 'string' ? send(status, 'text/html', content) : send(status, 'application/json; charset=utf-8', JSON.stringify(content));
        }
        const file = path.join(WEBAPP, path.normalize('/' + route));
        const isFile = /^(js|css|library|share|webfonts|form)\//.test(route) && fs.existsSync(file) && fs.statSync(file).isFile() && TYPES[path.extname(file)];
        return isFile ? send(200, TYPES[path.extname(file)], fs.readFileSync(file)) : send(404, 'text/plain', '');
    }
}

async function start(port = 0) {
    const backend = new Backend();
    const server = http.createServer((request, response) => backend.handle(request, response).catch(error => {
        console.error(error);
        response.destroy();
    }));
    await new Promise(resolve => { server.listen(port, '127.0.0.1', resolve); });
    return {backend, origin: 'http://127.0.0.1:' + server.address().port, stop: () => new Promise(resolve => { server.closeAllConnections(); server.close(resolve); })};
}

module.exports = {start, pageData, CONTEXT, PDF};

if (require.main === module) {
    const [source, port = '8765'] = process.argv.slice(2);
    if (!source) throw new Error('Usage: server.js page-data.json|authoring-directory [port]');
    const isDirectory = fs.statSync(source).isDirectory();
    const data = isDirectory ? pageData(source) : JSON.parse(fs.readFileSync(source, 'utf8'));
    start(Number(port)).then(({backend, origin}) => console.log(origin + backend.add(data, {assets: isDirectory ? source : path.dirname(source)})));
}
