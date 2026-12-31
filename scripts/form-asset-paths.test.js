/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * The static half of the #3727 regression guard.
 *
 * form-asset-paths-playwright-checks.js proves in a browser that a handful of
 * named forms load their assets. It cannot prove the sweep was complete: a JSP
 * nobody listed keeps its broken reference and the suite stays green. That is
 * exactly how the stylesheet references survived the first pass, and how
 * formannualfemaleprint kept two image references that the browser check's
 * three-form list could never reach.
 *
 * So resolve every reference statically instead. These pages carry
 *
 *   <base href="<%= ...getContextPath() %>/">
 *
 * which means a relative asset reference resolves against the CONTEXT ROOT, not
 * against /form/ where the file actually sits. Each relative reference is
 * resolved the way the browser would and the target has to exist on disk.
 */
const assert = require('node:assert/strict');
const test = require('node:test');
const fs = require('node:fs');
const path = require('node:path');

const WEBAPP = path.join(__dirname, '..', 'src', 'main', 'webapp');
const FORM_JSP_DIR = path.join(WEBAPP, 'WEB-INF', 'jsp', 'form');

const BASE_TAG = /<base\b[^>]*?>/i;
const RELATIVE_REF = /(?:src|href)\s*=\s*"([A-Za-z0-9_][A-Za-z0-9_./-]*\.(?:js|css|gif|png|jpe?g|bmp))"/gi;

/*
 * The other half of the same question. RELATIVE_REF deliberately starts at an
 * alphanumeric, so it matches only references the sweep has NOT rewritten --
 * which means every path this change produced was invisible to it. A typo in
 * one of the ~1,150 rewritten references would have stayed green here, and the
 * browser check samples four forms. These resolve against the webapp root.
 */
const CONTEXT_ROOTED_REF =
  /(?:src|href)\s*=\s*"(?:<%=\s*request\.getContextPath\(\)\s*%>|\$\{pageContext\.request\.contextPath\})(\/[A-Za-z0-9_./-]*\.(?:js|css|gif|png|jpe?g|bmp))"/gi;

/*
 * Two stylesheets are referenced by forms but ship nowhere in the webapp:
 * the Style1.css that the counsellor and reception assessments ask for, and formPositionHazard's
 * positionHazardStyle.css, which exists nowhere in the repository.
 * Context-rooting a reference to a file that does not exist would only move the
 * 404, so they are recorded here rather than silently skipped.
 */
const KNOWN_ABSENT_ASSETS = new Set(['Style1.css', 'positionHazardStyle.css']);

function formJsps() {
  return fs.readdirSync(FORM_JSP_DIR).filter((name) => name.endsWith('.jsp')).sort();
}

/**
 * The prefix a relative reference resolves against, or null when the page has
 * no <base>. Every <base> in these pages is built from getContextPath() plus
 * string literals, so the literals after that call are the path under the
 * context root.
 */
function baseprefix(source) {
  const tag = BASE_TAG.exec(source);
  if (!tag) {
    return null;
  }
  if (!tag[0].includes('getContextPath()')) {
    return null;
  }
  // Stop at the end of the scriptlet before reading literals. Taking them from the whole
  // remainder swept up the tag's own closing `">`, which then had to be stripped back out
  // one character at a time -- and stripping only the first occurrence is exactly the
  // incomplete-escaping shape CodeQL flags. Cutting at `%>` means there is nothing to strip.
  const expression = tag[0].split('getContextPath()').pop().split('%>')[0];
  const literals = expression.match(/"[^"]*"/g) || [];
  const prefix = literals.map((literal) => literal.slice(1, -1)).join('');
  return prefix.startsWith('/') ? prefix : `/${prefix}`;
}

test('every relative asset reference in a form JSP resolves to a file that exists', () => {
  const unresolved = [];
  for (const name of formJsps()) {
    const source = fs.readFileSync(path.join(FORM_JSP_DIR, name), 'utf8');
    const prefix = baseprefix(source);
    if (prefix === null) {
      continue;
    }
    for (const [, ref] of source.matchAll(RELATIVE_REF)) {
      if (KNOWN_ABSENT_ASSETS.has(path.basename(ref))) {
        continue;
      }
      if (!fs.existsSync(path.join(WEBAPP, prefix, ref))) {
        unresolved.push(`${name}: "${ref}" resolves to ${prefix}${ref}`);
      }
    }
  }
  assert.deepEqual(unresolved, [],
    `these references resolve against the page's <base> to somewhere no file exists:\n  ${unresolved.join('\n  ')}`);
});

