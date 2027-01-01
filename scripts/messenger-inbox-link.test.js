/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

// Pins the shared "back to the Inbox" locator of the messenger browser checks to the
// messenger JSPs (issue #5349). #5250 moved the box pages' Inbox tab from a bare
// DisplayMessages href to DisplayMessages?boxType=0, which the old locator excluded; the
// checks then clicked nothing from the Archived box and failed as an anonymous 20 s
// waitForResponse timeout. This renders each page's anchors from the real JSP source and
// asserts the locator's first match is the Inbox, so a changed href fails here, offline.
// It reads the JSP source, so it does not evaluate JSP conditions: it pins the markup, and
// the browser checks pin the rendered page. (ViewMessage omits its Inbox button only for
// from=encounter, a view these checks never open.)

const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const { INBOX_LINK } = require('./messenger-demographic-link-playwright-checks');

const JSP_DIR = path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/messenger');

const PAGE_DIR = path.join(__dirname, '../src/main/java/io/github/carlos_emr/carlos/messenger/pageUtil');

const readJava = name => fs.readFileSync(path.join(PAGE_DIR, name), 'utf8');

function pageHrefs(page) {
  if (page === 'DisplayMessages.jsp') {
    const src = readJava('MessageListViewModelAssembler.java');
    assert.match(src, /String composeUrl = buildComposeUrl\(ctx, scheduleNav\);/);
    assert.match(src, /buildComposeUrl\([^)]*\)\s*\{[^}]*LocalAddress\.of\(ctx \+ "\/messenger\/ViewCreateMessage"\)/);
    assert.match(src, /String inboxUrl = buildTabUrl\(ctx, 0, scheduleNav, filter, orderby\);/);
    assert.match(src, /String sentUrl = buildTabUrl\(ctx, 1, scheduleNav, filter, orderby\);/);
    assert.match(src, /String deletedUrl = buildTabUrl\(ctx, 2, scheduleNav, filter, orderby\);/);
    assert.match(src, /buildTabUrl\([^)]*\)\s*\{[^}]*LocalAddress\.of\(ctx \+ "\/messenger\/DisplayMessages"\)\.with\("boxType", boxType\)/);
    assert.match(src, /buildSortUrl\([^)]*\)\s*\{[^}]*LocalAddress\.of\(ctx \+ "\/messenger\/DisplayMessages"\)\.with\("orderby", nextOrder\)/);
    assert.match(src, /buildPageUrl\([^)]*\)\s*\{[^}]*LocalAddress\.of\(ctx \+ "\/messenger\/DisplayMessages"\)\.with\("boxType", pageType\)/);
    assert.match(src, /LocalAddress\.of\(ctx \+ "\/messenger\/ViewMessage"\)/);
    return {
      'page.composeUrl': '/carlos/messenger/ViewCreateMessage',
      'page.inboxUrl': '/carlos/messenger/DisplayMessages?boxType=0&searchString=&orderby=!date',
      'page.sentUrl': '/carlos/messenger/DisplayMessages?boxType=1&searchString=&orderby=!date',
      'page.deletedUrl': '/carlos/messenger/DisplayMessages?boxType=2&searchString=&orderby=!date',
      'page.previousUrl': '/carlos/messenger/DisplayMessages?boxType=0&searchString=&orderby=!date&page=1',
      'page.nextUrl': '/carlos/messenger/DisplayMessages?boxType=0&searchString=&orderby=!date&page=2',
      'page.statusSortUrl': '/carlos/messenger/DisplayMessages?orderby=status&searchString=',
      'page.sentToSortUrl': '/carlos/messenger/DisplayMessages?orderby=sentto&searchString=',
      'page.fromSortUrl': '/carlos/messenger/DisplayMessages?orderby=from&searchString=',
      'page.subjectSortUrl': '/carlos/messenger/DisplayMessages?orderby=subject&searchString=',
      'page.dateSortUrl': '/carlos/messenger/DisplayMessages?orderby=date&searchString=',
      'page.linkedSortUrl': '/carlos/messenger/DisplayMessages?orderby=linked&searchString=',
      'row.viewUrl': '/carlos/messenger/ViewMessage?messageID=1',
    };
  }
  if (page === 'ViewMessage.jsp') {
    const src = readJava('MessageViewModelAssembler.java');
    assert.match(src, /String inboxUrl = buildMailboxUrl\(ctx, "0", scheduleNav, mailboxSearch, mailboxOrder\);/);
    assert.match(src, /String sentUrl = buildMailboxUrl\(ctx, "1", scheduleNav, mailboxSearch, mailboxOrder\);/);
    assert.match(src, /buildMailboxUrl\([^)]*\)\s*\{[^}]*LocalAddress\.of\(ctx \+ "\/messenger\/DisplayMessages"\)\.with\("boxType", boxType\)/);
    assert.match(src, /buildComposeUrl\([^)]*\)\s*\{[^}]*LocalAddress\.of\(ctx \+ "\/messenger\/ViewCreateMessage"\)/);
    assert.match(src, /String attachUrl = LocalAddress\.of\(ctx \+ "\/messenger\/ViewAttach"\)/);
    assert.match(src, /String pdfAttachUrl = LocalAddress\.of\(ctx \+ "\/messenger\/ViewPDFAttach"\)/);
    assert.match(src, /String editUrl = LocalAddress\.of\(ctx \+ "\/demographic\/DemographicEdit"\)/);
    assert.match(src, /String encounterUrl = LocalAddress\.of\(ctx \+ "\/encounter\/IncomingEncounter"\)/);
    assert.match(src, /String rxUrl = LocalAddress\.of\(rxPath\)/);
    assert.match(src, /String apptHistoryUrl = LocalAddress\.of\(ctx \+ "\/demographic\/DemographicApptHistory"\)/);
    return {
      'page.inboxUrl': '/carlos/messenger/DisplayMessages?boxType=0&searchString=&orderby=!date',
      'page.sentUrl': '/carlos/messenger/DisplayMessages?boxType=1&searchString=&orderby=!date',
      'page.composeUrl': '/carlos/messenger/ViewCreateMessage?forwardMessage=1',
      'page.attachUrl': '/carlos/messenger/ViewAttach?attachId=1',
      'page.pdfAttachUrl': '/carlos/messenger/ViewPDFAttach?attachId=1',
      'patient.editUrl': '/carlos/demographic/DemographicEdit?demographic_no=1',
      'patient.encounterUrl': '/carlos/encounter/IncomingEncounter?demographicNo=1',
      'patient.rxUrl': '/carlos/rx/choosePatient?demographicNo=1',
      'patient.apptHistoryUrl': '/carlos/demographic/DemographicApptHistory?demographic_no=1',
    };
  }
  if (page === 'CreateMessage.jsp') {
    const src = readJava('MessageComposeViewModelAssembler.java');
    assert.match(src, /String inboxUrl = buildInboxUrl\(ctx, scheduleNav\);/);
    assert.match(src, /buildInboxUrl\([^)]*\)\s*\{[^}]*LocalAddress\.of\(ctx \+ "\/messenger\/DisplayMessages"\)/);
    assert.match(src, /buildClearUrl\([^)]*\)\s*\{[^}]*LocalAddress\.of\(ctx \+ "\/messenger\/ClearMessage"\)/);
    return {
      'page.inboxUrl': '/carlos/messenger/DisplayMessages',
      'page.clearUrl': '/carlos/messenger/ClearMessage?attachmentKey=k',
    };
  }
  if (page === 'SentMessage.jsp') {
    const src = readJava('MessageComposeController.java');
    assert.match(src, /String composeUrl = ctx \+ "\/messenger\/ViewCreateMessage" \+ scheduleNav\.firstQuerySuffix\(\);/);
    assert.match(src, /String inboxUrl = ctx \+ "\/messenger\/DisplayMessages" \+ scheduleNav\.firstQuerySuffix\(\);/);
    return {
      'page.composeUrl': '/carlos/messenger/ViewCreateMessage',
      'page.inboxUrl': '/carlos/messenger/DisplayMessages',
    };
  }
  throw new Error(`No href fixture map for ${page}`);
}

