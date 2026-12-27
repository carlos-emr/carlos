/* Copyright (c) 2026 CARLOS Contributors. */
/* SPDX-License-Identifier: GPL-3.0-or-later */
const assert = require('node:assert/strict');
const test = require('node:test');

const { TOP_MAX, normalizeLayout, partition } =
  require('../src/main/webapp/js/chartspace/chartspace-layout.js');

// The regions only, for comparing placements without the modes map.
function regions(out) {
  return { top: out.top, left: out.left, right: out.right, hidden: out.hidden, off: out.off };
}
const NONE = { top: [], left: [], right: [], hidden: [], off: [] };

test('normalizeLayout drops unknown ids and duplicates, first region wins', () => {
  const out = normalizeLayout({ top: ['a', 'x'], right: ['a', 'b'] }, ['a', 'b']);
  assert.deepEqual(regions(out), { ...NONE, top: ['a'], right: ['b'] });
  assert.deepEqual(out.modes, { a: 'auto', b: 'auto' });
});

test('normalizeLayout caps top at 12 and moves the overflow to the start of right', () => {
  const ids = Array.from({ length: 14 }, (_, i) => 'b' + i);
  const out = normalizeLayout({ top: ids, right: ['f'] }, ids.concat('f'));
  assert.equal(TOP_MAX, 12);
  assert.deepEqual(out.top, ids.slice(0, 12));
  assert.deepEqual(out.right, ['b12', 'b13', 'f']);
});

test('sizesOf keeps whole sizes in range, drops the rest, and leaves the notes 30 percent', () => {
  const { sizesOf } = require('../src/main/webapp/js/chartspace/chartspace-layout.js');
  assert.deepEqual(sizesOf({ left: 25, right: 30, topRows: 18, topColumns: 3 }), { left: 25, right: 30, topRows: 18, topColumns: 3 });
  assert.deepEqual(sizesOf({ left: 9, right: 41, topRows: 2.5, topColumns: 5, css: 'x' }), {});
  assert.deepEqual(sizesOf({ left: 40, right: 40 }), { left: 40, right: 30 });
  assert.deepEqual(sizesOf(null), {});
  assert.deepEqual(sizesOf({ left: '20' }), {});
  assert.deepEqual(sizesOf({ topRows: 0 }), { topRows: 0 }, 'no rows above the notes is a height');
  assert.deepEqual(sizesOf({ topRows: -1 }), {});
});

test('normalizeLayout tolerates missing or non-array regions and boxes', () => {
  assert.deepEqual(regions(normalizeLayout(null, ['a'])), NONE);
  assert.deepEqual(regions(normalizeLayout({ top: 'a', left: {}, right: 7, boxes: 'x' }, ['a'])), NONE);
  assert.deepEqual(normalizeLayout({ right: ['a'], boxes: { a: 'tuck' } }, ['a']).modes, { a: 'auto' });
});

test('normalizeLayout returns a fresh object and never mutates the server layout', () => {
  const server = Object.freeze({ version: 2, top: [], left: [], right: Object.freeze(['allergies', 'medications']) });
  const out = normalizeLayout(server, ['allergies']);
  assert.notEqual(out.right, server.right);
  assert.deepEqual(regions(out), { ...NONE, right: ['allergies'] }, 'the version field is not a region');
  out.right.push('zzz');
  assert.deepEqual(server.right, ['allergies', 'medications']);
});

test('normalizeLayout sends tucked blocks to hidden and off blocks to off, keeping each mode', () => {
  const out = normalizeLayout({
    left: ['a', 'b'], right: ['c', 'd', 'e'],
    boxes: { a: { mode: 'tuck' }, c: { mode: 'off' }, d: { mode: 'always' }, e: { mode: 'bogus' } }
  }, ['a', 'b', 'c', 'd', 'e']);
  assert.deepEqual(regions(out), { ...NONE, left: ['b'], right: ['d', 'e'], hidden: ['a'], off: ['c'] });
  assert.deepEqual(out.modes, { a: 'tuck', b: 'auto', c: 'off', d: 'always', e: 'auto' });
});