test('every context-rooted asset reference in a form JSP resolves to a file that exists', () => {
  // Guards the output of the sweep itself: a mistyped segment in a rewritten path
  // produces a reference no relative-reference scan can see, because it no longer
  // starts relative.
  const unresolved = [];
  for (const name of formJsps()) {
    const source = fs.readFileSync(path.join(FORM_JSP_DIR, name), 'utf8');
    for (const [, ref] of source.matchAll(CONTEXT_ROOTED_REF)) {
      if (KNOWN_ABSENT_ASSETS.has(path.basename(ref))) {
        continue;
      }
      if (!fs.existsSync(path.join(WEBAPP, ref.replace(/^\//, '')))) {
        unresolved.push(`${name}: "${ref}" resolves to ${ref}`);
      }
    }
  }
  assert.deepEqual(unresolved, [],
    `these context-rooted references point at somewhere no file exists:\n  ${unresolved.join('\n  ')}`);
});

test('the context-rooted scan actually covers the sweep', () => {
  // Without this, a regex that stopped matching would make the test above pass
  // by checking nothing -- the same blindness the <base> parser guard prevents.
  let found = 0;
  for (const name of formJsps()) {
    const source = fs.readFileSync(path.join(FORM_JSP_DIR, name), 'utf8');
    found += [...source.matchAll(CONTEXT_ROOTED_REF)].length;
  }
  assert.ok(found >= 750,
    `only ${found} context-rooted references matched; the sweep rewrote far more than that`);
});

test('no form JSP builds an asset path in a scriptlet without the context path', () => {
  // formannualfemaleprint's checkMarks() assembled "<img src='graphics/...'>" in a
  // JSP declaration, where the reference is invisible to the src="..." scan above.
  const offenders = [];
  for (const name of formJsps()) {
    const source = fs.readFileSync(path.join(FORM_JSP_DIR, name), 'utf8');
    for (const [match] of source.matchAll(/src='[A-Za-z0-9_][A-Za-z0-9_./-]*\.(?:js|css|gif|png|jpe?g|bmp)'/gi)) {
      offenders.push(`${name}: ${match}`);
    }
  }
  assert.deepEqual(offenders, [],
    `these scriptlet-built references carry no context path:\n  ${offenders.join('\n  ')}`);
});

test('the base parser understands the pages it is meant to cover', () => {
  // Without this, a parser that quietly stopped recognising <base> would make the
  // resolution test above pass by covering nothing at all.
  // F40 retired six pages with base tags. Check every remaining declaration independently of the parser.
  const sources = formJsps().map(name => fs.readFileSync(path.join(FORM_JSP_DIR, name), 'utf8'));
  const declared = sources.filter(source => /<base\b/i.test(source));
  assert.ok(declared.length >= 78, `only ${declared.length} pages declare a base`);
  for (const source of declared) {
    const prefix = baseprefix(source);
    assert.match(prefix, /^\/[A-Za-z0-9_./-]*$/, `unparsable base prefix: ${JSON.stringify(prefix)}`);
  }
});

test('the known-absent list names only assets that really are absent', () => {
  // A guard on the guard: once one of these ships, the exemption has to go or it
  // starts hiding a real regression.
  for (const asset of KNOWN_ABSENT_ASSETS) {
    assert.ok(!fs.existsSync(path.join(WEBAPP, 'form', asset)),
      `${asset} now exists; remove it from KNOWN_ABSENT_ASSETS and context-root its references`);
  }
});

/*
 * The BC forms choose their stylesheet in a scriptlet (`bView ? "bcArStyleView.css" : "bcArStyle.css"`), which
 * neither pattern above can see. On BC-AR, BC-AR 2007 and BC-AR 2012 pages 2 and 3 the <base> came first, so the
 * bare name resolved against the context root and every one of those pages was drawn without its stylesheet.
 */
const CHOSEN_STYLESHEET = /href\s*=\s*"((?:<%=\s*request\.getContextPath\(\)\s*%>|\$\{pageContext\.request\.contextPath\})?[^"<]*)<%=\s*\w+\s*\?\s*"([\w.-]+\.css)"\s*:\s*"([\w.-]+\.css)"\s*%>"/g;

test('a stylesheet a form chooses in a scriptlet is context-rooted and both choices exist', () => {
  const wrong = [];
  let found = 0;
  for (const name of formJsps()) {
    const source = fs.readFileSync(path.join(FORM_JSP_DIR, name), 'utf8');
    for (const [, prefix, viewCss, editCss] of source.matchAll(CHOSEN_STYLESHEET)) {
      found++;
      if (!/^(?:<%=\s*request\.getContextPath\(\)\s*%>|\$\{pageContext\.request\.contextPath\})\/form\/$/.test(prefix)) {
        wrong.push(`${name}: "${viewCss}"/"${editCss}" is not prefixed with the context path and /form/`);
        continue;
      }
      for (const css of [viewCss, editCss]) {
        if (!fs.existsSync(path.join(WEBAPP, 'form', css))) wrong.push(`${name}: /form/${css} does not exist`);
      }
    }
    if (/href\s*=\s*"<%=\s*\w+\s*\?\s*"[\w.-]+\.css"/.test(source)) {
      wrong.push(`${name}: a stylesheet chosen in a scriptlet has no context path`);
    }
  }
  // The pattern must see the references it judges: the BC-AR, BC-AR 2007 and BC-AR 2012 pages and the other BC forms
  // choose 14 stylesheets this way. A pattern that matches none would pass whatever the pages say.
  assert.ok(found >= 14, `only ${found} scriptlet-chosen stylesheets were found`);
  assert.deepEqual(wrong, [], wrong.join('\n'));
});
