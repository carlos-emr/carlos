/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const WEBAPP = path.join(__dirname, '..', 'src', 'main', 'webapp');
const CALCULATORS_DIR = path.join(WEBAPP, 'encounter', 'calculators');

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
  ['OsteoporoticFracture.htm', 'ViewOsteoporoticFracture'],
  ['CoronaryArteryDiseaseRiskPrediction.html', 'ViewCoronaryArteryDiseaseRiskPrediction'],
  ['SimpleCalculator.htm', 'ViewSimpleCalculator'],
  ['GeneralCalculators.htm', 'ViewGeneralCalculators'],
];

for (const [file, route] of LEGACY) {
  test(`${file} is a redirect to ${route} with no calculator code left in it`, () => {
    const source = fs.readFileSync(path.join(CALCULATORS_DIR, file), 'utf8');
    assert.doesNotMatch(source, /age\s*<=|calculate\(|<form/i, `${file} still carries calculator code`);
    assert.match(source, /Copyright \(c\) 2001-2002\. Department of Family Medicine, McMaster University/,
      `${file} must keep its upstream copyright notice`);
    const struts = fs.readFileSync(path.join(WEBAPP, 'WEB-INF', 'classes', 'struts-clinical.xml'), 'utf8');
    assert.ok(struts.includes(`<action name="encounter/calculators/${route}"`), `${route} is not a mapped action`);
  });
}

for (const [file, route] of LEGACY.slice(0, 3)) {
  for (const [search, hash] of [['', ''], ['?sex=F&age=67', ''], ['?sex=M&age=72', '#top']]) {
    test(`${file} forwards ${search || '(no query)'}${hash} to the maintained page`, () => {
      const source = fs.readFileSync(path.join(CALCULATORS_DIR, file), 'utf8');
      const start = source.indexOf('<script>');
      const end = source.indexOf('</script>', start);
      assert.ok(start >= 0 && end > start);
      const link = { href: route };
      let destination;
      // Executes only the checked-in fixture above in a mock VM; no external input or HTML output.
      // nosemgrep: javascript.lang.security.audit.unknown-value-with-script-tag.unknown-value-with-script-tag
      vm.runInNewContext(source.slice(start + '<script>'.length, end), {
        document: { getElementById: () => link },
        window: { location: { search, hash, replace: (value) => { destination = value; } } },
      });
      assert.equal(destination, `${route}${search}${hash}`);
      assert.equal(link.href, destination);
    });
  }
}