// The anchors a browser would see, in document order, with their class list and href.
// One left-to-right scan: a JSP comment, scriptlet or expression, or an HTML comment, is
// stepped over whole, so an anchor written inside Java code or a comment is not one. Every
// other `<a` opens an anchor tag, read to its closing `>` with the JSP inside it left out:
// context path and verified ViewModel href expressions are resolved, and other EL is dropped.
// Unknown href EL expressions fail closed. Entities are decoded as getAttribute would.
const SKIPPED = /<%--[\s\S]*?--%>|<%[\s\S]*?%>|<!--[\s\S]*?-->/y;
const CLASS_ATTR = /(?:^|\s)class\s*=\s*("([^"]*)"|'([^']*)')/i;
const HREF_ATTR = /(?:^|\s)href\s*=\s*("([^"]*)"|'([^']*)')/i;
// A custom tag may nest an expression; that expression is matched up to its first %> with
// no choice of where it ends, so the repeated group cannot backtrack exponentially.
const IN_TAG = /<%[\s\S]*?%>|<[a-z]+:(?:<%(?:[^%]|%(?!>))*%>|[^<>])*\/>|\$\{[^}]*\}/iy;

function anchors(source, hrefMap = {}) {
  const found = [];
  let i = 0;
  while (i < source.length) {
    if (source[i] !== '<') { i++; continue; }
    SKIPPED.lastIndex = i;
    const skipped = SKIPPED.exec(source);
    if (skipped) { i += skipped[0].length; continue; }
    if (!/^<a[\s>]/i.test(source.slice(i, i + 3))) { i++; continue; }
    let j = i + 2;
    let rawAttrs = '';
    let classAttrs = '';
    while (j < source.length && source[j] !== '>') {
      IN_TAG.lastIndex = j;
      const jsp = IN_TAG.exec(source);
      if (jsp) {
        if (jsp[0] === '${pageContext.request.contextPath}') {
          rawAttrs += '/carlos';
          classAttrs += '/carlos';
        } else {
          rawAttrs += jsp[0];
        }
        j += jsp[0].length;
      } else {
        rawAttrs += source[j];
        classAttrs += source[j];
        j++;
      }
    }
    const value = m => (m ? (m[2] ?? m[3]).replaceAll('&amp;', '&') : null);
    const classes = value(classAttrs.match(CLASS_ATTR)) || '';
    const rawHref = value(rawAttrs.match(HREF_ATTR));
    const href = rawHref == null ? null : rawHref.replace(/\$\{([^}]*)\}/g, (_, expr) => {
      const key = (/^carlos:forHtmlAttribute\(([^)]+)\)$/.exec(expr.trim()) || [null, null])[1];
      assert.ok(key && Object.hasOwn(hrefMap, key), `No verified href mapping for \${${expr}}`);
      return hrefMap[key];
    });
    found.push({ tag: 'a', classes: new Set(classes.split(/\s+/).filter(Boolean)), href });
    i = j + 1;
  }
  return found;
}

