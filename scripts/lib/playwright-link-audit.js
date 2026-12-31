#!/usr/bin/env node
/**
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * You may redistribute it and/or modify it under version 3 of the License,
 * or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */

/*
 * "Open everything this page offers, by clicking it, and report what is broken."
 *
 * WHY THIS IS A SHARED MODULE. Three of the densest surfaces in CARLOS -- the
 * Administration panel (~120 items), the patient Master Record, and the eChart's
 * left navigation -- have the same shape and the same failure mode: dozens of
 * links, nearly all opening popups through popupPage()/popupOscarRx(), almost
 * none covered by a browser check, and a break that is invisible server-side
 * because the page returns HTTP 200 with an inline script that throws. Writing
 * the same loop three times would mean fixing it three times.
 *
 * WHY IT CATALOGUES INSTEAD OF LISTING URLS. The page's own markup is the list.
 * A hard-coded list of routes goes stale silently -- a removed item stops being
 * checked and nobody notices -- and it cannot see a link that was added. It also
 * keeps the check honest about the rule these follow: the target is whatever the
 * link says, and it is reached by clicking the link.
 *
 * ATTRIBUTION IS THE POINT. Browser findings are sliced per item, so a failure
 * names the page that broke ("Manage Billing Form: uncaught ReferenceError...")
 * rather than the run. A check that says only "something failed somewhere in 120
 * pages" does not get acted on.
 */

const {
  assert, assertNotErrorPage, relabelStrictPage, screenshot, withoutQueryStrings, wireStrictPage,
} = require('./playwright-harness');
const { clickOpensPopupOrNavigates } = require('./playwright-ui');

const DEFAULT_TIMEOUT = 20000;
// How long a click is given to START a navigation before the item is treated
// as one that acts in place. Generous for a local Tomcat, short enough that a
// 120-item sweep does not pay the full item timeout for every in-place item.
const NAVIGATION_START_TIMEOUT = 4000;
/**
 * Runs IN THE PAGE. Fingerprints document.body and, given a previous
 * fingerprint, reports whether the body has changed since.
 *
 * ONE DEFINITION, TWO USES. openItem needs the value before the click and a
 * predicate after it. Written twice they drift, and a before-value computed
 * differently from the after-value compares unequal forever -- every item would
 * read as "something happened". So this is passed to evaluate() with null to
 * read the fingerprint, and to waitForFunction() with that fingerprint to wait
 * for it to change. A real function rather than an interpolated source string:
 * it needs no string evaluation, which CARLOS pages under a CSP would block.
 *
 * LENGTH AND CONTENT, not length alone. The length-only test missed any
 * replacement that happened to be the same size, and the Administration shell
 * swaps one templated panel for another inside #dynamic-content -- exactly the
 * shape that collides, so a working item read as "nothing happened" and was
 * reported broken. FNV-1a folded to 32 bits, so only a short string crosses the
 * boundary; a whole admin body is routinely 100KB.
 *
 * @param previous null to read the current fingerprint, or a previous one to
 *   compare against -- in which case it returns the new fingerprint once they
 *   differ and null while they do not, which is the truthiness waitForFunction
 *   polls on.
 */
function bodyFingerprint(previous) {
  const markup = document.body.innerHTML;
  let hash = 2166136261;
  for (let i = 0; i < markup.length; i += 1) {
    hash ^= markup.charCodeAt(i);
    hash = Math.imul(hash, 16777619);
  }
  const current = `${markup.length}:${hash >>> 0}`;
  if (previous === null || previous === undefined) {
    return current;
  }
  return current === previous ? null : current;
}

const ERROR_PAGE_RE = /CARLOS has encountered an unexpected error|HTTP Status 5\d\d|Exception Report|Whitelabel Error Page/i;