test('normalizeLayout reads an older layout\'s hidden list as tucked', () => {
  const out = normalizeLayout({ right: ['a'], hidden: ['b', 'a', 'x'] }, ['a', 'b']);
  assert.deepEqual(regions(out), { ...NONE, right: ['a'], hidden: ['b'] });
  assert.equal(out.modes.b, 'tuck');
});

test('partition auto-hides EMPTY blocks but never NO_ACCESS, ERROR or LOADING', () => {
  const out = partition(
    normalizeLayout({ right: ['a', 'b', 'c', 'd'] }, ['a', 'b', 'c', 'd']),
    { a: 'EMPTY', b: 'NO_ACCESS', c: 'ERROR', d: 'LOADING' });
  assert.deepEqual(out.right, ['b', 'c', 'd']);
  assert.deepEqual(out.hidden, ['a']);
  assert.equal(out.hiddenHasData, false);
});

test('partition keeps an "always" block in its column even when EMPTY', () => {
  const out = partition(normalizeLayout({ left: ['a'], boxes: { a: { mode: 'always' } } }, ['a']), { a: 'EMPTY' });
  assert.deepEqual(out.left, ['a']);
  assert.deepEqual(out.hidden, []);
});

test('partition never hides data silently: an off block with data goes to hidden, an empty one nowhere', () => {
  const layout = normalizeLayout({ right: ['a', 'b', 'c'], boxes: { a: { mode: 'off' }, b: { mode: 'off' }, c: { mode: 'off' } } },
    ['a', 'b', 'c']);
  const out = partition(layout, { a: 'OK', b: 'EMPTY', c: 'LOADING' });
  assert.deepEqual(out.hidden, ['a']);
  assert.deepEqual(out.right, []);
  assert.equal(out.hiddenHasData, true);
});

test('partition flags hiddenHasData only when a hidden block has data', () => {
  const layout = normalizeLayout({ right: ['a'], boxes: { a: { mode: 'tuck' } } }, ['a']);
  assert.equal(partition(layout, { a: 'OK' }).hiddenHasData, true);
  assert.equal(partition(layout, { a: 'EMPTY' }).hiddenHasData, false);
});

test('normalizeLayout keeps ids that collide with Object.prototype members', () => {
  const out = normalizeLayout(
    { top: ['constructor', 'toString'], right: ['a'], boxes: {} },
    ['constructor', 'toString', 'a']);
  assert.deepEqual(regions(out), { ...NONE, top: ['constructor', 'toString'], right: ['a'] });
  assert.deepEqual(out.modes, { constructor: 'auto', toString: 'auto', a: 'auto' }, 'no inherited mode is read');
});

test('normalizeLayout keeps the left column, in order, between top and right', () => {
  const out = normalizeLayout({ top: ['t'], left: ['b', 'a', 't'], right: ['a', 'r'] }, ['t', 'a', 'b', 'r']);
  assert.deepEqual(regions(out), { ...NONE, top: ['t'], left: ['b', 'a'], right: ['r'] });
});

test('partition auto-hides an EMPTY block of the left column too', () => {
  const out = partition(normalizeLayout({ left: ['a', 'b'] }, ['a', 'b']), { a: 'EMPTY', b: 'OK' });
  assert.deepEqual(out.left, ['b']);
  assert.deepEqual(out.hidden, ['a']);
});

test('the layout module keeps no preset of its own: the server sends the layout', () => {
  assert.equal(require('../src/main/webapp/js/chartspace/chartspace-layout.js').PRESET, undefined);
  assert.deepEqual(regions(normalizeLayout(undefined, ['allergies'])), NONE);
});

