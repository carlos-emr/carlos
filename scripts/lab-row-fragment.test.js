/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');
const web = path.join(__dirname, '../src/main/webapp');

test('the injected lab row initializes result and test-name tooltips with the shipped library', () => {
  const element = spec => ({ getAttribute: name => name === 'data-boxover' ? spec : null, style: {}, appendChild() {}, addEventListener() {} });
  const nodes = {
    preventionProcedure00_5: element('fade=[on] header=[137] body=[g/L 120 - 160]'),
    ahead0_5: element('fade=[on] header=[HEMOGLOBIN] body=[]'),
  };
  const rounded = [];
  const context = { window: { addEventListener() {} }, document: {
    addEventListener() {}, createElement: () => element(''), getElementById: id => nodes[id],
  }, Rounded: selector => rounded.push(selector) };
  vm.createContext(context);
  vm.runInContext(fs.readFileSync(path.join(web, 'share/javascript/boxover.js'), 'utf8'), context);
  const jsp = fs.readFileSync(path.join(web, 'WEB-INF/jsp/lab/DisplayLabValue.jsp'), 'utf8');
  // Render the fragment's actual inline script for one result and a deterministic row ID.
  const script = jsp.match(/<script\b[^>]*>([\s\S]*?)<\/script\b[^>]*>/i)[1]
    .replace(/<%=\s*""\+k\+""\+ran\s*%>/g, '00_5')
    .replace(/<%=ran%>/g, '0_5').replace(/<%(?![=!])[\s\S]*?%>/g, '');
  vm.runInContext(script, context);
  assert.match(jsp, /data-boxover="fade=/);
  const native = {title: 'header=[native] body=[untouched]', getAttribute: () => null};
  context.scanBO(native);
  assert.equal(native.hasbox, 2);
  assert.equal(native.title, 'header=[native] body=[untouched]');
  for (const speed of ['0', '-1', '4', 'Infinity', 'unknown', '0.3 words']) {
    const tooltip = element('header=[A] body=[B] fadespeed=[' + speed + ']');
    context.scanBO(tooltip);
    assert.equal(tooltip.fadespeed, 0.04);
  }
  const result = [];
  context.renderBoxoverText({appendChild: node => result.push(node.textContent)},
    'One &#91;two&#93; &amp; &lt;tag&gt; &amp;lt;');
  assert.deepEqual(result, ['One [two] & <tag> &lt;']);
  context.renderBoxoverText({appendChild: node => result.push(node.textContent)},
    'O&#39;Brien says &#34;hi&#34; &amp;#39;');
  assert.equal(result[1], `O'Brien says "hi" &#39;`);
  assert.equal(nodes.preventionProcedure00_5.boHDR, '137');
  assert.equal(nodes.preventionProcedure00_5.boBDY, 'g/L 120 - 160');
  assert.equal(nodes.ahead0_5.boHDR, 'HEMOGLOBIN');
  assert.equal(nodes.preventionProcedure00_5.hasbox, 1);
  assert.equal(nodes.ahead0_5.hasbox, 1);
  assert.deepEqual(rounded, ['div#preventionProcedure00_5', 'div#headPrevention0_5']);
});

test('the row loading indicator names an image included in the web application', () => {
  const jsp = fs.readFileSync(path.join(web, 'WEB-INF/jsp/lab/CumulativeLabValues.jsp'), 'utf8');
  const asset = jsp.match(/img\.setAttribute\('src', '\$\{carlos:forJavaScript\(pageContext\.request\.contextPath\)\}([^']+)'\)/)[1];
  assert.ok(fs.statSync(path.join(web, asset)).isFile(), `Missing row loading image: ${asset}`);
});

test('boxover tooltip payloads use the segment encoder', () => {
  // Delimiters must stay escaped through attribute decoding and field parsing.
  const offenders = [];
  const walk = dir => fs.readdirSync(dir, { withFileTypes: true }).forEach(entry => {
    const full = path.join(dir, entry.name);
    if (entry.isDirectory()) return walk(full);
    if (!/\.(jsp|jspf)$/.test(entry.name)) return;
    fs.readFileSync(full, 'utf8').split('\n').forEach((line, i) => {
      if (line.includes('fade=[') && !line.includes('<%--') && /context="htmlAttribute"/.test(line)) {
        offenders.push(`${path.relative(web, full)}:${i + 1}`);
      }
    });
  });
  walk(path.join(web, 'WEB-INF/jsp'));
  assert.deepEqual(offenders, []);
  const lab = fs.readFileSync(path.join(web, 'WEB-INF/jsp/lab/DisplayLabValue.jsp'), 'utf8');
  assert.equal((lab.match(/SafeEncode\.forTooltipText\(/g) || []).length, 4);
});