/** One browser-side identity reader for both cataloguing and pre-click checks. */
function anchorIdentities(elements) {
  return (Array.isArray(elements) ? elements : [elements]).map(anchor => {
    const ancestorIds = [];
    for (let parent = anchor.parentElement; parent; parent = parent.parentElement) {
      if (parent.id) ancestorIds.push(parent.id);
    }
    return {
      text: (anchor.textContent || '').replace(/\s+/g, ' ').trim(),
      href: anchor.getAttribute('href') || '',
      ...(anchor.getAttribute('data-popup')
          || anchor.getAttribute('data-record-click') === 'inbox'
        ? { popup: true, popupUrl: anchor.getAttribute('data-popup-url') || '' } : {}),
      onclick: anchor.getAttribute('onclick') || anchor.getAttribute('onClick') || '',
      rel: anchor.getAttribute('rel') || '',
      target: anchor.getAttribute('target') || '',
      id: anchor.getAttribute('id') || '',
      baseURI: document.baseURI,
      ancestorIds,
      connected: anchor.isConnected !== false,
    };
  });
}

/**
 * Read every navigable item out of the live page.
 *
 * An item is an anchor with visible text that goes somewhere: a real href, or an
 * onclick naming an application path -- which is how almost every CARLOS admin
 * and chart link is written (popupPage(600,900,'<ctx>/route')).
 */
async function catalogueLinks(page, options = {}) {
  const selector = options.selector || 'a';
  const identities = await page.$$eval(selector, anchorIdentities);
  const items = identities.map((identity, index) => {
    const { text, href, onclick } = identity;
    // A javascript: HREF IS AN OPENER TOO, and 256 anchors across the webapp
    // write theirs that way -- five in admin.jsp alone, e.g.
    //   <a href='javascript: popupPage(500, 900, "<ctx>/quickBillingBC");'>
    // They carry no onclick, so reading openers from onclick alone found no
    // route, hasRealHref rejected javascript: (rightly -- it is not a
    // destination), and the anchor was dropped from the catalogue entirely.
    // The audits then reported a complete sweep of a surface they had never
    // opened part of. The body after the scheme is the same script an onclick
    // would hold, so it is read the same way.
    const jsHref = /^javascript:/i.test(href) ? href.replace(/^javascript:/i, '') : '';
    const opener = onclick || jsHref;
    // THE ADMINISTRATION SHELL PUTS ITS ROUTE IN rel. Its left nav is 124
    // anchors written
    //   <a href='javascript:void(0);' class="xlink" rel="<ctx>/admin/UnLock">
    // and the .xlink handler (leftNav.jspf:906) reads $(this).attr('rel') and
    // loads it into an iframe. href gives nothing -- void(0) has no route in it
    // -- and there is no onclick, so every one of those was dropped and
    // admin-index-links swept a surface with its primary navigation missing.
    //
    // Only when it looks like a PATH. rel is a standard HTML attribute whose
    // ordinary values are keywords (noopener, noreferrer, nofollow, stylesheet);
    // requiring a slash keeps those out without maintaining a keyword list.
    const relAttribute = identity.rel.trim();
    const relRoute = /^[./]/.test(relAttribute) || /^[A-Za-z0-9_][A-Za-z0-9_.-]*\//.test(relAttribute)
      ? relAttribute
      : '';
    // Read complete quoted literals, including escaped quotes, without executing
    // the handler. Decode before validating the route: even its slashes may be
    // JavaScript-encoded. The disjoint alternatives avoid nested backtracking.
    const literals = opener.match(/"(?:\\[\s\S]|[^"\\])*"|'(?:\\[\s\S]|[^'\\])*'/g) || [];
    const route = identity.popupUrl || literals.map(literal => literal.slice(1, -1).replace(
      /\\(?:x([0-9a-fA-F]{2})|u(?:([0-9a-fA-F]{4})|\{([0-9a-fA-F]+)\})|([\s\S]))/g,
      (escape, hex, unicode, codePoint, character) => {
        if (hex || unicode) return String.fromCharCode(parseInt(hex || unicode, 16));
        // Braced escapes also allow astral code points and leading zeroes.
        // fromCodePoint rejects invalid values rather than inventing a probe URL.
        if (codePoint) return String.fromCodePoint(parseInt(codePoint, 16));
        const special = { n: '\n', r: '\r', t: '\t', b: '\b', f: '\f', v: '\v' };
        return Object.prototype.hasOwnProperty.call(special, character) ? special[character] : character;
      },
    )).find(candidate => !/\s/.test(candidate)
      && (/^(?:\.{1,2}\/)+[A-Za-z0-9_]/.test(candidate)
        || /^\/[A-Za-z0-9_]/.test(candidate)
        || (/^[A-Za-z0-9_][A-Za-z0-9_.-]*(?:[/?]|$)/.test(candidate)
          && (/[/?]/.test(candidate) || /\.(?:jsp|do|html?)$/i.test(candidate))))) || relRoute;
    // A FRAGMENT IS NOT A DESTINATION. Excluding only the exact string '#' let
    // every in-page tab and collapse through (`href="#custom"`,
    // `href="#collapseClinical"`, `href="#top"`). Clicking one stays on the host
    // document, so auditCatalogue counted an unchanged page as a successful
    // open -- inflating the coverage count, and satisfying the per-surface
    // minimum with items that opened nothing. An onclick-derived route on the
    // same anchor is still kept: many CARLOS openers are written
    // `href="#" onclick="popupPage(...)"`.
    const hasRealHref = href && !href.startsWith('#') && !/^javascript:/i.test(href);
    if (!text || text.length > 80 || (!hasRealHref && !route)) {
      return null;
    }
    return {
      // The browser's own resolution base for this anchor -- document.baseURI,
      // which honours any <base> tag. A bare onclick route like
      // 'DemographicEdit?demographic_no=1' means "next to the page I am on",
      // and resolving it against the context root instead sends it outside the
      // application. See resolveRoute in anonymous-access-refused.
      baseURI: identity.baseURI,
      // WHY THE INDEX. It identifies the original position for evidence and
      // static-page callers. Refreshing surfaces opt into full identity below.
      // Two admin items
      // routinely share link text while pointing at different routes ("Search",
      // "Report", a module name under two headings); locating by text would
      // click the first one both times, so the second route would never be
      // opened while the check still reported two successes.
      index,
      ...(options.identity ? { identity } : {}),
      text,
      href: hasRealHref ? href : '',
      route,
      // window.open and target="_blank" open a window exactly as popupPage()
      // does. Classifying them as same-tab sent the audit down the navigation
      // branch, where it waited for a navigation that never came and then read
      // the UNCHANGED host page -- reporting the opener's own content as the
      // item's destination, which passes for every broken popup.
      hasClickHandler: Boolean(opener || identity.popup),
      opensPopup: Boolean(identity.popup) || /popup|newWindow|postToPopup|window\.open/i.test(opener)
        || identity.target.toLowerCase() === '_blank',
    };
  }).filter(Boolean);
  // The selector travels with the item so both the initial position and an
  // optional strict identity lookup use the same anchor population.
  return items.map((item) => ({ ...item, selector }));
}