test('chartSpace.jsp keeps the presentation contract', () => {
  const fs = require('node:fs');
  const path = require('node:path');
  const jsp = fs.readFileSync(path.join(__dirname,
    '../src/main/webapp/WEB-INF/jsp/chartspace/chartSpace.jsp'), 'utf8');
  assert.equal(jsp.split('<fmt:setBundle basename="oscarResources"/>').length - 1, 1);
  assert.ok(jsp.includes('<%@ taglib uri="carlos" prefix="carlos" %>'));
  ['<e:', 'Encode.', '<c:out'].forEach((s) => assert.ok(!jsp.includes(s), s));
  assert.ok(!/(src|href)="[^"]*\.jsp"/.test(jsp));
  // Patient identity: title and heading come from csPage.patientName/csPage.patientAge, always via carlos:encode.
  // The chart's title (the template editor's names no patient: ChartSpace's own and the editor's).
  const title = /<c:otherwise><title>([\s\S]*?)<\/title><\/c:otherwise>/.exec(jsp)[1];
  assert.ok(jsp.includes('<c:when test="${not empty csPage.sample}"><title><carlos:encode value="${csTemplateTitle}"/> &middot; <carlos:encode value="${csTitle}"/></title></c:when>'),
    'the template editor\'s title names no patient');
  assert.ok(title.includes('<carlos:encode value="${csPage.patientName}"/>'), 'title uses csPage.patientName');
  const sepEl = "${empty csPage.patientAge ? '' : ' &middot; '}";
  assert.ok(title.includes(sepEl + '<carlos:encode value="${csPage.patientAge}"/> &middot; <carlos:encode value="${csTitle}"/>'),
    'title separates name, age and ChartSpace with a constant separator outside carlos:encode');
  assert.ok(!title.includes('<c:') && !title.includes('.concat('), 'title uses no core taglib or concat');
  // The header items (chartspace-header.js): the h1 holds the name alone, the age is its own item,
  // drawn only when there is one.
  const h1 = /<h1 class="cs-title" data-header-item="name">([\s\S]*?)<\/h1>/.exec(jsp)[1];
  assert.equal(h1, '<carlos:encode value="${csPage.patientName}"/>', 'h1 holds the encoded name only');
  assert.ok(jsp.includes('<c:if test="${not empty csPage.patientAge}">\n        <span class="cs-patient-age" data-header-item="age">'
    + '<carlos:encode value="${csPage.patientAge}"/></span>'), 'the age is an item of its own, only with an age');
  assert.ok(jsp.includes('<%@ include file="/WEB-INF/jspf/bootstrap-css.jspf" %>'));
  assert.ok(jsp.includes('${carlos:forHtmlAttribute(pageContext.request.contextPath)}/share/css/global.css'));
  assert.ok(!jsp.includes('/library/bootstrap/'), 'Bootstrap asset versions belong in the shared include');
  // Every external script of the page, in order: each is loaded through the encoded context path,
  // like the stylesheet links, including the linked initializer.
  const scriptSrcs = Array.from(jsp.matchAll(/<script\s+src="([^"]*)"/g), (m) => m[1]);
  const SCRIPTS = ['chartspace-layout.js', 'chartspace-header.js', 'chartspace-edit.js', 'chartspace-block-fetch.js', 'chartspace-tip.js', 'chartspace-allergies.js',
    'chartspace-medications.js', 'chartspace-preventions.js', 'chartspace-rows.js', 'chartspace-ocean.js', 'chartspace-photo.js', 'chartspace-notes.js',
    'chartspace-search.js', 'chartspace-note-hits.js', 'chartspace-widgets.js', 'chartspace.js', 'chartspace-init.js'];
  // The encounter notes: the legacy notes-only page in a titled frame, its URL attribute-encoded.
  assert.ok(jsp.includes('<iframe id="cs-notes-frame" class="cs-notes-frame" title="<carlos:encode value="${csNotesTitle}" context="htmlAttribute"/>"'));
  // The template editor: a placeholder in the frame's place, which names no patient.
  assert.ok(jsp.includes('<div id="cs-notes-frame" class="cs-notes-frame cs-notes-template"><p><carlos:encode value="${csTemplateNotes}"/></p></div>'));
  assert.ok(jsp.includes('src="<carlos:encode value="${csPage.chart.notesUrl}" context="htmlAttribute"/>"></iframe>'));
  assert.ok(!jsp.includes('notesPlaceholder'), 'the read-only placeholder is gone');
  // The Ocean toolbar's loader and its jQuery, only behind csPage.ocean.script, with the host URI-encoded.
  const ocean = /<c:if test="\$\{csPage\.ocean\.script\}">([\s\S]*?)<\/c:if>/.exec(jsp)[1];
  // The template editor's invented rows (chartspace-samples.js), only on its page, right after the
  // shared block request they replace.
  const samples = /<c:if test="\$\{not empty csPage\.sample\}">\n<%--[^]*?--%>\n<script src="([^"]*)" integrity="sha384-[^"]+"><\/script>\n<\/c:if>/.exec(jsp);
  assert.ok(samples, 'the samples script is only on the template page');
  assert.equal(samples[1], '${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/chartspace/chartspace-samples.js'
    + '?v=${carlos:forUriComponent(csPage.assetVersion)}');
  assert.ok(jsp.indexOf('chartspace-block-fetch.js') < samples.index && samples.index < jsp.indexOf('chartspace-tip.js'));
  assert.deepEqual(Array.from(ocean.matchAll(/<script\s+(?:id="mainScript"\s+)?src="([^"]*)"/g), (m) => m[1]), [
    '${carlos:forHtmlAttribute(pageContext.request.contextPath)}/library/jquery/jquery-3.7.1.min.js',
    '${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/custom/ocean/cme.js']);
  assert.ok(ocean.includes('ocean-host="${carlos:forUriComponent(csPage.ocean.host)}"'));
  const init = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/chartspace/chartspace-init.js'), 'utf8');
  assert.ok(init.includes("window.section = 'chartspace'") && jsp.indexOf('chartspace-init.js') < jsp.indexOf('id="mainScript"'),
    'section named before the loader');
  assert.deepEqual(scriptSrcs.filter((src) => !ocean.includes(src) && src !== samples[1]), SCRIPTS
    .map((f) => '${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/chartspace/' + f
      + '?v=${carlos:forUriComponent(csPage.assetVersion)}'), 'each script carries the deploy version');
  // The layout editor is loaded only when it is needed (chartspace.js startEditor), with the same version.
  assert.ok(jsp.includes('data-editor-src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/chartspace/chartspace-editor.js?v=${carlos:forUriComponent(csPage.assetVersion)}"'),
    'the editor script is named for chartspace.js, not loaded with the page');
  assert.ok(jsp.includes('/css/chartspace.css?v=${carlos:forUriComponent(csPage.assetVersion)}"'));
  // The shared block request loads before the blocks that use it, and the shell last.
  assert.ok(jsp.includes('data-catalogue="${carlos:forHtmlAttribute(csPage.layout.catalogueJson)}"'));
  assert.ok(jsp.includes('data-legacy-boxes="${carlos:forHtmlAttribute(csPage.chart.legacyBoxesJson)}"'));
  assert.ok(jsp.includes('id="cs-layout-unavailable"') && jsp.includes('csPage.layout.unavailable'));
  const order = SCRIPTS.map((f) => jsp.indexOf('/js/chartspace/' + f));
  assert.ok(order.every((at, i) => at > -1 && (i === 0 || order[i - 1] < at)), String(order));
  ['cs-top', 'cs-left', 'cs-right', 'cs-hidden-toggle', 'cs-hidden-panel', 'cs-announcer']
    .forEach((id) => assert.ok(jsp.includes('id="' + id + '"'), id));
  assert.ok(jsp.includes('<html lang="${pageContext.request.locale.language}">'));
  assert.ok(jsp.includes('data-layout="${carlos:forHtmlAttribute(csPage.layout.json)}"'), 'layout passed encoded');
  assert.ok(jsp.includes('id="cs-layout"'), 'the layout element can collapse an empty side column');
  assert.ok(jsp.includes('<fmt:message key="${csPage.layout.labelKey}" var="csLayoutName"/>'), 'layout name from the bundle');
});

