/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
const test = require('node:test');
const assert = require('node:assert/strict');
const crypto = require('node:crypto');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const { pageRoute } = require('./lib/page-routes');

const WEBAPP = path.join(__dirname, '..', 'src', 'main', 'webapp');
const CALCULATORS_DIR = path.join(WEBAPP, 'encounter', 'calculators');
const REDIRECT_JS_PATH = path.join(WEBAPP, 'js', 'encounter', 'carlosCalculatorRedirect.js');

function expectedSri(content) {
  return 'sha384-' + crypto.createHash('sha384').update(content).digest('base64');
}

function parseLinkAttributes(html) {
  const match = html.match(/<a\b([^>]*\bid="calculatorLink"[^>]*)>/i);
  assert.ok(match, 'calculatorLink anchor exists');
  const attrs = {};
  for (const attr of match[1].matchAll(/([a-zA-Z-]+)="([^"]*)"/g)) {
    attrs[attr[1].toLowerCase()] = attr[2];
  }
  return attrs;
}

function assertRedirectScript(html, redirectJs, file) {
  const scripts = [...html.matchAll(/<script\b([^>]*?)>([\s\S]*?)<\/script\b[^>]*>/gi)];
  assert.equal(scripts.length, 1, `${file} must load exactly one script`);
  assert.equal(scripts[0][2].trim(), '', `${file} must contain no inline script`);
  assert.match(scripts[0][1], /\bdefer\b/i, `${file} redirect script must be deferred`);
  assert.match(scripts[0][1], /\bsrc="\.\.\/\.\.\/js\/encounter\/carlosCalculatorRedirect\.js"/,
    `${file} must load ../../js/encounter/carlosCalculatorRedirect.js`);
  const integrity = /\bintegrity="([^"]+)"/.exec(scripts[0][1]);
  assert.ok(integrity, `${file} redirect script must carry an SRI integrity attribute`);
  assert.equal(integrity[1], expectedSri(redirectJs), `${file} SRI integrity must match carlosCalculatorRedirect.js`);
}

test('the webapp excludes all retired Framingham/UKPDS calculator files', () => {
  assert.equal(fs.existsSync(path.join(CALCULATORS_DIR, 'riskcalc')), false);
});