/** Drop duplicates (the same item often appears in two permission branches). */
function dedupe(items) {
  const seen = new Set();
  return items.filter((item) => {
    const key = item.identity ? JSON.stringify(item.identity) : `${item.text}|${item.href || item.route}`;
    if (seen.has(key)) {
      return false;
    }
    seen.add(key);
    return true;
  });
}

function snapshotRecorder(recorder) {
  return {
    pageErrors: recorder.pageErrors.length,
    consoleIssues: recorder.consoleIssues.length,
    badResponses: recorder.badResponses.length,
    requestFailures: recorder.requestFailures.length,
    // Counted because a page that starts asking for confirmation blocks the
    // user-facing flow, and a strict page records that as an unexpected dialog.
    // Leaving it out of the snapshot made the audit blind to a whole class of
    // break while everything it did look at stayed green.
    unexpectedDialogs: (recorder.unexpectedDialogs || []).length,
  };
}

/** Everything the browser reported since the snapshot, phrased against one item. */
function findingsSince(recorder, before, itemText) {
  const problems = [];
  for (const entry of recorder.pageErrors.slice(before.pageErrors)) {
    problems.push(`${itemText}: uncaught ${entry.text.split('\n')[0]}`);
  }
  for (const entry of recorder.consoleIssues.slice(before.consoleIssues)) {
    problems.push(`${itemText}: console ${entry.type}: ${entry.text.split('\n')[0]}`);
  }
  for (const entry of recorder.badResponses.slice(before.badResponses)) {
    problems.push(`${itemText}: HTTP ${entry.status}${entry.reason ? ` (${entry.reason})` : ''} on a ${entry.resourceType || 'resource'}`);
  }
  for (const entry of recorder.requestFailures.slice(before.requestFailures)) {
    problems.push(`${itemText}: ${entry.resourceType} request failed (${entry.errorText})`);
  }
  for (const entry of (recorder.unexpectedDialogs || []).slice(before.unexpectedDialogs || 0)) {
    problems.push(`${itemText}: raised an unexpected ${entry.type} dialog, which was dismissed to keep the audit moving`);
  }
  return problems;
}