function readJsp() {
  const fs = require('node:fs');
  const path = require('node:path');
  return fs.readFileSync(path.join(__dirname,
    '../src/main/webapp/WEB-INF/jsp/chartspace/chartSpace.jsp'), 'utf8');
}

test('JSP offers the presets in the layout editor only, the current one selected', () => {
  const jsp = readJsp();
  const at = jsp.indexOf('id="cs-layout-preset"');
  assert.ok(at > -1, 'preset select present');
  // In the layout editor's bar, shown only while editing.
  const wrapper = jsp.lastIndexOf('<div id="cs-edit-bar" class="cs-edit-bar cs-edit-only">', at);
  assert.ok(wrapper > -1 && at - wrapper < 900, 'inside the edit-only bar');
  assert.ok(jsp.includes("${csPreset.id() == csPage.layout.presetId ? ' selected' : ''}"), 'current preset selected');
  assert.ok(jsp.lastIndexOf('<c:if test="${not empty csPage.sample}">', wrapper) > -1
    && jsp.lastIndexOf('<c:if test="${not empty csPage.sample}">', wrapper) > jsp.lastIndexOf('</c:if>', wrapper),
    'only in the template editor: a chart opens that editor rather than editing in place');
});

test('JSP renders the hidden toggle disabled in static HTML', () => {
  const m = readJsp().match(/<button[^>]*id="cs-hidden-toggle"[^>]*>/);
  assert.ok(m, 'toggle tag present');
  assert.match(m[0], /\sdisabled(\s|>|=)/);
});