test('the chart menu and both saved bookmarks keep the retired risk calculation out of clinical use', () => {
  // The menu and the chart's Calculators drop-down are both built from EchartCalculator (so a
  // clinic can switch entries off). Neither that list nor the page that renders it may bring the
  // retired page back, and the coronary calculator that replaced it still receives sex and age.
  const catalog = fs.readFileSync(path.join(__dirname, '..', 'src', 'main', 'java', 'io', 'github',
    'carlos_emr', 'carlos', 'encounter', 'display', 'EchartCalculator.java'), 'utf8');
  assert.doesNotMatch(catalog, /riskcalc\//);
  assert.match(catalog, /"\/encounter\/calculators\/ViewCoronaryArteryDiseaseRiskPrediction", true,/);
  const index = fs.readFileSync(path.join(WEBAPP, 'WEB-INF', 'jsp', 'encounter', 'calculators.jsp'), 'utf8');
  assert.doesNotMatch(index, /riskcalc\//);
  assert.match(index, /calculator\.url\(ctx, patientSex, patientAge\)/);
  const descriptor = fs.readFileSync(path.join(WEBAPP, 'WEB-INF', 'web.xml'), 'utf8');
  const rule = descriptor.match(/<security-constraint>(?:(?!<\/security-constraint>)[\s\S])*?riskcalc\/\*(?:(?!<\/security-constraint>)[\s\S])*?<\/security-constraint>/);
  assert.ok(rule);
  assert.match(rule[0], /<auth-constraint\s*\/>/);
});

/*
 * The retired static copies. OsteoporoticFracture.htm and
 * CoronaryArteryDiseaseRiskPrediction.html were public duplicates of the
 * maintained WEB-INF pages and still carried the unguarded age ladder findings
 * 8 and 9 fixed there; each is now only a redirect, like GeneralCalculators.htm.
 */
const LEGACY = [
  ['OsteoporoticFracture.htm', 'ViewOsteoporoticFracture', true],
  ['CoronaryArteryDiseaseRiskPrediction.html', 'ViewCoronaryArteryDiseaseRiskPrediction', true],
  ['SimpleCalculator.htm', 'ViewSimpleCalculator', true],
  ['GeneralCalculators.htm', 'ViewGeneralCalculators', false],
];

for (const [file, route, includeSearch] of LEGACY) {
  test(`${file} is a redirect to ${route} with no calculator code left in it`, () => {
    const source = fs.readFileSync(path.join(CALCULATORS_DIR, file), 'utf8');
    const redirectJs = fs.readFileSync(REDIRECT_JS_PATH, 'utf8');
    assert.doesNotMatch(source, /age\s*<=|calculate\(|<form/i, `${file} still carries calculator code`);
    assert.match(source, /Copyright \(c\) 2001-2002\. Department of Family Medicine, McMaster University/,
      `${file} must keep its upstream copyright notice`);
    assertRedirectScript(source, redirectJs, file);
    const attrs = parseLinkAttributes(source);
    assert.equal(attrs.href, route, `${file} fallback href must point to ${route}`);
    assert.equal(attrs['data-target'], route, `${file} data-target must point to ${route}`);
    assert.equal(attrs['data-include-search'], String(includeSearch),
      `${file} data-include-search must be ${includeSearch}`);
    assert.ok(pageRoute(`/encounter/calculators/${route}`).pages.length, `${route} shows no page`);
  });
}

for (const [file, route, includeSearch] of LEGACY) {
  for (const [search, hash] of [['', ''], ['?sex=F&age=67', ''], ['?sex=M&age=72', '#top']]) {
    const expected = `${route}${includeSearch ? search : ''}${hash}`;
    const label = includeSearch
      ? `${file} forwards ${search || '(no query)'}${hash} to the maintained page`
      : `${file} drops ${search || '(no query)'} and preserves ${hash || '(no fragment)'}`;
    test(label, () => {
      const source = fs.readFileSync(path.join(CALCULATORS_DIR, file), 'utf8');
      const redirectJs = fs.readFileSync(REDIRECT_JS_PATH, 'utf8');
      assertRedirectScript(source, redirectJs, file);
      const attrs = parseLinkAttributes(source);
      const link = {
        href: attrs.href,
        getAttribute: name => (Object.hasOwn(attrs, name) ? attrs[name] : null),
      };
      let destination;
      // Executes only the checked-in redirect script in a mock VM; no external input or HTML output.
      vm.runInNewContext(redirectJs, {
        URL,
        document: { getElementById: id => (id === 'calculatorLink' ? link : null) },
        window: {
          location: {
            href: `https://carlos.example/carlos/encounter/calculators/${file}`,
            origin: 'https://carlos.example',
            search,
            hash,
            replace: (value) => { destination = value; },
          },
        },
      });
      assert.equal(destination, expected);
      assert.equal(link.href, expected);
    });
  }
}

test('carlosCalculatorRedirect.js refuses unsafe data-target values and missing anchors', () => {
  const redirectJs = fs.readFileSync(REDIRECT_JS_PATH, 'utf8');
  for (const target of ['', '../other', '//evil.example/x', 'https://evil.example/x', 'ViewBad?x=1']) {
    let replaced = false;
    const link = {
      href: 'fallback',
      getAttribute: name => (name === 'data-target' ? target : 'true'),
    };
    vm.runInNewContext(redirectJs, {
      URL,
      document: { getElementById: id => (id === 'calculatorLink' ? link : null) },
      window: {
        location: {
          href: 'https://carlos.example/carlos/encounter/calculators/GeneralCalculators.htm',
          origin: 'https://carlos.example',
          search: '?sex=F',
          hash: '#top',
          replace: () => { replaced = true; },
        },
      },
    });
    assert.equal(replaced, false, `must not redirect for target ${JSON.stringify(target)}`);
    assert.equal(link.href, 'fallback');
  }
  let replacedWithoutLink = false;
  vm.runInNewContext(redirectJs, {
    URL,
    document: { getElementById: () => null },
    window: {
      location: {
        href: 'https://carlos.example/carlos/encounter/calculators/GeneralCalculators.htm',
        origin: 'https://carlos.example',
        search: '',
        hash: '',
        replace: () => { replacedWithoutLink = true; },
      },
    },
  });
  assert.equal(replacedWithoutLink, false);
});