// A matcher for exactly the selector forms INBOX_LINK uses: a tag, .class, [attr*="v"],
// :not([attr*="v"]) and Playwright's :visible (true for a rendered anchor). Anything else
// throws, so a locator rewritten in other syntax cannot pass by being half understood.
function compile(selectorList) {
  return selectorList.split(',').map(part => {
    let rest = part.trim();
    const checks = [];
    const tag = rest.match(/^[a-z]+/i);
    if (tag) {
      checks.push(el => el.tag === tag[0].toLowerCase());
      rest = rest.slice(tag[0].length);
    }
    while (rest) {
      let m;
      if ((m = rest.match(/^\.([\w-]+)/))) {
        const cls = m[1];
        checks.push(el => el.classes.has(cls));
      } else if ((m = rest.match(/^\[(\w+)\*="([^"]*)"\]/))) {
        const [, name, value] = m;
        checks.push(el => el[name] != null && el[name].includes(value));
      } else if ((m = rest.match(/^:not\(\[(\w+)\*="([^"]*)"\]\)/))) {
        const [, name, value] = m;
        checks.push(el => !(el[name] ?? '').includes(value));
      } else if ((m = rest.match(/^:visible/))) {
        // Every anchor rendered here is visible.
      } else {
        throw new Error(`unsupported selector syntax at "${rest}" in "${part.trim()}"`);
      }
      rest = rest.slice(m[0].length);
    }
    return el => checks.every(check => check(el));
  });
}

const matchers = compile(INBOX_LINK);
const firstMatch = elements => elements.find(el => matchers.some(match => match(el)));

// The Inbox: DisplayMessages with no box or box 0. It may carry the current sort and search
// (the tab keeps them since #5250), but a column-sort link, whose query starts with orderby,
// re-sorts the page in view and is not the way back.
function isInbox(href) {
  const url = new URL(href, 'https://clinic.test/');
  return url.pathname.endsWith('/messenger/DisplayMessages')
    && [null, '0'].includes(url.searchParams.get('boxType'))
    && !url.search.startsWith('?orderby=');
}

for (const [page, why] of [
  ['DisplayMessages.jsp', 'the Inbox, Sent and Archived box pages (one template), via the Inbox tab'],
  ['ViewMessage.jsp', 'a message, via the Inbox button ahead of the Sent button'],
  ['CreateMessage.jsp', 'a compose or reply draft, via the Inbox button'],
  ['SentMessage.jsp', 'the sent confirmation, via the Inbox button'],
]) {
  test(`shouldReachInbox_from${page.replace('.jsp', '')}`, () => {
    const elements = anchors(fs.readFileSync(path.join(JSP_DIR, page), 'utf8'), pageHrefs(page));
    const first = firstMatch(elements);
    assert.ok(first, `INBOX_LINK matches no anchor on ${page} (${why})`);
    assert.ok(isInbox(first.href), `INBOX_LINK's first match on ${page} is ${first.href}, not the Inbox (${why})`);
  });
}

test('shouldPickInboxTab_overSentArchivedAndSortLinksOnBoxPage', () => {
  const elements = anchors(fs.readFileSync(path.join(JSP_DIR, 'DisplayMessages.jsp'), 'utf8'), pageHrefs('DisplayMessages.jsp'));
  const tabs = elements.filter(el => el.classes.has('nav-link') && /\/messenger\/DisplayMessages\?boxType=\d/.test(el.href || ''));
  assert.deepEqual(tabs.map(el => new URL(el.href, 'https://clinic.test').searchParams.get('boxType')), ['0', '1', '2'],
    'the box page renders Inbox, Sent and Archived tabs');
  assert.equal(firstMatch(elements), tabs[0], 'INBOX_LINK\'s first match on the box page is the Inbox tab itself');
  const matched = elements.filter(el => matchers.some(match => match(el)));
  assert.deepEqual(matched.map(el => isInbox(el.href)), matched.map(() => true),
    'on the box page INBOX_LINK matches only the Inbox tab, never Sent, Archived or a column-sort link');
});

test('shouldMatchPre5250InboxTab_whenHrefCarriesNoBoxType', () => {
  const tab = { tag: 'a', classes: new Set(['nav-link']), href: '/carlos/messenger/DisplayMessages?scheduleNav=1' };
  const sort = { tag: 'a', classes: new Set(['nav-link']), href: '/carlos/messenger/DisplayMessages?orderby=subject&boxType=2' };
  const archived = { tag: 'a', classes: new Set(['nav-link']), href: '/carlos/messenger/DisplayMessages?boxType=2&orderby=!date' };
  assert.equal(firstMatch([sort, archived, tab]), tab, 'packages built before #5250 still reach the Inbox');
});

test('shouldRejectUnsupportedSyntax_forSelectorMatcher', () => {
  assert.throws(() => compile('a > span'), /unsupported selector syntax/);
});