test('CSS styles the patient age as normal-weight, name-coloured text', () => {
  const fs = require('node:fs');
  const path = require('node:path');
  const css = fs.readFileSync(path.join(__dirname, '../src/main/webapp/css/chartspace.css'), 'utf8');
  const m = /\.cs-patient-age\s*\{([^}]*)\}/.exec(css);
  assert.ok(m, '.cs-patient-age rule present');
  ['font-weight: 400', 'color: inherit'].forEach((d) => assert.ok(m[1].includes(d), d));
});

test('JSP declares the core taglib only for the layout controls, and no redundant setLocale', () => {
  const jsp = readJsp();
  assert.equal(jsp.split('prefix="c"').length - 1, 1, 'core taglib declared once');
  // Every core tag guards the layout editor's bar (csPage.layout.canEdit, with the clinic buttons behind
  // csPage.layout.canSaveClinic), the age item (drawn only with an age), the Edit layout item and its
  // could-not-load message, or the Ocean toolbar's loader behind csPage.ocean.script.
  // The template editor (not empty csPage.sample) adds its sample chooser, its banner and its samples script.
  const tests = Array.from(jsp.matchAll(/<c:if test="\$\{([^}]*)\}">/g), (m) => m[1]);
  assert.deepEqual(tests, ['not empty csPage.sample', 'not empty csPage.sample', 'csPage.layout.canSaveClinic', 'not empty csPage.sample', 'not empty csPage.patientAge',
    'csPage.layout.canEdit', 'csPage.layout.canEdit', 'not empty csPage.sample', 'csPage.ocean.script']);
  // The c:forEach lists the presets, and the template editor's sample patients, in the layout editor.
  assert.equal(jsp.split('<c:forEach').length - 1, 2, 'two c:forEach');
  assert.ok(jsp.includes('<c:forEach var="csPreset" items="${csPage.layout.presets()}">'), 'the preset choices');
  assert.ok(jsp.includes('<c:forEach var="csSample" items="${csPage.sample.choices()}">'), 'the sample patients');
  // Each c:choose picks between the chart and the template editor: the title, the links to the
  // patient's pages and the notes frame. The inline script has none: it must parse as it is.
  const whens = Array.from(jsp.matchAll(/<c:when test="\$\{([^}]*)\}">/g), (m) => m[1]);
  assert.deepEqual(whens, ['not empty csPage.sample', 'not empty csPage.sample', 'not empty csPage.sample']);
  assert.equal(jsp.split('<c:choose>').length - 1, 3);
  assert.ok(!/<c:(?!if\b|forEach\b|choose\b|when\b|otherwise\b)/.test(jsp.replace(/<\/c:(if|forEach|choose|when|otherwise)>/g, '')),
    'only c:if, c:forEach and c:choose are used');
  assert.ok(!jsp.includes('fmt:setLocale'), 'no fmt:setLocale');
});

