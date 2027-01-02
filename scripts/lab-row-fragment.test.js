/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const tooltip = require('../src/main/webapp/share/javascript/carlos-tooltip.js');
const web = path.join(__dirname, '../src/main/webapp');

function createFakeDom() {
  const makeNode = (tag) => {
    const attrs = new Map();
    const node = {
      tagName: String(tag).toUpperCase(),
      nodeType: 1,
      id: '',
      className: '',
      hidden: false,
      style: {},
      children: [],
      parentNode: null,
      ownerDocument: null,
      _textContent: '',
      get firstChild() { return this.children[0] || null; },
      get textContent() {
        if (this.children.length === 0) return this._textContent;
        return this.children.map(c => c.textContent).join('');
      },
      set textContent(v) {
        this.children = [];
        this._textContent = String(v == null ? '' : v);
      },
      appendChild(child) {
        child.parentNode = this;
        this.children.push(child);
        return child;
      },
      removeChild(child) {
        const idx = this.children.indexOf(child);
        if (idx >= 0) {
          this.children.splice(idx, 1);
          child.parentNode = null;
        }
        return child;
      },
      setAttribute(name, value) { attrs.set(name, String(value)); },
      getAttribute(name) { return attrs.has(name) ? attrs.get(name) : null; },
      removeAttribute(name) { attrs.delete(name); },
      querySelector(sel) {
        const cls = sel.startsWith('.') ? sel.slice(1) : null;
        for (const child of this.children) {
          if (cls && child.className === cls) return child;
          const found = child.querySelector ? child.querySelector(sel) : null;
          if (found) return found;
        }
        return null;
      },
      getBoundingClientRect() { return { left: 10, top: 10, bottom: 30, width: 180, height: 50 }; },
    };
    return node;
  };
  const head = makeNode('head');
  const body = makeNode('body');
  const byId = new Map();
  const doc = {
    head,
    body,
    createElement(tag) {
      const el = makeNode(tag);
      el.ownerDocument = doc;
      return el;
    },
    createTextNode(text) {
      return { nodeType: 3, textContent: String(text), parentNode: null };
    },
    getElementById(id) {
      if (byId.has(id)) return byId.get(id);
      const search = (root) => {
        for (const child of root.children) {
          if (child.id === id) return child;
          if (child.children) {
            const hit = search(child);
            if (hit) return hit;
          }
        }
        return null;
      };
      return search(head) || search(body);
    },
  };
  head.ownerDocument = doc;
  body.ownerDocument = doc;
  return { doc, makeNode };
}

test('the injected lab row uses delegated carlos-tooltip attributes and renders stored markup literally', () => {
  const jsp = fs.readFileSync(path.join(web, 'WEB-INF/jsp/lab/DisplayLabValue.jsp'), 'utf8');
  assert.match(jsp, /data-carlos-tooltip-header="/);
  assert.match(jsp, /data-carlos-tooltip-body="/);
  assert.doesNotMatch(jsp, /data-boxover|scanBO|Rounded\(|<script\b/i);

  const { doc, makeNode } = createFakeDom();
  const trigger = makeNode('div');
  trigger.ownerDocument = doc;
  trigger.setAttribute('data-carlos-tooltip-header', '137 <i data-xp="1">q</i>');
  trigger.setAttribute('data-carlos-tooltip-body', `g/L 120 - 160\nO'Brien says "hi" & [ok]`);

  assert.equal(tooltip.show(trigger, { clientX: 50, clientY: 60 }, doc, { innerWidth: 1024, innerHeight: 768 }), true);
  const el = tooltip.getTooltipElement();
  assert.equal(el.hidden, false);
  assert.equal(el.getAttribute('role'), 'tooltip');
  assert.equal(trigger.getAttribute('aria-describedby'), tooltip.TOOLTIP_ID);
  const hdr = el.querySelector('.carlos-tooltip-header');
  const bdy = el.querySelector('.carlos-tooltip-body');
  assert.equal(hdr.textContent, '137 <i data-xp="1">q</i>');
  assert.equal(hdr.children.filter(c => c.nodeType === 1).length, 0);
  assert.equal(bdy.textContent, `g/L 120 - 160O'Brien says "hi" & [ok]`);
  assert.equal(bdy.children[0].children.filter(c => c.tagName === 'BR').length, 1);
  assert.equal(bdy.children[0].children.filter(c => c.tagName === 'I').length, 0);
  tooltip.hide();
  assert.equal(el.hidden, true);
  assert.equal(trigger.getAttribute('aria-describedby'), null);
});

test('the row loading indicator names an image included in the web application', () => {
  const jsp = fs.readFileSync(path.join(web, 'WEB-INF/jsp/lab/CumulativeLabValues.jsp'), 'utf8');
  assert.match(jsp, /<carlos:script src="\/js\/lab\/cumulativeLabValues\.js"/);
  const script = fs.readFileSync(path.join(web, 'js/lab/cumulativeLabValues.js'), 'utf8');
  assert.match(script, /spinner\.src\s*=\s*settings\.spinnerUrl/);
  const assembler = fs.readFileSync(path.join(__dirname,
    '../src/main/java/io/github/carlos_emr/carlos/lab/pageUtil/CumulativeLabValuesViewModelAssembler.java'), 'utf8');
  const asset = assembler.match(/ctx\s*\+\s*"(\/images\/[^"]+)"/)[1];
  assert.ok(fs.statSync(path.join(web, asset)).isFile(), `Missing row loading image: ${asset}`);
});

test('legacy boxover and nifty references are removed and lab tooltip payloads are HTML-attribute encoded', () => {
  const offenders = [];
  const walk = dir => fs.readdirSync(dir, { withFileTypes: true }).forEach(entry => {
    const full = path.join(dir, entry.name);
    if (entry.isDirectory()) return walk(full);
    if (!/\.(jsp|jspf)$/.test(entry.name)) return;
    const text = fs.readFileSync(full, 'utf8');
    text.split('\n').forEach((line, i) => {
      if (!line.includes('<%--') && /\b(?:data-boxover|boxover\.js|nifty\.js|niftyCorners\.css|niftyPrint\.css)\b/.test(line)) {
        offenders.push(`${path.relative(web, full)}:${i + 1}`);
      }
    });
  });
  walk(path.join(web, 'WEB-INF/jsp'));
  assert.deepEqual(offenders, []);
  const lab = fs.readFileSync(path.join(web, 'WEB-INF/jsp/lab/DisplayLabValue.jsp'), 'utf8');
  const tooltipAttrs = [...lab.matchAll(/data-carlos-tooltip-(?:header|body)="([^"]*)"/g)].map(m => m[1]);
  assert.equal(tooltipAttrs.length, 3);
  for (const attr of tooltipAttrs) {
    assert.match(attr, /^\$\{carlos:forHtmlAttribute\([^)]+\)\}$/, `Unencoded tooltip attribute: ${attr}`);
  }
});
