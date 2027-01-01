/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');

const source = fs.readFileSync(path.join(__dirname,
    '../src/main/webapp/WEB-INF/jsp/messenger/DisplayMessages.jsp'), 'utf8');
const assembler = fs.readFileSync(path.join(__dirname,
    '../src/main/java/io/github/carlos_emr/carlos/messenger/pageUtil/MessageListViewModelAssembler.java'), 'utf8');

const TAB_PROPS = { 0: 'inboxUrl', 1: 'sentUrl', 2: 'deletedUrl' };

// Verify the JSP binds each native mailbox tab to the view-model property and render the actual
// LocalAddress query sequence from MessageListViewModelAssembler#buildTabUrl. Unknown params fail closed.
function nativeTab(boxType, orderby, filter, scheduleNav) {
    const prop = TAB_PROPS[boxType];
    assert.ok(prop, 'known mailbox type: ' + boxType);
    const tabPattern = new RegExp('<a\\s+class="nav-link[^"]*"\\s+href="\\$\\{carlos:forHtmlAttribute\\(page\\.'
        + prop + '\\)\\}"');
    assert.match(source, tabPattern, 'native mailbox tab binds page.' + prop);
    assert.match(assembler, new RegExp('String ' + prop + ' = buildTabUrl\\(ctx, ' + boxType
        + ', scheduleNav, filter, orderby\\);'), 'assembler builds ' + prop + ' with boxType ' + boxType);
    const methodMatch = assembler.match(/private static String buildTabUrl\([^)]*\)\s*\{([\s\S]*?)\n    \}/);
    assert.ok(methodMatch, 'buildTabUrl exists in MessageListViewModelAssembler');
    const body = methodMatch[1];
    assert.match(body, /LocalAddress\.of\(ctx \+ "\/messenger\/DisplayMessages"\)/);
    const params = new URLSearchParams();
    const exprValues = {
        boxType: String(boxType),
        'MessengerScheduleNavService.ENABLED': '1',
        'filter == null ? "" : filter': filter,
        orderby
    };
    const keyValues = {
        'MessengerScheduleNavService.PARAM': 'scheduleNav'
    };
    const withCalls = [...body.matchAll(/\.with\(([^,]+),\s*([^)]+)\)/g)];
    assert.ok(withCalls.length === 4, 'expected 4 query params in buildTabUrl, found ' + withCalls.length);
    for (const [, rawKey, rawVal] of withCalls) {
        const keyLiteral = rawKey.trim();
        const key = keyLiteral.startsWith('"') ? keyLiteral.slice(1, -1) : keyValues[keyLiteral];
        assert.ok(key, 'known query param key: ' + keyLiteral);
        if (key === 'scheduleNav' && !scheduleNav) continue;
        const valExpr = rawVal.trim();
        assert.ok(Object.hasOwn(exprValues, valExpr), 'known query param value: ' + valExpr);
        params.append(key, exprValues[valExpr]);
    }
    return new URL('/carlos/messenger/DisplayMessages?' + params.toString(), 'https://clinic.test');
}

for (const boxType of [0, 1, 2]) {
    for (const orderby of ['subject', '!subject', '!date']) {
        test(`native mailbox ${boxType} retains ${orderby} and exact search/schedule state`, () => {
            const filter = 'FAKE patient & orderby=!from + café #?="';
            const url = nativeTab(boxType, orderby, filter, true);
            assert.equal(url.pathname, '/carlos/messenger/DisplayMessages');
            assert.deepEqual([...url.searchParams], [
                ['boxType', String(boxType)], ['scheduleNav', '1'],
                ['searchString', filter], ['orderby', orderby]
            ]);
            assert.equal(url.hash, '');
        });
    }
}

test('moving through Sent, Deleted and Inbox keeps the selected descending Subject order', () => {
    let orderby = '!subject';
    for (const boxType of [1, 2, 0]) {
        const url = nativeTab(boxType, orderby, '', false);
        orderby = url.searchParams.get('orderby') || '!date';
        assert.equal(orderby, '!subject');
        assert.equal(url.searchParams.has('scheduleNav'), false);
        assert.equal(url.searchParams.get('searchString'), '');
    }
});

test('bulk operations submit CSRF-protected POSTs while navigation stays free of mutation buttons', () => {
    const messages = source.match(/<form[^\n]*id="msgList">([\s\S]*?)<\/form>/);
    assert.ok(messages);
    assert.match(messages[0], /method="post"/);
    assert.match(messages[0], /action="\$\{carlos:forHtmlAttribute\(page\.listFormAction\)\}"/);
    // The shared CsrfGuardScriptInjectionFilter populates the POST token.
    assert.doesNotMatch(messages[1], /<csrf:tokenname\/>/);
    assert.match(assembler, /String listBase = ctx \+ "\/messenger\/";/);
    assert.match(assembler, /buildActionUrl\(listBase \+ "DisplayMessages", pageType, orderby, filter\)/);
    for (const [address, prop] of [
        ['ArchiveMessages', 'archiveAction'],
        ['MarkMessagesRead', 'markReadAction'],
        ['MarkMessagesUnread', 'markUnreadAction'],
        ['ReDisplayMessages', 'restoreAction']
    ]) {
        assert.match(assembler, new RegExp('String ' + prop + ' = buildActionUrl\\(listBase \\+ "'
            + address + '", pageType, orderby, filter\\);'));
        const buttons = messages[1].match(new RegExp('<button formaction="\\$\\{carlos:forHtmlAttribute\\(page\\.'
            + prop + '\\)\\}" type="submit"', 'g')) || [];
        assert.equal(buttons.length, 2, address + ' above and below the list');
        assert.doesNotMatch(source, new RegExp('href="[^"\\n]*/messenger/' + address));
    }
});

test('"all messages" below the messages of a patient stays with this patient and keeps the order', () => {
    const page = fs.readFileSync(path.join(__dirname,
        '../src/main/webapp/WEB-INF/jsp/messenger/DisplayDemographicMessages.jsp'), 'utf8');
    const link = page.match(/<a\s+href="((?:(?!<a\s)[\s\S])*?)">\s*<fmt:message key="messenger\.DisplayMessages\.msgAllMessage"\/>/);
    assert.ok(link, 'the link exists');
    assert.equal(link[1], '${carlos:forHtmlAttribute(page.allMessagesUrl)}');
    assert.match(assembler,
        /String allMessagesUrl = !moreMessages && messages\.size\(\) >= INITIAL_DEMOGRAPHIC_DISPLAY\s*\?\s*buildPatientSortUrl\(ctx, safeDemoNo, orderby, "true"\)\s*:\s*null;/);
    const methodMatch = assembler.match(/private static String buildPatientSortUrl\([^)]*\)\s*\{([\s\S]*?)\n    \}/);
    assert.ok(methodMatch, 'buildPatientSortUrl exists in MessageListViewModelAssembler');
    const body = methodMatch[1];
    assert.match(body, /LocalAddress\.of\(ctx \+ "\/messenger\/DisplayDemographicMessages"\)/);
    const values = { demoNo: '42', orderby: '!date', moreMessages: 'true' };
    const query = [...body.matchAll(/\.with\("([^"]+)",\s*(\w+)\)/g)].map(([, k, v]) => {
        assert.ok(Object.hasOwn(values, v), 'known buildPatientSortUrl arg: ' + v);
        return k + '=' + values[v];
    }).join('&');
    const address = '/carlos/messenger/DisplayDemographicMessages?' + query;
    assert.equal(address, '/carlos/messenger/DisplayDemographicMessages?demographic_no=42&orderby=!date&moreMessages=true');
});