test('JSP always includes the CSRF bootstrap: every provider may search the notes (a POST)', () => {
  const jsp = readJsp();
  const at = jsp.indexOf('<%@ include file="/WEB-INF/jspf/csrf-token.jspf" %>');
  assert.ok(at > -1);
  assert.ok(jsp.lastIndexOf('<c:if', at) < jsp.lastIndexOf('</c:if>', at) || jsp.lastIndexOf('<c:if', at) === -1,
    'not inside any guard');
});

test('JSP has one page-level polite status announcer outside the hidden panel', () => {
  const jsp = readJsp();
  const tags = jsp.match(/<div[^>]*id="cs-announcer"[^>]*>/g) || [];
  assert.equal(tags.length, 1);
  assert.match(tags[0], /role="status"/);
  assert.match(tags[0], /aria-live="polite"/);
  assert.match(tags[0], /class="visually-hidden"/);
  const panel = jsp.slice(jsp.indexOf('id="cs-hidden-panel"'), jsp.indexOf('</section>', jsp.indexOf('id="cs-hidden-panel"')));
  assert.ok(!panel.includes('cs-announcer'), 'announcer is not inside the hidden panel');
});

test('JSP makes the hidden panel title programmatically focusable', () => {
  const m = readJsp().match(/<h2[^>]*id="cs-hidden-title"[^>]*>/);
  assert.ok(m, 'panel title present');
  assert.match(m[0], /tabindex="-1"/);
});

test('JSP passes the announce messages to the shell, JavaScript-encoded', () => {
  const jsp = readJsp();
  ['announceLoaded', 'announceEmpty', 'announceNoAccess', 'announceError'].forEach((k) => {
    const cap = 'csA' + k.slice(1);
    assert.ok(jsp.includes('<fmt:message key="chartspace.chartSpace.' + k + '" var="' + cap + '"/>'), k);
    assert.ok(jsp.includes('<span data-label="' + k + '"><carlos:encode value="${' + cap + '}"/></span>'), k);
  });
});

test('partition brings tucked and off blocks with matches back to their column, in layout order', () => {
  const layout = normalizeLayout({
    left: ['a', 'b', 'c', 'd'],
    boxes: { a: { mode: 'tuck' }, c: { mode: 'off' }, d: { mode: 'tuck' } }
  }, ['a', 'b', 'c', 'd']);
  const statuses = { a: 'OK', b: 'OK', c: 'OK', d: 'OK' };
  const out = partition(layout, statuses, { a: 2, b: 0, c: 1, d: 0 });
  assert.deepEqual(out.left, ['a', 'b', 'c']);
  assert.deepEqual(out.hidden, ['d'], 'a tucked block without a match stays in More boxes');
  assert.equal(out.hiddenHasData, true);
});

test('partition without matches places blocks as before the search', () => {
  const layout = normalizeLayout({ left: ['a', 'b'], boxes: { a: { mode: 'tuck' } } }, ['a', 'b']);
  assert.deepEqual(partition(layout, { a: 'OK', b: 'OK' }, null).left, ['b']);
  assert.deepEqual(partition(layout, { a: 'OK', b: 'OK' }, {}).hidden, ['a'], 'no matches: nothing moves');
});

