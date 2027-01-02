/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
'use strict';
// Classic oscarMDS inbox list shell (Index.jsp, Page.jsp, Splitclose.jsp, inboxIndex.js, inboxPage.js)
// is retired in favour of InboxHub. This check keeps verifying in Chromium that the retired files stay
// gone and that the kept shared Search.jsp popup submits to /web/inboxhub/Inboxhub with its real scripts.
//
// Run: node --test scripts/inbox-classic-list-browser-checks.js
const assert = require('node:assert/strict');
const fs = require('node:fs');
const http = require('node:http');
const path = require('node:path');
const {after, before, test} = require('node:test');
const {chromium} = require('playwright');

const ROOT = path.join(__dirname, '..');
const WEBAPP = path.join(ROOT, 'src/main/webapp');
const SEARCH_JSP = path.join(WEBAPP, 'WEB-INF/jsp/oscarMDS/Search.jsp');
const LABELS = Object.fromEntries(fs.readFileSync(path.join(ROOT, 'src/main/resources/oscarResources_en.properties'), 'utf8')
    .split(/\r?\n/).map((line) => /^([\w.-]+)\s*[=:]\s*(.*)$/.exec(line)).filter(Boolean)
    .map(([, key, value]) => [key, value.replace(/\\u([0-9a-fA-F]{4})/g, (_, hex) => String.fromCharCode(parseInt(hex, 16)))]));
const TYPES = {
    '.css': 'text/css; charset=utf-8',
    '.gif': 'image/gif',
    '.ico': 'image/x-icon',
    '.js': 'application/javascript; charset=utf-8',
    '.png': 'image/png',
};
const RETIRED_FILES = [
    'WEB-INF/jsp/oscarMDS/Index.jsp',
    'WEB-INF/jsp/oscarMDS/Page.jsp',
    'WEB-INF/jsp/oscarMDS/Splitclose.jsp',
    'js/mds/inboxIndex.js',
    'js/mds/inboxPage.js',
];

let browser;
before(async () => {
    browser = await chromium.launch({
        headless: true,
        ...(process.env.PLAYWRIGHT_BROWSER_PATH ? {executablePath: process.env.PLAYWRIGHT_BROWSER_PATH} : {}),
    });
});
after(async () => {
    if (browser) {
        await browser.close();
    }
});

function label(key) {
    assert.ok(Object.hasOwn(LABELS, key), `No English text for ${key}`);
    return LABELS[key];
}

function searchHtml() {
    return fs.readFileSync(SEARCH_JSP, 'utf8')
        .replace(/<%--[\s\S]*?--%>/g, '')
        .replace(/<%@[\s\S]*?%>/g, '')
        .replace(/<fmt:setBundle[^>]*\/>/g, '')
        .replace(/<carlos:scriptPolicy\/>/g, '')
        .replace(/<carlos:stylesheet\s+href="([^"]+)"\/>/g, '<link rel="stylesheet" href="$1"/>')
        .replace(/<carlos:script\s+src="([^"]+)"([^>]*)\/>/g, '<script src="$1"$2></script>')
        .replace(/<fmt:message\s+key=(["'])([^"']+)\1\s*\/>/g, (_, _quote, key) => label(key))
        .replace(/\$\{pageContext\.request\.contextPath\}/g, '')
        .replace(/\$\{pageContext\.response\.locale\.language\}/g, 'en')
        .replace(/\$\{carlos:forHtmlAttribute\(page\.providerNo\)\}/g, '999998');
}

function startSearchServer() {
    const received = [];
    const html = searchHtml();
    const server = http.createServer((req, res) => {
        const url = new URL(req.url, 'http://127.0.0.1');
        if (url.pathname === '/oscarMDS/ViewSearch' && req.method === 'GET') {
            res.writeHead(200, {'Content-Type': 'text/html; charset=utf-8'});
            res.end(html);
            return;
        }
        if (url.pathname === '/web/inboxhub/Inboxhub' && req.method === 'POST') {
            let body = '';
            req.setEncoding('utf8');
            req.on('data', (chunk) => {
                body += chunk;
            });
            req.on('end', () => {
                const params = Object.fromEntries(new URLSearchParams(body));
                received.push({method: req.method, path: url.pathname, params});
                res.writeHead(200, {'Content-Type': 'text/html; charset=utf-8'});
                res.end('<!DOCTYPE html><html lang="en"><body><main id="inboxhub-landing">OK</main></body></html>');
            });
            return;
        }
        if (url.pathname === '/documentManager/InboxManageIndex') {
            received.push({method: req.method, path: url.pathname, params: {}});
            res.writeHead(404, {'Content-Type': 'text/plain; charset=utf-8'});
            res.end('retired');
            return;
        }
        if (url.pathname === '/provider/SearchProviderForLab') {
            res.writeHead(200, {'Content-Type': 'application/json; charset=utf-8'});
            res.end('[]');
            return;
        }
        const safePath = path.resolve(WEBAPP, '.' + decodeURIComponent(url.pathname));
        if (safePath.startsWith(WEBAPP + path.sep) && fs.existsSync(safePath) && fs.statSync(safePath).isFile()) {
            const type = TYPES[path.extname(safePath)] || 'application/octet-stream';
            res.writeHead(200, {'Content-Type': type});
            fs.createReadStream(safePath).pipe(res);
            return;
        }
        res.writeHead(404, {'Content-Type': 'text/plain; charset=utf-8'});
        res.end('not found');
    });
    return new Promise((resolve, reject) => {
        server.on('error', reject);
        server.listen(0, '127.0.0.1', () => {
            const {port} = server.address();
            resolve({server, baseUrl: `http://127.0.0.1:${port}`, received});
        });
    });
}

test('shouldKeepRetiredClassicInboxFilesRemoved', () => {
    for (const relPath of RETIRED_FILES) {
        assert.equal(fs.existsSync(path.join(WEBAPP, relPath)), false, `Retired classic inbox file returned: ${relPath}`);
    }
});

test('shouldSubmitLegacyLabSearchToInboxhub_inChromium', async () => {
    const {server, baseUrl, received} = await startSearchServer();
    const pageErrors = [];
    const context = await browser.newContext();
    try {
        const page = await context.newPage();
        page.on('pageerror', (error) => pageErrors.push(error.message));
        await page.goto(`${baseUrl}/oscarMDS/ViewSearch`);
        const action = await page.locator('#searchFrm').getAttribute('action');
        assert.equal(action, '/web/inboxhub/Inboxhub');
        assert.notEqual(action, '/documentManager/InboxManageIndex');
        await page.fill('#lname', 'FAKE-LAST');
        await page.fill('#fname', 'FAKE-FIRST');
        await page.fill('#hnum', '9999999999');
        await page.check('#searchProviderAll');
        await Promise.all([
            page.waitForSelector('#inboxhub-landing'),
            page.click('input[type="submit"]'),
        ]);
        assert.equal(pageErrors.length, 0, `Unexpected browser errors: ${pageErrors.join('; ')}`);
        assert.equal(received.length, 1);
        assert.equal(received[0].method, 'POST');
        assert.equal(received[0].path, '/web/inboxhub/Inboxhub');
        assert.equal(received[0].params.providerNo, '999998');
        assert.equal(received[0].params.lname, 'FAKE-LAST');
        assert.equal(received[0].params.fname, 'FAKE-FIRST');
        assert.equal(received[0].params.hnum, '9999999999');
        assert.equal(received[0].params.searchProviderAll, '-1');
        assert.equal(received[0].params.searchProviderNo, '-1');
    } finally {
        await context.close();
        await new Promise((resolve) => server.close(resolve));
    }
});