/**
 * A page whose scripts POST over AJAX must carry a POPULATED CSRF-TOKEN input.
 *
 * CLAUDE.md's bootstrapping rule: CSRFGuard only injects the token into a form
 * with a real action and a non-GET method, so a page that reads
 * input[name="CSRF-TOKEN"] from fetch() sends an empty token, is answered with an
 * HTML error page, and throws inside a catch the user never sees. Presence alone
 * is not the assertion -- an empty input is the defect.
 */
async function csrfBootstrapFinding(page, itemText) {
  const readsToken = await page.evaluate(() => { // nosemgrep: javascript.playwright.security.audit.playwright-evaluate-injection.playwright-evaluate-injection -- fixed helper code, no interpolation
    const inline = Array.from(document.querySelectorAll('script:not([src])'))
      .map((element) => element.textContent || '').join('\n');
    // THE SHARED HELPER DOES NOT COUNT. A page that POSTs only through
    // CarlosAjax never needs the hidden input: the helper sends with
    // XMLHttpRequest so that CSRFGuard's injected script puts the CSRF-TOKEN
    // header on every send (lib/csrf-bootstrap-audit.js explains; issue #3665,
    // finding 10, was the static audit judging those pages anyway).
    // csrf-xhr-token-playwright-checks.js is the live proof for that path;
    // this probe stays with the rule's own case, the page's own fetch/XHR.
    return /CSRF-TOKEN/.test(inline) && /fetch\(|XMLHttpRequest|\$\.ajax|\$\.post/.test(inline);
  }).catch(() => false);
  if (!readsToken) {
    return null;
  }
  const token = await page.locator('input[name="CSRF-TOKEN"]').first().inputValue().catch(() => '');
  if (token && token.trim()) {
    return null;
  }
  return `${itemText}: reads input[name="CSRF-TOKEN"] from an AJAX POST, but that input is absent or empty, so those requests are rejected with an HTML error page (CLAUDE.md CSRF bootstrapping rule)`;
}

/**
 * The one anchor this catalogue entry came from.
 *
 * By index within the same selector the catalogue was read from, never by text:
 * see the note in catalogueLinks. The identity check re-reads the anchor and
 * fails loudly if the page changed under us, because clicking a different link
 * than the one being reported on is worse than not clicking at all.
 */
function itemLocator(hostPage, item) {
  assert(Number.isInteger(item.index) && item.index >= 0,
    `catalogue item "${item.text}" has no index; it did not come from catalogueLinks()`);
  return hostPage.locator(item.selector || 'a').nth(item.index);
}

function sameAnchorIdentity(first, second) {
  return JSON.stringify(first) === JSON.stringify(second);
}

/** Resolve refreshed markup by its full original identity, then pin the DOM node. */
async function resolveAuditLink(hostPage, item, timeout) {
  if (!item.identity) return itemLocator(hostPage, item);
  const current = await catalogueLinks(hostPage, { selector: item.selector || 'a', identity: true });
  const matches = current.filter(candidate => sameAnchorIdentity(candidate.identity, item.identity));
  assert(matches.length === 1,
    `catalogued link "${item.text}" is ${matches.length ? 'ambiguous' : 'missing or changed'} in its original container; refusing another destination`);
  const handle = await itemLocator(hostPage, matches[0]).elementHandle({ timeout });
  assert(handle, `catalogued link "${item.text}" disappeared before it could be selected`);
  const verify = async () => {
    const [actual] = await handle.evaluate(anchorIdentities);
    assert(sameAnchorIdentity(actual, item.identity),
      `catalogued link "${item.text}" changed after identity resolution; refusing another destination`);
  };
  try {
    await verify();
  } catch (error) {
    await handle.dispose();
    throw error;
  }
  // A locator with a fresh index can still retarget if markup changes again.
  // The element handle stays bound to the verified node; detached/replaced
  // nodes fail, and an in-place destination change is checked at click time.
  return new Proxy(handle, {
    get(target, property) {
      if (property === 'click') return async options => { await verify(); return target.click(options); };
      const value = target[property];
      return typeof value === 'function' ? value.bind(target) : value;
    },
  });
}

// Menu entries remain in the DOM when their menu is closed. Reveal them using
// the same dropdown, tab, collapse, folder or hover controls an operator uses.
// A folder is the eChart Documents panel filed by type (LeftNavBarDisplay.jsp
// displayFolders): a closed <ul class="nav-folder-items" hidden> opened by the
// button whose aria-controls names it.
async function revealAuditLink(page, link, timeout) {
  const controls = await link.evaluate(anchor => {
    const all = [...document.querySelectorAll('a, button')];
    const result = [];
    for (let node = anchor.parentElement; node; node = node.parentElement) {
      let control;
      let hover = false;
      if (node.classList.contains('dropdown-menu') && !node.classList.contains('show')) {
        control = node.parentElement.querySelector('[data-bs-toggle="dropdown"], [data-toggle="dropdown"]');
      } else if ((node.classList.contains('collapse') && !node.classList.contains('show'))
          || (node.classList.contains('tab-pane') && !node.classList.contains('active'))) {
        control = all.find(el => node.id && (el.getAttribute('data-bs-target') === '#' + node.id
          || el.getAttribute('href') === '#' + node.id));
      } else if (node.classList.contains('nav-folder-items') && node.hidden) {
        control = all.find(el => node.id && el.getAttribute('aria-controls') === node.id);
      } else if (node.classList.contains('menu') && node.id.startsWith('menu')) {
        control = document.getElementById('menuTitle' + node.id.slice(4))?.querySelector('a');
        hover = true;
      }
      const index = all.indexOf(control);
      if (index >= 0) result.unshift({ index, hover, markup: control.outerHTML });
    }
    // Chart hover menus stop click propagation when opening their popup. They
    // remain over later sidebar links after that popup closes. Dismiss an
    // unrelated menu as an operator would before trying the next destination.
    const otherChartMenu = [...document.querySelectorAll('#leftNavBar .menu, #rightNavBar .menu')]
      .some(menu => !menu.contains(anchor) && getComputedStyle(menu).visibility !== 'hidden'
        && menu.getClientRects().length > 0);
    if (otherChartMenu) result.unshift({ outsideClick: true });
    return result;
  });
  for (const { index, hover, markup, outsideClick } of controls) {
    if (outsideClick) {
      await page.locator('body').click({ position: { x: 2, y: 2 }, timeout });
      continue;
    }
    const control = page.locator('a, button').nth(index);
    assert(await control.evaluate(element => element.outerHTML) === markup,
      'The menu changed while revealing an audit item; refusing to click a different control');
    // Forced, as openFormsMenu (playwright-ui) explains: the chart's hover menus open under the cursor and cover
    // their own "+", so an unforced hover's actionability re-check is intercepted and never settles.
    if (hover) await control.hover({ timeout, force: true });
    else await control.click({ timeout });
  }
  // While a section of the menu slides open or shut its links move, and on a slow machine a click hits the wrong one.
  if (controls.length) {
    await link.evaluate(async (anchor, limit) => {
      const end = Date.now() + limit;
      while (anchor.ownerDocument.querySelector('.collapsing') && Date.now() < end) {
        await new Promise(resolve => { setTimeout(resolve, 25); });
      }
    }, Math.min(timeout || 5000, 5000));
  }
}

async function openItem(context, hostPage, item, recorder, label, timeout) {
  const link = await resolveAuditLink(hostPage, item, timeout);
  try {
    return await openResolvedItem(context, hostPage, item, recorder, label, timeout, link);
  } finally {
    if (item.identity) await link.dispose();
  }
}

async function openResolvedItem(context, hostPage, item, recorder, label, timeout, link) {
  const stillThere = ((await link.textContent({ timeout }).catch(() => null)) || '').replace(/\s+/g, ' ').trim();
  assert(stillThere === item.text,
    `the page changed under the audit: item ${item.index} was "${item.text}" when catalogued and is "${stillThere}" now`);
  await revealAuditLink(hostPage, link, timeout);
  await link.scrollIntoViewIfNeeded({ timeout }).catch(() => {});
  if (item.opensPopup) {
    return clickOpensPopupOrNavigates(hostPage, link, {
      context, label, recorder, timeout, allowPdf: true,
    });
  }
  const before = hostPage.url();
  // ARMED BEFORE THE CLICK. waitForLoadState() asked for after the click
  // resolves instantly against the document still on screen when the new one
  // has not started loading yet, so the audit read the OPENER's body and
  // reported it as this item's destination -- a pass for every item whose page
  // is broken.
  //
  // BOUNDED BY NAVIGATION_START_TIMEOUT, NOT BY THE ITEM TIMEOUT. Plenty of
  // admin items inject a panel in place and never navigate at all; waiting the
  // full timeout on each of those would add minutes to a 120-item sweep for no
  // signal. This used to be a Promise.race against a settle timer while
  // waitForURL still carried the full item timeout -- so every in-place item
  // left a waiter alive on the page for another (timeout - 4s), and a long
  // sweep accumulated several of them at once for a result nothing reads.
  // Putting the bound on waitForURL itself gives the same answer at the same
  // moment with nothing left pending: the rejection on timeout IS the "did not
  // navigate" signal.
  const startTimeout = Math.min(timeout, NAVIGATION_START_TIMEOUT);
  const navigationStarted = hostPage.waitForURL((url) => String(url) !== before, { timeout: startTimeout })
    .then(() => true, () => false);
  // For the in-place case below: what the page looked like before the click.
  //
  // A CHECKSUM, NOT A LENGTH. Comparing innerHTML.length alone missed any
  // replacement that happened to be the same size -- and the Administration
  // shell swaps one templated panel for another inside #dynamic-content, which
  // is exactly the shape that collides. A same-length swap read as "nothing
  // happened", so a working item was reported broken. The hash is computed in
  // the page so only a number crosses the boundary; a whole admin body is
  // routinely 100KB and there is no reason to serialise it per item.
  // nosemgrep: javascript.playwright.security.audit.playwright-evaluate-injection.playwright-evaluate-injection -- a fixed module function, and its only argument is null
  const markupBefore = await hostPage.evaluate(bodyFingerprint, null).catch(() => null);
  // COPIED, not aliased. The comparison below asks which page is new, so it
  // needs the list as it was BEFORE the click -- and a caller whose pages()
  // hands back its own live array would otherwise have that array grow under
  // the snapshot, leaving nothing to find.
  const pagesBefore = context && typeof context.pages === 'function' ? [...context.pages()] : [];
  await link.click({ timeout });
  const navigated = await navigationStarted;
  if (navigated) {
    await hostPage.waitForLoadState('domcontentloaded', { timeout }).catch(() => {});
    // Same page object, new document: without the relabel it keeps the label
    // it was wired with, and a later assertStrictPage scoped to this item's
    // label finds nothing recorded under it and passes.
    if (recorder) {
      relabelStrictPage(hostPage, label);
    }
  }
  await hostPage.waitForLoadState('networkidle', { timeout }).catch(() => {});

  // DID THE CLICK DO ANYTHING AT ALL? An item that neither navigates nor opens
  // a popup used to be handed back as the host page, whose body is of course
  // non-empty -- so auditCatalogue counted it as opened, and an inert or broken
  // control could satisfy the per-surface minimum. Requiring navigation is
  // wrong here (unlike the surface audit): plenty of admin items legitimately
  // inject a panel in place. So the test is whether ANYTHING happened.
  //
  // A popup counts even when the item was not catalogued as an opener: several
  // CARLOS handlers reach window.open through a helper this module's pattern
  // does not name, and reporting those as "did nothing" would trade a false
  // pass for a false failure.
  let actedInPlace = navigated;
  if (!actedInPlace) {
    // THE POPUP IS THE DESTINATION, not merely evidence that something
    // happened. Recording "a page appeared" and then auditing the HOST was a
    // pass for every uncatalogued opener: the popup was never wired for strict
    // diagnostics, so its startup errors went unrecorded; its body was never
    // read, so an error page in it read as a clean host page; and nothing
    // closed it, because the cleanup below only closes a target marked
    // isPopup. Handing it back as the target puts it through the whole of
    // auditCatalogue -- error-page test, blank test, CSRF probe, screenshot on
    // failure, and the close.
    //
    // Wired here rather than at the 'page' event, which has already fired by
    // now: a startup failure in its first document is genuinely unrecoverable
    // at this point. An item catalogued as an opener goes through
    // clickOpensPopup instead, which wires inside the event continuation and
    // does catch those. This path is the fallback for handlers whose
    // window.open the catalogue's pattern does not name, and a late wire beats
    // no wire and no close.
    const appeared = (context && typeof context.pages === 'function' ? context.pages() : [])
      .find((candidate) => !pagesBefore.includes(candidate));
    if (appeared) {
      if (recorder) {
        wireStrictPage(appeared, label, recorder, {});
      }
      await appeared.waitForLoadState('domcontentloaded', { timeout }).catch(() => {});
      await appeared.waitForLoadState('networkidle', { timeout }).catch(() => {});
      return {
        page: appeared, isPopup: true, cameFrom: before, actedInPlace: true,
      };
    }
  }
  if (!actedInPlace && markupBefore !== null) {
    actedInPlace = await hostPage.waitForFunction(
      // nosemgrep: javascript.playwright.security.audit.playwright-evaluate-injection.playwright-evaluate-injection -- a fixed module function; the argument is a fingerprint this module computed
      bodyFingerprint,
      markupBefore,
      { timeout: startTimeout },
    ).then(() => true, () => false);
  }
  return {
    page: hostPage, isPopup: false, cameFrom: before, actedInPlace,
  };
}

/**
 * The text of the DESTINATION, which for an in-place item is not the host body.
 *
 * The Administration shell loads a .contentLink route into #dynamic-content by
 * AJAX and an .xlink route into an iframe inside it. Either way the host body
 * still contains the whole shell -- its nav, its header, its chrome -- so
 * reading document.body found plenty of text no matter what came back. A
 * destination that was blank, zero bytes, or an error page passed as an opened
 * item, which is the failure this audit exists to report.
 *
 * `inPlaceTarget` is the container a surface loads into, supplied by the check
 * that knows its own shell. Without it the host body is still the best
 * available reading, and the actedInPlace test in openItem is what stands
 * between an inert click and a pass.
 */
async function destinationText(target, inPlaceTarget, timeout) {
  const read = (locator) => locator.innerText({ timeout }).catch(() => '');
  if (target.isPopup || !inPlaceTarget) {
    return assertNotErrorPage(target.page, 'audit destination', { allowPdf: true });
  }
  const container = target.page.locator(inPlaceTarget).first();
  if (await container.count().catch(() => 0) === 0) {
    // A full navigation can leave the shell. An in-place update (including a
    // hash change) still requires its panel; shell text is not a destination.
    if (target.cameFrom) {
      const before = new URL(target.cameFrom);
      const after = new URL(target.page.url());
      before.hash = '';
      after.hash = '';
      if (before.href !== after.href) {
        return assertNotErrorPage(target.page, 'audit destination', { allowPdf: true });
      }
    }
    throw new Error(`Missing required destination container: ${inPlaceTarget}`);
  }
  // An .xlink item renders into an iframe: the container's own innerText is
  // empty because the content lives in another document.
  const frame = container.locator('iframe').first();
  if (await frame.count().catch(() => 0) > 0) {
    // Locator.contentFrame() returns a FrameLocator synchronously. The
    // ElementHandle method is the asynchronous API; calling .catch() here
    // prevented every iframe-backed administration page from being inspected.
    return read(frame.contentFrame().locator('body'));
  }
  return read(container);
}

// A plain link back to the current document (for example its patient-number
// heading) offers no additional destination. Never count it as tested coverage,
// and never apply this exemption to an action handler or a popup.
function isCurrentDocumentLink(item, hostUrl) {
  if (!item.href || item.hasClickHandler || item.route || item.opensPopup) return false;
  try { return new URL(item.href, item.baseURI || hostUrl).href === hostUrl; }
  catch { return false; }
}

/**
 * Click every item, assert the destination, and put the host page back.
 *
 * @returns {{opened: string[], skipped: number, failures: string[]}}
 */
async function auditCatalogue(options) {
  const {
    context, hostPage, items, recorder, labelPrefix,
  } = options;
  const timeout = options.timeout || DEFAULT_TIMEOUT;
  const inPlaceTarget = options.inPlaceTarget || '';
  const skipRules = options.skipRules || [];
  const limit = options.limit || 0;
  const screenshotDir = options.screenshotDir || '';
  const hostUrl = hostPage.url();

  const opened = [];
  const failures = [];
  let skipped = 0;

  // ATTEMPTS, not successes. The budget was compared with `opened`, which counts
  // only items that opened cleanly -- so with SURFACE_LIMIT=1, a first item that
  // failed or was skipped left the loop running through the entire catalogue,
  // which is the opposite of what a limit is for and turns a diagnostic run into
  // the full sweep it was meant to avoid.
  let attempted = 0;
  for (const item of items) {
    if (limit && attempted >= limit) {
      break;
    }
    const rule = skipRules.find((candidate) => candidate.match.test(item.text));
    if (rule || isCurrentDocumentLink(item, hostUrl)) {
      skipped += 1;
      continue;
    }
    attempted += 1;
    const label = `${labelPrefix}:${item.text}`.slice(0, 80);
    const before = snapshotRecorder(recorder);
    let target = null;
    try {
      if (options.beforeItem) await options.beforeItem(item);
      target = await openItem(context, hostPage, item, recorder, label, timeout);
      target.cameFrom = target.cameFrom || hostUrl;
      const body = await destinationText(target, inPlaceTarget, timeout);
      if (ERROR_PAGE_RE.test(body)) {
        failures.push(`${item.text}: rendered an error page`);
      } else if (!body.trim()) {
        failures.push(`${item.text}: rendered a blank page`);
      } else if (target.isPopup === false && target.actedInPlace === false) {
        // Counted as opened before this, because the unchanged host page has a
        // perfectly good body. An inert control could therefore make up the
        // per-surface minimum.
        failures.push(`${item.text}: clicking it did nothing -- no navigation, no popup, and the page did not `
          + 'change, so whatever this item is meant to reach was never reached');
      } else {
        const csrf = await csrfBootstrapFinding(target.page, item.text);
        if (csrf) {
          failures.push(csrf);
        }
        opened.push(item.text);
      }
    } catch (error) {
      // Sanitised for the same reason as anonymous-access: this message is
      // Playwright's, and a master-record item's route carries demographic_no.
      failures.push(`${item.text}: ${withoutQueryStrings(String(error.message).split('\n')[0])}`);
    } finally {
      const browserFindings = findingsSince(recorder, before, item.text);
      failures.push(...browserFindings);
      if (screenshotDir && browserFindings.length && target) {
        // item.index disambiguates. The name was labelPrefix + sanitised text
        // alone, and admin surfaces routinely carry two items with the SAME
        // text pointing at different routes (see the note on index in
        // catalogueLinks) -- so the second failure's screenshot overwrote the
        // first one's and the evidence for that item was simply gone.
        const safeName = `${labelPrefix}-${item.index}-${item.text.replace(/[^A-Za-z0-9]+/g, '-').slice(0, 40)}`;
        await screenshot(target.page, screenshotDir, safeName).catch(() => {});
      }
      if (target && target.isPopup) {
        try {
          if (options.beforePopupClose) await options.beforePopupClose(target.page);
        } finally {
          await target.page.close().catch(() => {});
        }
      } else if (hostPage.url() !== hostUrl) {
        await hostPage.goBack({ timeout }).catch(() => {});
        await hostPage.waitForLoadState('domcontentloaded', { timeout }).catch(() => {});
      }
    }
  }
  return { opened, skipped, failures };
}

/** Standard reporting so the three audit checks fail the same way. */
function assertAuditClean(result, options = {}) {
  const surface = options.surface || 'surface';
  const minimumOpened = options.minimumOpened || 1;
  assert(result.failures.length === 0,
    `${result.failures.length} ${surface} item(s) are broken:\n    - ${result.failures.join('\n    - ')}`);
  assert(result.opened.length >= minimumOpened,
    `Only ${result.opened.length} ${surface} item(s) opened; expected at least ${minimumOpened}, so the catalogue step is probably broken rather than the pages`);
}

module.exports = {
  anchorIdentities, sameAnchorIdentity, resolveAuditLink,
  bodyFingerprint, destinationText, isCurrentDocumentLink,
  revealAuditLink, ERROR_PAGE_RE,
  assertAuditClean,
  auditCatalogue,
  catalogueLinks,
  csrfBootstrapFinding,
  dedupe,
  findingsSince,
  itemLocator,
  snapshotRecorder,
};