test('partition keeps an empty block hidden during a search and reads no inherited match count', () => {
  const layout = normalizeLayout({ right: ['toString', 'b'] }, ['toString', 'b']);
  const out = partition(layout, { toString: 'EMPTY', b: 'OK' }, { b: 1 });
  assert.deepEqual(out.right, ['b']);
  assert.deepEqual(out.hidden, ['toString']);
});

test('title bars are tight and slightly rounded, from variables', () => {
  const fs = require('node:fs');
  const path = require('node:path');
  const css = fs.readFileSync(path.join(__dirname, '../src/main/webapp/css/chartspace.css'), 'utf8');
  ['--cs-head-h: calc(1rem - 2px);', '--cs-head-pad-x: calc(.5rem - 1px);', '--cs-head-radius: 2px;']
    .forEach((d) => assert.ok(css.includes(d), d));
  const head = /^\.cs-block-head \{([^}]*)\}/m.exec(css);
  assert.ok(head[1].includes('padding: 0 var(--cs-head-pad-x)') && head[1].includes('border-radius: var(--cs-head-radius)'));
});

test('the Cardiology preset narrows the centre column through the page data-preset', () => {
  const fs = require('node:fs');
  const path = require('node:path');
  const css = fs.readFileSync(path.join(__dirname, '../src/main/webapp/css/chartspace.css'), 'utf8');
  assert.match(css, /\.cs-page\[data-preset="cardiology"\] \{ --cs-left-w: 22%; --cs-right-w: 26%; \}/);
  assert.ok(readJsp().includes('<body class="cs-page${not empty csPage.sample ? \' cs-template\' : \'\'}" data-preset="<carlos:encode value="${csPage.layout.presetId}" context="htmlAttribute"/>" data-sample="<carlos:encode value="${csPage.sample.id}" context="htmlAttribute"/>">'),
    'the template editor names its sample patient; a chart has none');
});

test('the page keeps only a thin margin at the screen edges, from one variable', () => {
  const fs = require('node:fs');
  const path = require('node:path');
  const css = fs.readFileSync(path.join(__dirname, '../src/main/webapp/css/chartspace.css'), 'utf8');
  assert.ok(css.includes('--cs-page-pad-x: .25rem;'));
  assert.ok(css.includes('padding: .125rem var(--cs-page-pad-x);'), 'patient bar');
  assert.ok(css.includes('padding: 0 var(--cs-page-pad-x) var(--cs-gap);'), 'columns');
});

test('a side column switched off shows nothing: its boxes are in More boxes, off ones only with data', () => {
  const layout = normalizeLayout({
    left: ['a', 'b', 'c'], right: ['d'],
    boxes: { b: { mode: 'always' }, c: { mode: 'off' } },
    sizes: { leftColumn: false }
  }, ['a', 'b', 'c', 'd']);
  assert.deepEqual(layout.closed, { left: true, right: false });
  assert.deepEqual(layout.left, []);
  assert.deepEqual(layout.hidden, ['a', 'b'], 'even an "always" box waits in More boxes');
  assert.deepEqual(layout.order.left, ['a', 'b', 'c'], 'each keeps its place for when the column is on again');
  const out = partition(layout, { a: 'OK', b: 'EMPTY', c: 'OK', d: 'OK' }, null);
  assert.deepEqual(out.left, []);
  assert.deepEqual(out.hidden, ['a', 'b', 'c']);
  assert.deepEqual(partition(layout, { a: 'OK', b: 'OK', c: 'OK', d: 'OK' }, { a: 3, d: 1 }).left, [],
    'a search never brings a box back into a column that is off');
});

test('sizesOf keeps a side column switched off, and stores nothing for one switched on', () => {
  const { sizesOf, closedOf } = require('../src/main/webapp/js/chartspace/chartspace-layout.js');
  assert.deepEqual(sizesOf({ left: 25, leftColumn: false, rightColumn: true }), { left: 25, leftColumn: false });
  assert.deepEqual(sizesOf({ leftColumn: 'false', rightColumn: 0 }), {}, 'only false switches a column off');
  assert.deepEqual(closedOf({ rightColumn: false }), { left: false, right: true });
  assert.deepEqual(closedOf(null), { left: false, right: false });
});

