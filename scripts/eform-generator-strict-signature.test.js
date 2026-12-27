/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */

/*
 * Signature stamps of forms built in the eForm Generator with "Strict User Signatures: Only signed
 * in users can stamp". The generator's own code writes the form's script here, and that script then
 * runs against a small stand-in for the page, so the test sees which signature a user gets.
 */
const assert = require('node:assert/strict');
const test = require('node:test');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const GENERATOR = path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/eform/eformGenerator.jsp');
const REFUSED = 'FAKE refusal: "nobody"';
const LOCUM = '900002';
const MAIN_DOCTOR = '900001';
const BLANK = '/carlos/eform/displayImage?imagefile=BNK.png';
const stampOf = (provider) => `/carlos/eform/displayImage?imagefile=consult_sig_${provider}.png`;

function between(source, start, end) {
  const from = source.indexOf(start);
  const to = source.indexOf(end, from);
  assert.ok(from >= 0 && to > from, `Not found in eformGenerator.jsp: ${start}`);
  return source.slice(from, to);
}

function decode(html) {
  return html.replace(/&lt;/g, '<').replace(/&gt;/g, '>').replace(/&quot;/g, '"')
    .replace(/&#39;/g, "'").replace(/&amp;/g, '&');
}

/** Runs the two parts of the generator that write the stamp script and its hidden fields. */
function generate(option) {
  const source = fs.readFileSync(GENERATOR, 'utf8')
    .replace(/<%=\s*request\.getContextPath\(\)\s*%>/g, '/carlos')
    .replace(/\$\{carlos:forJavaScript\(stampRefusedMessage\)\}/g, REFUSED.replace(/"/g, '\\x22'));
  const checked = new Set(['AddStamp2', option]);
  const context = {
    textTop: '',
    textBottom: '',
    document: { getElementById: (id) => ({ checked: checked.has(id) }) },
  };
  vm.runInNewContext([
    between(source, 'function htmlEncode(str) {', 'function escapeJsStringInHtml(str) {'),
    between(source, '// Support for consult_sig_xxx.png signatures', '//reference built in signatureControl'),
    between(source, '//auto load signature images', '//tickler settings'),
  ].join('\n'), context);
  return {
    script: between(decode(context.textTop), '<script type="text/javascript">', '</script>')
      .slice('<script type="text/javascript">'.length),
    fields: decode(context.textBottom),
  };
}

/** Opens a new form as `user` for a patient of MAIN_DOCTOR, or a saved one from its `saved` values. */
function open(form, { user, files, saved, lookup = 200 }) {
  const tags = { current_user_id: user, doctor_provider_no: MAIN_DOCTOR, current_user_ohip_no: '54321' };
  const elements = {};
  for (const [field] of form.fields.matchAll(/<input[^>]*>/g)) {
    const attribute = (name) => (field.match(new RegExp(`${name}="?([^" >]*)`)) || [])[1];
    const name = attribute('name');
    elements[attribute('id')] = {
      name, value: saved ? saved[name] || '' : tags[attribute('oscarDB')] || '',
    };
  }
  let source = BLANK;
  elements.Stamp = {
    get src() { return source; },
    set src(value) {
      source = value;
      const provider = (value.match(/consult_sig_(.*)\.png$/) || [])[1];
      if (provider !== undefined && !files.includes(provider) && this.onerror) this.onerror();
    },
  };
  const alerts = [];
  const requests = [];
  const context = {
    document: { getElementById: (id) => elements[id] || null },
    location: { search: '?fdid=77' },
    alert: (message) => alerts.push(message),
    DOMParser: class {
      parseFromString(html) {
        return { querySelector(selector) {
          const name = selector.match(/^input\[name="(.*)"\]$/)[1];
          const match = html.match(new RegExp(`name="${name}" value="([^"]*)"`));
          return match && { value: match[1] };
        } };
      }
    },
    XMLHttpRequest: class {
      open(method, url) { requests.push(`${method} ${url}`); }

      send() {
        if (lookup === 'offline') { this.onerror(); return; }
        this.status = lookup;
        this.responseText = lookup === 200
          ? `<input type="hidden" name="oscarAPCacheLookupType" value="current_user_id"/>
             <input type="hidden" name="current_user_id" value="${user}"/>`
          : '<title>Sign in</title>';
        this.onload();
      }
    },
  };
  context.window = context;
  vm.createContext(context);
  vm.runInContext(form.script, context);
  context.SignForm2();
  return {
    stamp: () => source,
    click: () => context.toggleMe(),
    save: () => Object.fromEntries(Object.values(elements).filter((e) => e.name).map((e) => [e.name, e.value])),
    alerts,
    requests,
  };
}

test('a strict form takes the signature of the signed-in user, not of the main doctor', () => {
  const page = open(generate('Strict'), { user: LOCUM, files: [LOCUM, MAIN_DOCTOR] });
  assert.equal(page.stamp(), stampOf(LOCUM));
});

test('a strict form stays unsigned when the signed-in user has no signature file', () => {
  const page = open(generate('Strict'), { user: LOCUM, files: [MAIN_DOCTOR] });
  assert.equal(page.stamp(), BLANK);
  page.click();
  assert.equal(page.stamp(), BLANK);
});

test('viewing a saved strict form keeps its signer', () => {
  const form = generate('Strict');
  const files = [LOCUM, MAIN_DOCTOR];
  const signed = open(form, { user: LOCUM, files }).save();
  const viewed = open(form, { user: MAIN_DOCTOR, files, saved: signed });
  assert.equal(viewed.stamp(), stampOf(LOCUM));
  assert.deepEqual(viewed.save(), signed);
  assert.deepEqual(viewed.requests, []);
});

test('signing a saved strict form signs it for the user who is signed in now', () => {
  const form = generate('Strict');
  const files = [LOCUM, MAIN_DOCTOR];
  const signed = open(form, { user: LOCUM, files }).save();
  const page = open(form, { user: MAIN_DOCTOR, files, saved: signed });
  page.click();
  assert.equal(page.stamp(), BLANK);
  page.click();
  assert.equal(page.stamp(), stampOf(MAIN_DOCTOR));
  assert.match(page.requests[0], /^GET \/carlos\/eform\/efmformapconfig_lookup\?.*key=current_user_id&fdid=77$/);
  assert.equal(open(form, { user: LOCUM, files, saved: page.save() }).stamp(), stampOf(MAIN_DOCTOR));
});

test('a strict form whose signature was removed is still unsigned when it is opened again', () => {
  const form = generate('Strict');
  const page = open(form, { user: LOCUM, files: [LOCUM] });
  page.click();
  assert.equal(open(form, { user: LOCUM, files: [LOCUM], saved: page.save() }).stamp(), BLANK);
});

for (const lookup of [403, 'offline']) {
  test(`a strict form is not signed when the signed-in user cannot be confirmed (${lookup})`, () => {
    const form = generate('Strict');
    const files = [LOCUM, MAIN_DOCTOR];
    const signed = open(form, { user: LOCUM, files }).save();
    const page = open(form, { user: MAIN_DOCTOR, files, saved: signed, lookup });
    page.click();
    page.click();
    assert.equal(page.stamp(), BLANK);
    assert.deepEqual(page.alerts, [REFUSED]);
  });
}

test('the PDF of a strict form is allowed the stamp of its signer', () => {
  // EFormPdfRenderGrantScanner reads the signer from the saved value named current_user_id.
  const saved = open(generate('Strict'), { user: LOCUM, files: [LOCUM] }).save();
  assert.equal(saved.current_user_id, LOCUM);
});

test('a delegation form still signs with the billing user, or else the main doctor', () => {
  const page = open(generate('Delegation'), { user: LOCUM, files: [LOCUM, MAIN_DOCTOR] });
  assert.equal(page.stamp(), stampOf(LOCUM));
  page.click();
  assert.equal(page.stamp(), BLANK);
  page.click();
  assert.equal(page.stamp(), stampOf(LOCUM));
});
