#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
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
const door = require('./door.js');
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

/** The page of form.jsp. There csrf-token.jspf fills the hidden token as soon as the page is loaded. */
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
<body class="native-form-page"><input type="hidden" name="CSRF-TOKEN" value="${CSRF}"><header class="native-form-patient${data.layout.patientLine === 'screen' ? ' d-print-none' : ''}" id="native-form-patient">FAKE-Moss, FAKE-Robin</header><main id="native-form"></main><script type="application/json" id="native-form-data">${json}</script></body></html>`;
}

/**
 * Answers as the engine does, as far as the browser can see it: receipts, editors, row keys, new tokens. What only a faulty
 * page can send is refused and noted in {@link #faults}, so that every test notices it.
 */
class Backend {
    constructor() {
        this.forms = new Map();
        this.reset();
    }

    /** Between two tests. The opened forms stay, because their pages can still be open. */
    reset() {
        this.requests = [];
        this.queue = {};
        this.invoked = {};
        /** What operations that write have entered in the chart: {content, reply} for each receipt. */
        this.chart = new Map();
        this.isRenumbering = false;
        /** The session is another one than at the opening, so that no editor is known any more. */
        this.isForgetful = false;
        this.isOut = false;
        /** Files of a package that cannot be had now. */
        this.lostAssets = new Set();
        this.faults = [];
        this.earlier = this.forms.size;
    }

    /** The end of a session is also the end of its editors: they do not come back with the next one. */
    set isSignedOut(isOut) {
        this.isOut = isOut;
        this.isForgetful ||= isOut;
    }

    /** Address of a page with this data. */
    add(data, {assets} = {}) {
        const key = 'f' + (this.forms.size + 1);
        // Only a test of the address that says "still open" has it, so that the others can count what the page sends.
        const urls = Object.fromEntries(['save', 'draft', 'invoke', 'report', ...data.isWatched ? ['window'] : []].map(name =>
            [name, `${CONTEXT}/form/native${name[0].toUpperCase()}${name.slice(1)}?form=${key}&demographic_no=1`]));
        const form = {key, assets, data: {...data, urls: {...urls, asset: `${CONTEXT}/form/nativeAsset?form=${key}&path=`, history: '', form: `${CONTEXT}/form/native?form=${key}`,
            latest: `${CONTEXT}/form/native?form=${key}&formId=latest`}}, revision: 0, receipts: new Map(), nextKey: 100, record: null, asked: new Set(), waiting: {...data.waiting}, outdated: data.outdated ?? [],
            offered: new Map(data.chartRefresh.map(({item, answer}) => [item, answer])),
            answers: {values: {...data.answers.values, ...data.initial}, rows: Object.fromEntries(Object.keys(data.groups).map(group => [group, data.answers.rows[group] ?? []]))}};
        form.editor = 0;
        // One draft for a new record and one for each record. The window that was opened last knows those that it can remove.
        form.drafts = new Map(data.draft ? [[data.record.id ?? '', data.draft]] : []);
        form.window = {base: '', drafts: new Map()};
        this.forms.set(key, form);
        return `${CONTEXT}/form/native?form=${key}&formId=${data.record.id ?? 'new'}`;
    }

    /** Behaviour of the next requests of a kind, in order: a function (request, answer) or one of the named ones. */
    next(kind, ...behaviours) { this.queue[kind] = behaviours; }

    bodies(kind) { return this.requests.filter(request => request.kind === kind).map(({body}) => body); }

    /** Runs a part of the engine and turns its refusal into the reply that the page gets. */
    guarded(work) {
        try {
            return work();
        } catch (refused) {
            if (!(refused instanceof door.Refused)) throw refused;
            const {status, code, message, items} = refused;
            // A test can make an editor stale or unknown on purpose. The rest comes only from a fault of the page.
            if (!['stale', 'conflict', 'expired'].includes(code)) this.faults.push(`${status} ${code}: ${message}`);
            return [status, {error: {code: code === 'expired' ? 'invalid' : code, message: 'FAKE ' + message, items}}];
        }
    }

    answer(kind, form, body, how) {
        switch (kind) {
            case 'nativeSave': return this.save(form, body, how);
            case 'nativeDraft': return this.keep(form, body);
            case 'nativeInvoke': return this.invoke(form, body);
            case 'nativeWindow':
                this.editor(form, body.token);
                return [200, {open: body.open}];
            case 'nativeReport': return this.report(form, body);
            default: return [404, {error: {code: 'notFound', message: ''}}];
        }
    }

    /** Editors: a window knows its last two tokens, and the older one can only repeat what it has done already. */
    editor(form, token, isKnown = false) {
        const {readingToken = null} = form.data.editor;
        if (!this.isForgetful) {
            if (token === readingToken) return {isReadOnly: true, isSuperseded: false};
            const isReadOnly = (form.record ?? form.data.record).isReadOnly;
            if (token === 'token-' + form.editor) return {isReadOnly, isSuperseded: false};
            if (form.editor && token === 'token-' + (form.editor - 1)) return {isReadOnly, isSuperseded: true};
        }
        throw isKnown ? new door.Refused(409, 'conflict', 'already done') : new door.Refused(400, 'expired', 'no such editor');
    }

    /** An editor that may change something. */
    writer(form, token) {
        const {isReadOnly, isSuperseded} = this.editor(form, token);
        if (isSuperseded) throw new door.Refused(409, 'stale', 'superseded');
        if (isReadOnly) throw new door.Refused(403, 'denied', 'read-only');
    }

    /** A save makes the next editor of the window. That one goes on with the drafts that are left. */
    advance(form, isLeft) {
        form.editor++;
        form.window = {base: form.record.id, drafts: this.discard(form, isLeft)};
        return form.window.drafts.size > 0;
    }

    /** Removes the drafts of the window, but not one that another window has replaced. @return those that are left */
    discard(form, isLeft = () => false) {
        const own = [...form.window.drafts].filter(([base, draft]) => form.drafts.get(base) === draft);
        for (const [base, draft] of own) if (!isLeft(draft)) form.drafts.delete(base);
        return new Map(own.filter(([, draft]) => isLeft(draft)));
    }

    /** @param isUncertain the database carries the save out, but nobody learns it: the window has no next editor before the repeat */
    save(form, body, {isUncertain = false} = {}) {
        const {data} = form;
        const content = JSON.stringify(body);
        const known = form.receipts.get(body.receipt);
        this.editor(form, body.token, Boolean(known));
        if (known) {
            if (known.content !== content) throw new door.Refused(409, 'conflict', 'another request with this receipt');
            if (known.isWaiting) {
                known.isWaiting = false;
                // DraftService: what the draft has beside the answers of the request is in no record.
                const isSaved = ({set, rows}) => [[set, body.set], [rows, body.rows]].every(([kept, sent]) => Object.entries(kept).every(([name, value]) => JSON.stringify(sent[name]) === JSON.stringify(value)));
                known.reply[1].hasDraft = this.advance(form, draft => body.keepDraft || !form.record.isReadOnly && !isSaved(draft));
            }
            return known.reply;
        }
        this.writer(form, body.token);
        const {lifecycle = {}, checks = []} = data.behaviour;
        const own = lifecycle.submissions?.[body.submission];
        if (!own && !['save', 'saveExit'].includes(body.submission)) throw door.invalid('submission ' + body.submission);
        if ((body.page ?? null) !== null && !data.layout.pages.some(({id}) => id === body.page)) throw door.invalid('page ' + body.page);
        const isComplete = own?.complete ?? (lifecycle.completeOn ?? ['saveExit']).includes(body.submission);
        const {wrong, isEdited, pages} = door.answers(form, body);
        if (body.timed && (isComplete || lifecycle.autosave.mode !== 'revision')) throw door.invalid('a timed save that the form does not have');
        if (body.timed && !isEdited) throw door.invalid('a timed save without a change');
        if (wrong.length) throw new door.Refused(422, 'check', wrong.map(({item}) => item).join(), wrong);
        const unasked = body.accepted.filter(id => !id.includes(':') && !form.asked.has(id) && !checks.some(check => check.id === id));
        if (unasked.length) throw new door.Refused(422, 'check', 'nobody asked ' + unasked.join());

        form.revision++;
        door.store(form, body, () => String(form.nextKey++));
        // A store can give every row of a new revision a new key, as the mapped tables of older forms do.
        if (this.isRenumbering) for (const rows of Object.values(form.answers.rows)) for (const row of rows) row.key = String(form.nextKey++);
        for (const [item, page] of Object.entries(form.waiting)) if (item in body.set || page && (!body.page || page === body.page || pages.has(page))) delete form.waiting[item];
        // A result that was accepted as an earlier one stays one until a save has another answer for it.
        form.outdated = [...form.outdated.filter(({item}) => !(item in body.set)), ...body.accepted.filter(id => id.startsWith('calculation:')).map(id => ({item: id.slice(12), row: null}))];
        const {then = body.submission === 'saveExit' ? 'exit' : 'stay', readOnlyAfter} = own ?? {};
        form.record = {id: String(500 + form.revision), isNew: false, isReadOnly: readOnlyAfter === true, isLatest: true, created: '2026-06-15T09:00:00', edited: '2026-06-15T10:00:00',
            author: 'FAKE Author', origin: 'carlos', complete: isComplete, page: body.page};
        const reply = [200, {record: form.record, token: readOnlyAfter ? null : 'token-' + (form.editor + 1), then, effects: [], results: {}, notices: [],
            rowKeys: Object.fromEntries(Object.entries(form.answers.rows).map(([group, rows]) => [group, rows.map(({key}) => key)])), waiting: {...form.waiting}, outdated: form.outdated,
            links: readOnlyAfter ? {} : form.linksOf?.(form.record.id) ?? data.links}];
        form.receipts.set(body.receipt, {content, reply, isWaiting: isUncertain});
        if (isUncertain) return [500, {error: {code: 'uncertain', message: 'FAKE uncertain'}}];
        reply[1].hasDraft = this.advance(form, () => body.keepDraft);
        return reply;
    }

    keep(form, body) {
        this.writer(form, body.token);
        const isEmpty = body.action === 'discard' || !Object.keys(body.set).length && !Object.keys(body.rows).length;
        if (!isEmpty) {
            if (form.data.behaviour.lifecycle.autosave.mode === 'off') throw door.invalid('a draft that the form does not have');
            // A draft is not checked, but it may only name what the form has.
            door.answers(form, body);
        }
        // Simulate a partial draft. Its excluded rows live only on the server, outside the offered patch.
        if (body.automatic && isEmpty && form.excludedRows && form.window.drafts.has(form.window.base)) {
            const partial = form.window.drafts.get(form.window.base);
            partial.set = {};
            partial.rows = {};
            return [200, {saved: null, hasDraft: true}];
        }
        // DraftService: a new draft takes the place of the others of its window.
        this.discard(form);
        const {window} = form;
        window.drafts = new Map(isEmpty ? [] : [[window.base, {saved: '2026-06-15T10:20:30', page: body.page, isOlder: false, notice: null, set: body.set, rows: body.rows}]]);
        for (const [base, draft] of window.drafts) form.drafts.set(base, draft);
        return [200, {saved: isEmpty ? null : '2026-06-15T10:20:30', hasDraft: window.drafts.size > 0}];
    }

    invoke(form, body) {
        const operation = form.data.behaviour.operations?.[body.operation];
        const known = this.chart.get(body.receipt);
        this.editor(form, body.token, Boolean(known));
        if (!operation) throw door.invalid('operation ' + body.operation);
        // The server answers in this way unless a test asks another question than the opening did, and says so itself.
        const renewed = !['denied', 'failed'].includes(form.data.results?.[body.operation]?.state);
        const reply = [200, {renewed, ...this.invoked[body.operation] ?? {state: 'ok', rows: [], message: null}}];
        if (!operation.writes) return reply;
        const content = JSON.stringify([body.operation, body.input]);
        if (known && known.content !== content) throw new door.Refused(409, 'conflict', 'another request with this receipt');
        if (known) return known.reply;
        this.writer(form, body.token);
        if (reply[1].state === 'ok') this.chart.set(body.receipt, {content, reply, input: body.input});
        return reply;
    }

    report(form, body) {
        const report = form.data.reports[body.report];
        if (body.token) this.editor(form, body.token);
        else if (body.record !== (form.record ?? form.data.record).id) throw new door.Refused(404, 'notFound', 'record ' + body.record);
        if (!report) throw door.invalid('report ' + body.report);
        const wanted = body.selection?.split(',') ?? [];
        // Several stand in the order of the report, each once.
        if (String(report.selections.map(({id}) => id).filter(id => wanted.includes(id))) !== String(wanted)) throw door.invalid('selection ' + body.selection);
        if (body.token) {
            const {wrong, isEdited} = door.answers(form, body);
            const isUnsaved = isEdited || (form.record ?? form.data.record).isNew;
            if (isUnsaved && report.shows !== 'current') throw new door.Refused(422, 'report', 'a report of saved answers');
            if (wrong.length) throw new door.Refused(422, 'report', wrong.map(({item}) => item).join(), wrong);
        }
        return [200, PDF];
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
            const token = form.record?.isReadOnly ? null : 'token-' + form.editor;
            const base = record.id ?? '';
            const draft = form.drafts.get(base) ?? null;
            form.window = {base, drafts: new Map(draft ? [[base, draft]] : [])};
            // A new form of the same patient is opened as this one was. The record has what was saved in it.
            const saved = record === form.record ? {answers: form.answers, initial: {}, waiting: form.waiting, chartRefresh: form.data.chartRefresh.filter(({item}) => form.offered.has(item))} : {};
            return send(200, 'text/html; charset=utf-8', page({...form.data, ...saved, draft, record, editor: {...form.data.editor, token: form.data.editor.token && token}}));
        }
        if (route === 'form/nativeAsset' && form?.assets) {
            const file = path.join(form.assets, path.normalize('/' + url.searchParams.get('path')));
            return fs.existsSync(file) && !this.lostAssets.has(url.searchParams.get('path')) ? send(200, TYPES[path.extname(file)] ?? 'application/octet-stream', fs.readFileSync(file)) : send(404, 'text/plain', '');
        }
        if (request.method === 'POST' && form) {
            // What a window sends while it closes can arrive when the test that opened it is over.
            if (Number(form.key.slice(1)) <= this.earlier) return send(204, 'text/plain', '');
            const chunks = [];
            for await (const chunk of request) chunks.push(chunk);
            const kind = route.replace('form/', '');
            if (this.isOut) {
                response.writeHead(302, {Location: CONTEXT + '/logoutPage'});
                return response.end();
            }
            if (request.headers['csrf-token'] !== CSRF || request.headers['x-requested-with'] !== 'XMLHttpRequest') return send(403, 'text/html', '<h1>Refused</h1>');
            const body = JSON.parse(Buffer.concat(chunks).toString('utf8'));
            this.requests.push({kind, body});
            const answer = how => this.guarded(() => {
                door.form(kind, request.headers['content-type'], body);
                return this.answer(kind, form, body, how);
            });
            const [status, content] = await (this.queue[kind]?.shift() ?? (reply => reply()))(answer, body, response) ?? [];
            // A test can have the server ask something that only the server knows.
            for (const {id} of content?.error?.confirm ?? []) form.asked.add(id);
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