test('chartSpace.jsp passes every label the layout editor uses', () => {
  const fs = require('node:fs');
  const path = require('node:path');
  const root = path.join(__dirname, '..', 'src', 'main', 'webapp');
  const editor = fs.readFileSync(path.join(root, 'js', 'chartspace', 'chartspace-editor.js'), 'utf8');
  const jsp = fs.readFileSync(path.join(root, 'WEB-INF', 'jsp', 'chartspace', 'chartSpace.jsp'), 'utf8');
  const used = [...new Set(Array.from(editor.matchAll(/\bt\.(\w+)/g), (m) => m[1]))];
  const passed = new Set(Array.from(jsp.matchAll(/data-label="edit\.(\w+)"><carlos:encode value="\$\{csEdit_/g), (m) => m[1]));
  assert.ok(used.includes('asText') && used.includes('textRefused'));
  assert.deepEqual(used.filter((key) => !passed.has(key)), [], 'a label the page never passes shows as nothing');
});

test('an off allergy box stays discoverable through a failed refresh or first read', () => {
  const layout = normalizeLayout({ right: ['allergies'], boxes: { allergies: { mode: 'off' } } }, ['allergies']);
  for (const allergies of ['ERROR', 'OK', 'ERROR', 'OK', 'NO_ACCESS', 'EMPTY']) {
    const parts = partition(layout, { allergies });
    assert.deepEqual(parts.hidden, allergies === 'EMPTY' ? [] : ['allergies']);
    assert.equal(parts.hiddenHasData, allergies === 'OK');
  }
});

test('chart startup preserves the text of every nested label declared by the JSP', () => {
  const fs = require('node:fs');
  const path = require('node:path');
  const web = path.join(__dirname, '../src/main/webapp');
  const jsp = fs.readFileSync(path.join(web, 'WEB-INF/jsp/chartspace/chartSpace.jsp'), 'utf8');
  const labels = Array.from(jsp.matchAll(/data-label="([^"]+)"/g), ([, label]) =>
    ({dataset: {label}, textContent: 'R&D • ' + label}));
  const config = {
    dataset: {catalogue: '[]', layout: '{}', headerValues: '{}'},
    querySelectorAll(selector) {
      assert.equal(selector, '[data-label]');
      return labels;
    }
  };
  let i18n;
  const document = {
    getElementById: id => id === 'cs-config' ? config : null,
    addEventListener(event, start) {
      assert.equal(event, 'DOMContentLoaded');
      start();
    }
  };
  const window = {ChartSpace: {init(options) { i18n = options.i18n; }}};
  const source = fs.readFileSync(path.join(web, 'js/chartspace/chartspace-init.js'), 'utf8');
  require('node:vm').runInNewContext(source, {document, window});
  assert.equal(i18n.header.labels.name, 'R&D • header.labels.name');
  const rendered = new Map();
  function collectLabels(group, prefix) {
    assert.equal(Object.getPrototypeOf(group), null);
    for (const [key, value] of Object.entries(group)) {
      const name = prefix + key;
      if (typeof value === 'string') rendered.set(name, value);
      else collectLabels(value, name + '.');
    }
  }
  collectLabels(i18n, '');
  assert.equal(rendered.size, labels.length);
  assert.deepEqual(rendered, new Map(labels.map(element => [element.dataset.label, element.textContent])));
});

test('an off box that failed to load is in hidden and flagged, as one with data is', () => {
  const layout = normalizeLayout({ right: ['a', 'b'], boxes: { a: { mode: 'off' }, b: { mode: 'off' } } }, ['a', 'b']);
  const out = partition(layout, { a: 'ERROR', b: 'EMPTY' });
  assert.deepEqual(out.hidden, ['a']);
  assert.equal(out.hiddenHasError, true);
  assert.equal(out.hiddenHasData, false);
});
