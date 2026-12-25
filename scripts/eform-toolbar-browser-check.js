#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
// Isolated browser regression using the shipped JSP fragment, styles and scripts.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const http = require('node:http');
const {chromium} = require('playwright');
const {gotoApp, validateBaseUrl} = require('./lib/playwright-harness');
const web = path.join(__dirname, '../src/main/webapp');
const read = file => fs.readFileSync(path.join(web, file), 'utf8');
const toolbar = read('WEB-INF/jsp/eform/eformFloatingToolbar/eform_floating_toolbar.jspf')
  .replace(/<%[\s\S]*?%>/g, '').replace(/<fmt:[^>]*\/>/g, '')
  .replace(/\$\{[^}]*\}/g, '');
const errors = [];
let requests = [];
let otherRequests = [];
let searches = [];
const fallbackInput = '<input type="hidden" name="newForm" value="true" id="newForm" data-carlos-newform-fallback>';
// Template newForm controls that submit nothing as rendered, each beside the server's fallback.
const newFormMarkup = {
  button: '<button id="newFormButton" type="submit" name="newForm" value="False">Save as existing</button><button id="newFormDisablingButton" type="submit" name="newForm" value="False" onclick="this.disabled = true; this.form.requestSubmit(this); return false;">Save once</button>',
  checkbox: '<input type="checkbox" id="newFormControl" name="newForm" value="False">',
  listbox: '<select id="newFormControl" name="newForm" size="2"><option value="False">False</option></select>',
  disabled: '<input type="hidden" id="newFormControl" name="newForm" value="False" disabled>',
  // Submits newForm by name only: the server adds no fallback input, only the form default.
  named: '<input type="hidden" id="namedNewForm" name="newForm" value="False">',
};
const OLD_PROTOTYPE = `<script>${fs.readFileSync(path.join(__dirname, 'fixtures/eform/old-prototype-imitation.js'), 'utf8')}</script>`;
const WITHOUT_ITERATOR_TO_ARRAY = '<script>if (window.Iterator) delete window.Iterator.prototype.toArray;</script>';
let formLibrary = ''; // a script of the form's own, in the head as forms load them
const fixture = (owned = false, withList = false, newFormVariant = '', subjectVariant = '') => `<!doctype html><html><head>
<script src="/library/jquery/jquery-3.7.1.min.js"></script>
<script src="/share/javascript/carlosPhoneInput.js"></script>
<script>jQuery(function(){ document.getElementById('otherFaxInput').value='416-555-0123'; });</script>
<script src="/library/eforms/faxControl.js"></script>
<script src="/library/eforms/faxControl.js"></script>
<script src="/js/faxRecipientAutocomplete.js"></script>
${formLibrary}
<link rel="stylesheet" href="/eform/eformFloatingToolbar/bootstrap-eform-scoped.min.css">
<link rel="stylesheet" href="/eform/eformFloatingToolbar/eform_floating_toolbar_custom.css">
</head><body><form name="saveEForm" action="/eform/addEForm" method="post"${newFormVariant === 'named' ? ' data-carlos-newform-default="true"' : ''}>
<input id="context" value="" type="hidden"><input id="fid" value="1" type="hidden">
<input id="demographicNo" value="1" type="hidden">${subjectVariant === 'required-hidden' ? '' : '<label for="subject">Subject</label>'}
<span id="nativeSubjectRow">Subject: ${subjectVariant === 'empty-textarea' ? '<textarea id="subject" name="subject" required></textarea>' : subjectVariant === 'empty-select' ? '<select id="subject" name="subject" required><option value="">Choose</option><option value="Referral">Referral</option></select>' : subjectVariant === 'empty-optional-select' ? '<select id="subject" name="subject"><option value="">Choose</option><option value="Referral">Referral</option></select>' : subjectVariant === 'empty-disabled-select' ? '<select id="subject" name="subject" disabled><option value="">Choose</option><option value="Referral">Referral</option></select>' : `<input id="subject" name="subject" value="Designer subject" required${subjectVariant === 'readonly-checkbox' ? ' type="checkbox" readonly checked' : subjectVariant === 'readonly-text' ? ' type="text" readonly' : subjectVariant === 'readonly-textbox' ? ' type="textbox" readonly' : subjectVariant === 'required-hidden' ? ' type="hidden"' : subjectVariant === 'required-checkbox' ? ' type="checkbox"' : ''}>`}</span>
${owned ? '<input id="otherFaxInput" name="otherFaxInput" value="original">' : ''}
${withList ? '<select id="faxnumList"><option value="416-555-0101">Default clinic</option><option value="416-555-0102">Changed clinic</option><option value="">No list recipient</option></select>' : ''}
<input id="designerFax" value="416-555-0191">
<button id="designerAddFax" type="button" onclick="document.getElementById('otherFaxInput').value=document.getElementById('designerFax').value; AddOtherFax();">Use designer number</button>
${newFormMarkup[newFormVariant] ? newFormMarkup[newFormVariant] + (newFormVariant === 'named' ? '' : fallbackInput) : ''}
<input name="recipient" value="Existing name"><input name="recipientFaxNumber" value="416-555-0000">
<input name="SubmitButton" type="submit" value="Submit">
<input name="PrintButton" type="button" value="Print" onclick="window.print()">
<div id="lastPage" style="position:absolute;top:1800px;width:750px;height:400px;background:#eee">Last page
<input id="lastField" style="position:absolute;top:350px" value="Last field"></div>
</form>
<script src="/library/eforms/printControl.js"></script>
<script src="/eform/eformFloatingToolbar/eform_floating_toolbar.js"></script>
</body></html>`;
const server = http.createServer((req, res) => {
  if (req.url.startsWith('/eform/eformFloatingToolbar/eform_floating_toolbar') && !req.url.endsWith('.js') && !req.url.endsWith('.css')) {
    setTimeout(() => {res.setHeader('Content-Type', 'text/html'); res.end(toolbar);}, 600); return;
  }
  if (req.url.startsWith('/fixture')) {res.setHeader('Content-Type','text/html'); res.end(fixture(req.url.includes('owned=owned'), req.url.includes('selection=list'), (req.url.match(/newform=([a-z]+)/) || [])[1] || '', (req.url.match(/subject=([a-z-]+)/) || [])[1] || '')); return;}
  if (req.url.startsWith('/fax/SearchFaxRecipient')) {
    searches.push(req.url);
    res.setHeader('Content-Type', 'application/json');
    res.end(JSON.stringify([{name:'Example, Specialist', fax:'416-555-0199', badge:'Cardiology', type:'SPECIALIST'}])); return;
  }
  if (req.url === '/eform/otherRoute' && req.method === 'POST') {
    let body=''; req.on('data', chunk => {body += chunk;}); req.on('end', () => {
      otherRequests.push(new URLSearchParams(body)); res.setHeader('Content-Type', 'text/html'); res.end('Elsewhere');
    }); return;
  }
  if (req.url === '/eform/addEForm' && req.method === 'POST') {
    let body=''; req.on('data', chunk => {body += chunk;}); req.on('end', () => {
      requests.push(new URLSearchParams(body)); res.setHeader('Content-Type', 'text/html'); res.end('Saved');
    }); return;
  }
  const url = new URL(req.url, 'http://localhost');
  const target = path.resolve(web, '.'+url.pathname);
  if (target.startsWith(web+path.sep) && fs.existsSync(target) && fs.statSync(target).isFile()) {
    res.setHeader('Content-Type', target.endsWith('.css') ? 'text/css' : 'text/javascript');
    res.end(fs.readFileSync(target)); return;
  }
  res.statusCode=404; res.end();
});
(async () => {
  await new Promise(resolve => server.listen(0,'127.0.0.1',resolve));
  const browser = await chromium.launch({headless:true, args:['--no-sandbox'], ...(process.env.CHROME_PATH ? {executablePath:process.env.CHROME_PATH} : {})});
  try {
    const page = await browser.newPage({viewport:{width:1100,height:800}});
    page.on('pageerror', error => { errors.push(error.message); console.error(error.message); });
    // Selects the directory row, logging the autocomplete state when the row never appears.
    async function pickDirectoryRow() {
      await page.locator('#remoteFaxSuggestions .fax-ac-item').click().catch(async error => {
        console.error({searches, state: await page.evaluate(() => ({value: document.getElementById('remoteFaxRecipient').value, active: document.activeElement.id, open: document.getElementById('remoteFaxOptions').open}))});
        throw error;
      });
    }
    async function open(owned=false, withList=false, newFormVariant='', subjectVariant='') {
      if (newFormVariant === true) newFormVariant = 'button';
      requests=[];
      await gotoApp(page, validateBaseUrl(`http://127.0.0.1:${server.address().port}`), `/fixture?owned=${owned ? 'owned' : 'no'}&selection=${withList ? 'list' : 'no'}&newform=${newFormVariant || 'no'}&subject=${subjectVariant || 'plain'}`);
      await page.locator('#remoteFaxButton').waitFor();
      assert.equal(await page.locator('#otherFaxInput').count(),1);
      assert.equal(await page.locator('#otherFaxInput').inputValue(),'416-555-0123');
      assert.equal(await page.locator('#subject').isVisible(),false);
      assert.equal(await page.locator('label[for=subject]').isVisible(),false);
      assert.equal((await page.locator('#nativeSubjectRow').innerText()).trim(), '');
      assert.equal(await page.locator('#remote_eform_subject').inputValue(),
        subjectVariant.startsWith('empty-') ? '' : 'Designer subject');
      assert.equal(await page.locator('input[name=pdfButton]').isVisible(),false);
      assert.equal(await page.locator('#oscar-spinner-screen').isVisible(),false);
      await page.waitForFunction(() => document.getElementById('toolbarWrapper').getBoundingClientRect().top >= document.getElementById('lastPage').getBoundingClientRect().bottom);
    }
    // Signature pads (#3552): a canvas pad writes canvas.toDataURL() into an author-named hidden
    // field, a jSignature-style field holds base30 strokes and a mirrored pad repeats the PNG. The
    // save must post each as carlos-data-uri:<nonce>:<n> with the values under carlos-data-uri and
    // the nonce under carlos-data-uri-nonce, so the WAF exempts one known argument; SVG and typed
    // references post unchanged, while clinical prose uses its own carrier. Returns the PNG.
    const JSIGNATURE = 'data:image/jsignature;base30,3E13Z5Y5_1O24Z66';
    const SVG = 'data:image/svg+xml;base64,PHN2Zz4=';
    async function addSignaturePads(writeOnSubmit = false) {
      return page.evaluate(({jsignature, svg, writeOnSubmit}) => { // nosemgrep: javascript.playwright.security.audit.playwright-evaluate-arg-injection.playwright-evaluate-arg-injection -- the page function is a literal and its arguments are this file's constants, structured-cloned rather than interpolated into page script
        const form = document.forms[0];
        const canvas = document.createElement('canvas');
        canvas.width = 160; canvas.height = 40;
        const pen = canvas.getContext('2d');
        pen.beginPath(); pen.moveTo(5, 30); pen.bezierCurveTo(40, 0, 80, 40, 150, 10); pen.stroke();
        const png = canvas.toDataURL();
        const block = document.createElement('div');
        block.id = 'signatureBlock';
        block.innerHTML = '<img id="sigPreview" alt="signature"><input type="hidden" name="SignatureBox" id="SignatureBox">'
          + '<input type="hidden" name="StoreSignature1" id="StoreSignature1"><input type="hidden" name="MirrorSignature" id="MirrorSignature">'
          + '<textarea name="clinicalNote" id="clinicalNote">Routine follow up.</textarea><input type="hidden" name="svgDrawing" id="svgDrawing">'
          + '<input name="typedNote" id="typedNote" value="carlos-data-uri:0">';
        block.prepend(canvas);
        form.prepend(block);
        document.getElementById('sigPreview').src = png;
        document.getElementById('StoreSignature1').value = jsignature;
        document.getElementById('svgDrawing').value = svg;
        const pads = ['SignatureBox', 'MirrorSignature'].map(id => document.getElementById(id));
        if (writeOnSubmit) {
          // Templates commonly copy the pad into its field from their own submit handler.
          form.addEventListener('submit', () => pads.forEach(pad => { pad.value = png; }));
        } else {
          pads.forEach(pad => { pad.value = png; });
        }
        return png;
      }, {jsignature: JSIGNATURE, svg: SVG, writeOnSubmit});
    }
    // Boxes and lists as a clinician leaves them: a default-ticked box and list cleared, the third and
    // fourth of four boxes that share a name ticked, and one box switched off by the form's script. A
    // browser posts nothing for the cleared ones and only "on", twice, for the shared name.
    async function leaveBoxesAndLists() {
      await page.evaluate(() => {
        document.forms[0].insertAdjacentHTML('afterbegin', `<div id="choices">
          <input type="checkbox" name="consent" id="consent" checked><input type="checkbox" name="offByScript" id="offByScript" checked>
          <input type="checkbox" name="kept" checked>${'<input type="checkbox" name="standing">'.repeat(4)}
          <select name="areas" id="areas" multiple><option selected>North</option><option selected>South</option></select>
          <select name="keptAreas" multiple><option selected>East</option></select></div>`);
        document.getElementById('offByScript').disabled = true;
      });
      await page.locator('#consent').uncheck();
      await page.locator('input[name=standing]').nth(2).check();
      await page.locator('input[name=standing]').nth(3).check();
      await page.locator('#areas').selectOption([]);
    }
    function assertBoxesAndListsReported(request, label) {
      const reports = request.getAll('carlos-choice-state');
      assert.equal(reports.length, 1, `${label}: one report`);
      assert.match(reports[0], /^[A-Za-z0-9_-]+$/, `${label}: base64url`);
      assert.deepEqual(JSON.parse(Buffer.from(reports[0], 'base64url').toString('utf8')),
        {boxes: {consent: '0', standing: '0011'}, emptyLists: ['areas']}, label);
      assert.deepEqual(request.getAll('standing'), ['on', 'on'], label);
      for (const name of ['consent', 'offByScript', 'areas']) assert.equal(request.has(name), false, `${label}: ${name}`);
    }
    function assertCarriedProse(request, reference, expected, label) {
      const nonces = request.getAll('carlos-eform-prose-nonce');
      assert.equal(nonces.length, 1, label);
      assert.match(nonces[0], /^[0-9a-f]{32}$/, label);
      const values = request.getAll('carlos-eform-prose');
      const index = values.indexOf(expected);
      assert.ok(index >= 0, label);
      assert.equal(reference, `carlos-eform-prose:${nonces[0]}:${index}`, label);
    }
    function assertCarriedSignatures(request, png, label) {
      assert.match(png, /^data:image\/png;base64,[A-Za-z0-9+/]+={0,2}$/, `${label}: canvas wrote a PNG data URI`);
      const nonces = request.getAll('carlos-data-uri-nonce');
      assert.equal(nonces.length, 1, `${label}: one nonce`);
      assert.match(nonces[0], /^[0-9a-f]{32}$/, `${label}: nonce shape`);
      const ref = index => `carlos-data-uri:${nonces[0]}:${index}`;
      assert.equal(request.get('SignatureBox'), ref(0), label);
      assert.equal(request.get('StoreSignature1'), ref(1), label);
      assert.equal(request.get('MirrorSignature'), ref(0), label);
      assert.deepEqual(request.getAll('carlos-data-uri'), [png, JSIGNATURE], label);
      assertCarriedProse(request, request.get('clinicalNote'), 'Routine follow up.', label);
      assert.equal(request.get('typedNote'), 'carlos-data-uri:0', `${label}: typed text is never a reference`);
      assert.equal(request.get('svgDrawing'), SVG, `${label}: SVG is never carried`);
      for (const [name, value] of request.entries()) {
        if (name === 'carlos-data-uri' || name === 'carlos-image-link') continue;
        assert.ok(!/^data:image\/(?:png|jpeg|gif|webp|jsignature);/.test(value), `${label}: ${name} still posts a data URI`);
      }
    }
    // A form whose library replaced built-in methods and Element still saves its text, signatures, boxes and lists.
    async function saveWithOldPrototype(label, library) {
      formLibrary = library;
      await open();
      formLibrary = '';
      const png = await addSignaturePads();
      await leaveBoxesAndLists();
      assert.equal(await page.evaluate(() => Array.from([1], () => 2)[0] === 1 && JSON.stringify([]) === '"[]"'
        && !(document.body instanceof Element)), true, `${label}: the form's library is in effect`);
      await page.locator('#remoteSubmitButton').click();
      await page.waitForURL('**/eform/addEForm');
      assert.equal(requests.length, 1, label);
      assertCarriedSignatures(requests[0], png, label);
      assertBoxesAndListsReported(requests[0], label);
      assert.ok(requests[0].getAll('carlos-image-link').some(value => JSON.parse(value).value === png), label);
    }
    for (const owned of [false,true]) {
      await open(owned);
      await page.locator('#remoteFaxButton').click();
      await page.waitForURL('**/eform/addEForm');
      assert.equal(requests.length,1);
      assert.equal(requests[0].get('recipientFaxNumber'),'416-555-0123');
      assert.equal(requests[0].get('subject'),'Designer subject');
    }
    await open();
    await page.locator('#remoteFaxOptions summary').click();
    assert.equal(await page.locator('#remoteFaxNumber').inputValue(),'416-555-0123');
    const combobox = page.locator('#remoteFaxRecipient');
    assert.deepEqual(await combobox.evaluate(el => ['role', 'aria-autocomplete', 'aria-controls', 'aria-expanded']
      .map(name => el.getAttribute(name))), ['combobox', 'list', 'remoteFaxSuggestions', 'false']);
    assert.equal(await page.locator('#remoteFaxSuggestions').getAttribute('role'), 'listbox');
    await page.locator('#remoteFaxRecipient').fill('Example');
    await page.locator('#remoteFaxSuggestions [role=option]').first().waitFor();
    assert.equal(await combobox.getAttribute('aria-expanded'), 'true');
    const option = page.locator('#remoteFaxSuggestions [role=option]').first();
    assert.equal(await option.getAttribute('aria-selected'), 'false');
    await combobox.press('ArrowDown');
    assert.equal(await option.getAttribute('aria-selected'), 'true');
    assert.equal(await combobox.getAttribute('aria-activedescendant'), await option.getAttribute('id'));
    await pickDirectoryRow();
    assert.equal(await combobox.getAttribute('aria-expanded'), 'false');
    assert.equal(await combobox.getAttribute('aria-activedescendant'), null);
    assert.equal(await page.locator('#remoteFaxNumber').inputValue(),'416-555-0199');
    await page.locator('#remoteFaxOptions summary').click();
    await page.locator('#remoteFaxButton').click();
    await page.waitForURL('**/eform/addEForm');
    assert.equal(requests[0].get('recipientFaxNumber'),'416-555-0199');
    assert.equal(requests[0].get('recipient'),'Example, Specialist');
    // A number the clinician then types into the eForm's own fax field is the latest explicit choice
    // and replaces the directory selection (a programmatic copy would not).
    await open(true);
    await page.locator('#remoteFaxOptions summary').click();
    await page.locator('#remoteFaxRecipient').fill('Example');
    await pickDirectoryRow();
    assert.equal(await page.locator('#remoteFaxNumber').inputValue(),'416-555-0199');
    await page.locator('#remoteFaxOptions summary').click();
    await page.locator('#otherFaxInput').fill('416-555-0155');
    await page.locator('#otherFaxInput').press('Tab');
    await page.locator('#remoteFaxButton').click();
    await page.waitForURL('**/eform/addEForm');
    assert.equal(requests.length,1);
    assert.equal(requests[0].get('recipientFaxNumber'),'416-555-0155');
    // A native (keyboard) choice on the eForm's own list after a directory pick replaces the
    // directory recipient's name as well as its number; a retyped name is still kept (below).
    await open(false, true);
    await page.locator('#remoteFaxOptions summary').click();
    await page.locator('#remoteFaxRecipient').fill('Example');
    await pickDirectoryRow();
    assert.equal(await page.locator('#remoteFaxRecipient').inputValue(),'Example, Specialist');
    assert.equal(await page.locator('#remoteFaxNumber').inputValue(),'416-555-0199');
    await page.locator('#faxnumList').focus();
    await page.keyboard.press('ArrowDown');
    assert.equal(await page.locator('#faxnumList').inputValue(),'416-555-0102');
    assert.equal(await page.locator('#remoteFaxNumber').inputValue(),'416-555-0102');
    assert.equal(await page.locator('#remoteFaxRecipient').inputValue(),'Changed clinic');
    await page.locator('#remoteFaxOptions summary').click();
    await page.locator('#remoteFaxButton').click();
    await page.waitForURL('**/eform/addEForm');
    assert.equal(requests.length,1);
    assert.equal(requests[0].get('recipient'),'Changed clinic');
    assert.equal(requests[0].get('recipientFaxNumber'),'416-555-0102');
    // The same native list choice keeps a name the clinician typed after the directory pick.
    await open(false, true);
    await page.locator('#remoteFaxOptions summary').click();
    await page.locator('#remoteFaxRecipient').fill('Example');
    await pickDirectoryRow();
    await page.locator('#remoteFaxRecipient').fill('Typed After Directory');
    await page.locator('#faxnumList').focus();
    await page.keyboard.press('ArrowDown');
    assert.equal(await page.locator('#remoteFaxNumber').inputValue(),'416-555-0102');
    assert.equal(await page.locator('#remoteFaxRecipient').inputValue(),'Typed After Directory');
    // Retyping the name after a directory selection must not keep the selected recipient's number.
    await open();
    await page.locator('#remoteFaxOptions summary').click();
    await page.locator('#remoteFaxRecipient').fill('Example');
    await pickDirectoryRow();
    assert.equal(await page.locator('#remoteFaxNumber').inputValue(),'416-555-0199');
    await page.locator('#remoteFaxRecipient').fill('Someone Else');
    assert.equal(await page.locator('#remoteFaxNumber').inputValue(),'');
    await page.locator('#remoteFaxOptions summary').click();
    await page.locator('#remoteFaxButton').click();
    await page.waitForURL('**/eform/addEForm');
    assert.equal(requests.length,1);
    assert.equal(requests[0].get('recipient'),'Someone Else');
    assert.equal(requests[0].get('recipientFaxNumber'),'');
    // Nor the eForm's own number, and a number the clinician typed survives editing the name.
    await open();
    await page.locator('#remoteFaxOptions summary').click();
    assert.equal(await page.locator('#remoteFaxNumber').inputValue(),'416-555-0123');
    await page.locator('#remoteFaxRecipient').fill('Typed Recipient');
    assert.equal(await page.locator('#remoteFaxNumber').inputValue(),'');
    await page.locator('#remoteFaxNumber').fill('416-555-0177');
    await page.locator('#remoteFaxRecipient').fill('Typed Recipient Corrected');
    await page.locator('#remoteFaxOptions summary').click();
    await page.locator('#remoteFaxButton').click();
    await page.waitForURL('**/eform/addEForm');
    assert.equal(requests.length,1);
    assert.equal(requests[0].get('recipient'),'Typed Recipient Corrected');
    assert.equal(requests[0].get('recipientFaxNumber'),'416-555-0177');
    // Reverting a typed number to the eForm's own number makes it the eForm's again.
    await open();
    await page.locator('#remoteFaxOptions summary').click();
    await page.locator('#remoteFaxNumber').fill('416-555-0166');
    await page.locator('#remoteFaxFromForm').selectOption('');
    assert.equal(await page.locator('#remoteFaxNumber').inputValue(),'416-555-0123');
    await page.locator('#remoteFaxRecipient').fill('Reverted Recipient');
    assert.equal(await page.locator('#remoteFaxNumber').inputValue(),'');
    await page.locator('#remoteFaxOptions summary').click();
    await page.locator('#remoteFaxButton').click();
    await page.waitForURL('**/eform/addEForm');
    assert.equal(requests.length,1);
    assert.equal(requests[0].get('recipient'),'Reverted Recipient');
    assert.equal(requests[0].get('recipientFaxNumber'),'');
    // After the name is retyped, a new explicit list or designer choice fills the number again.
    await open(false, true);
    await page.locator('#remoteFaxOptions summary').click();
    await page.locator('#remoteFaxRecipient').fill('Retyped List Recipient');
    assert.equal(await page.locator('#remoteFaxNumber').inputValue(),'');
    await page.locator('#faxnumList').selectOption('416-555-0102');
    assert.equal(await page.locator('#remoteFaxNumber').inputValue(),'416-555-0102');
    await page.locator('#remoteFaxOptions summary').click();
    await page.locator('#remoteFaxButton').click();
    await page.waitForURL('**/eform/addEForm');
    assert.equal(requests.length,1);
    assert.equal(requests[0].get('recipient'),'Retyped List Recipient');
    assert.equal(requests[0].get('recipientFaxNumber'),'416-555-0102');
    await open();
    await page.locator('#remoteFaxOptions summary').click();
    await page.locator('#remoteFaxRecipient').fill('Retyped Designer Recipient');
    assert.equal(await page.locator('#remoteFaxNumber').inputValue(),'');
    await page.locator('#designerAddFax').click();
    assert.equal(await page.locator('#remoteFaxNumber').inputValue(),'416-555-0191');
    await page.locator('#remoteFaxOptions summary').click();
    await page.locator('#remoteFaxButton').click();
    await page.waitForURL('**/eform/addEForm');
    assert.equal(requests.length,1);
    assert.equal(requests[0].get('recipient'),'Retyped Designer Recipient');
    assert.equal(requests[0].get('recipientFaxNumber'),'416-555-0191');
    // A typed number is never replaced by a later list change, even after a name edit.
    await open(false, true);
    await page.locator('#remoteFaxOptions summary').click();
    await page.locator('#remoteFaxNumber').fill('416-555-0155');
    await page.locator('#remoteFaxRecipient').fill('Typed Then Listed');
    await page.locator('#faxnumList').selectOption('416-555-0102');
    assert.equal(await page.locator('#remoteFaxNumber').inputValue(),'416-555-0155');
    await open();
    await page.setViewportSize({width:600,height:800});
    await page.locator('#remoteFaxOptions summary').click();
    await page.locator('#remoteFaxNumber').fill('416-555-0188');
    await page.locator('#remoteFaxOptions summary').click();
    await page.locator('#remoteFaxButton').click();
    await page.waitForURL('**/eform/addEForm');
    assert.equal(requests[0].get('recipientFaxNumber'),'416-555-0188');
    await open();
    await page.locator('#closeToolbarButton').click();
    assert.equal(await page.locator('#remoteFaxButton').isVisible(),false);
    assert.equal(await page.locator('#openToolbarButton').isVisible(),true);
    await page.locator('#openToolbarButton').click();
    await page.locator('#remoteFaxButton').waitFor();
    await page.evaluate(() => ShowSpin(true));
    assert.equal(await page.locator('#oscar-spinner-screen').isVisible(),true);
    await page.evaluate(() => HideSpin());
    assert.equal(await page.locator('#oscar-spinner-screen').isVisible(),false);
    // An absolutely positioned page can grow without resizing its containing form.
    await page.evaluate(() => { document.getElementById('lastPage').style.height = '800px'; });
    await page.waitForFunction(() => document.getElementById('toolbarWrapper').getBoundingClientRect().top >= document.getElementById('lastPage').getBoundingClientRect().bottom);
    await open();
    await page.locator('#remote_eform_subject').fill('Unsaved revision');
    await page.evaluate(() => {
      window.needToConfirm = true;
      window.printCalls = 0;
      window.formPrint = window.print = () => { window.printCalls++; };
    });
    await page.locator('#remoteFaxOptions summary').click();
    await page.locator('#remoteFaxNumber').fill('555-0101');
    await page.locator('#remoteFaxOptions summary').click();
    await page.evaluate(() => remotePrint());
    assert.equal(await page.evaluate(() => window.printCalls), 0);
    assert.equal(requests.length, 0);
    assert.equal(await page.locator('#remoteFaxNumber').isVisible(), true);
    assert.equal(await page.locator('#remoteFaxNumber').getAttribute('aria-invalid'), 'true');
    // The production toolbar is outside the form. A refused fax must not reserve the
    // form's submission token or leave workflow inputs on a later, corrected plain Save.
    await open();
    await page.evaluate(() => {
      const token = document.createElement('input');
      token.name = 'carlosEformSubmission';
      document.forms[0].append(token);
    });
    await page.locator('#remoteFaxOptions summary').click();
    await page.locator('#remoteFaxNumber').fill('555-0101');
    await page.locator('#remoteFaxButton').click();
    assert.equal(requests.length, 0);
    assert.equal(await page.locator('[data-carlos-workflow-flag]').count(), 0);
    assert.equal(await page.evaluate(() => window.__carlosEformSubmissionGuard.isSubmitting(document.forms[0])), false);
    await page.locator('#remoteSubmitButton').click();
    assert.equal(requests.length, 0);
    assert.equal(await page.locator('#remoteSubmitButton').isEnabled(), true);
    await page.locator('#remoteFaxNumber').fill('(604) 555-0101 x22');
    await page.locator('#remoteSubmitButton').click();
    await page.waitForURL('**/eform/addEForm');
    assert.equal(requests.length, 1);
    assert.equal(requests[0].has('faxEForm'), false);
    // A typed number still wins if a customized toolbar has no recipient name field.
    await open();
    await page.locator('#remoteFaxOptions summary').click();
    await page.locator('#remoteFaxNumber').fill('416-555-0144');
    await page.evaluate(() => document.getElementById('remoteFaxRecipient').remove());
    await page.locator('#remoteFaxOptions summary').click();
    await page.locator('#remoteFaxButton').click();
    await page.waitForURL('**/eform/addEForm');
    assert.equal(requests.length, 1);
    assert.equal(requests[0].get('recipientFaxNumber'), '416-555-0144');
    assert.equal(requests[0].get('recipient'), '');
    // A toolbar without the name field from the start still tracks a typed replacement number.
    await page.route('**/eformFloatingToolbar/eform_floating_toolbar', route => route.fulfill({
      status: 200, contentType: 'text/html',
      body: toolbar.replace(/<input[^>]*id="remoteFaxRecipient"[^>]*>/, '')}));
    await open();
    assert.equal(await page.locator('#remoteFaxRecipient').count(), 0);
    assert.equal(await page.locator('#remoteFaxNumber').inputValue(), '416-555-0123');
    await page.locator('#remoteFaxOptions summary').click();
    await page.locator('#remoteFaxNumber').fill('416-555-0145');
    await page.locator('#remoteFaxOptions summary').click();
    await page.locator('#remoteFaxButton').click();
    await page.waitForURL('**/eform/addEForm');
    assert.equal(requests.length, 1);
    assert.equal(requests[0].get('recipientFaxNumber'), '416-555-0145');
    // The displayed number keeps following the eForm's list and designer choices, and always
    // equals the number posted.
    await open(false, true);
    assert.equal(await page.locator('#remoteFaxNumber').inputValue(), '416-555-0101');
    await page.locator('#faxnumList').selectOption('416-555-0102');
    assert.equal(await page.locator('#remoteFaxNumber').inputValue(), '416-555-0102');
    await page.locator('#remoteFaxButton').click();
    await page.waitForURL('**/eform/addEForm');
    assert.equal(requests.length, 1);
    assert.equal(requests[0].get('recipientFaxNumber'), '416-555-0102');
    await open();
    await page.locator('#designerAddFax').click();
    assert.equal(await page.locator('#remoteFaxNumber').inputValue(), '416-555-0191');
    await page.locator('#remoteFaxButton').click();
    await page.waitForURL('**/eform/addEForm');
    assert.equal(requests.length, 1);
    assert.equal(requests[0].get('recipientFaxNumber'), '416-555-0191');
    // The shared eForm-recipients selector is filled and wired; its choice is kept over a later
    // list change, like a number typed here.
    await open(false, true);
    await page.locator('#remoteFaxOptions summary').click();
    await page.locator('#remoteFaxFromForm option[value="416-555-0102"]').waitFor({state: 'attached'});
    await page.locator('#remoteFaxFromForm').selectOption('416-555-0102');
    assert.equal(await page.locator('#remoteFaxNumber').inputValue(), '416-555-0102');
    await page.locator('#remoteFaxOptions summary').click();
    await page.locator('#faxnumList').selectOption('416-555-0101');
    assert.equal(await page.locator('#remoteFaxNumber').inputValue(), '416-555-0102');
    await page.locator('#remoteFaxButton').click();
    await page.waitForURL('**/eform/addEForm');
    assert.equal(requests.length, 1);
    assert.equal(requests[0].get('recipientFaxNumber'), '416-555-0102');
    await page.unroute('**/eformFloatingToolbar/eform_floating_toolbar');
    // A missing directory script must leave manual fax entry and toolbar layout usable.
    await page.route('**/js/faxRecipientAutocomplete.js', route => route.fulfill({status:200,body:''}));
    await open();
    await page.locator('#remoteFaxOptions summary').click();
    await page.locator('#remoteFaxNumber').fill('416-555-0177');
    await page.locator('#remoteFaxOptions summary').click();
    await page.locator('#remoteFaxButton').click();
    await page.waitForURL('**/eform/addEForm');
    assert.equal(requests[0].get('recipientFaxNumber'), '416-555-0177');
    await page.unroute('**/js/faxRecipientAutocomplete.js');
    // A legacy AddOtherFax choice must win over an older nonempty faxnumList.
    await open(false, true);
    await page.locator('#designerAddFax').click();
    await page.locator('#remoteFaxButton').click();
    await page.waitForURL('**/eform/addEForm');
    assert.equal(requests[0].get('recipientFaxNumber'), '416-555-0191');
    await open(false, true);
    await page.locator('#designerAddFax').click();
    await page.locator('#faxnumList').selectOption('416-555-0102');
    await page.locator('#remoteFaxButton').click();
    await page.waitForURL('**/eform/addEForm');
    assert.equal(requests[0].get('recipientFaxNumber'), '416-555-0102');
    // Clearing the list changed last must not fall back to the other list's older choice.
    await open(false, true);
    await page.locator('#designerAddFax').click();
    await page.locator('#faxnumList').selectOption('416-555-0102');
    await page.locator('#faxnumList').selectOption('');
    await page.locator('#remoteFaxOptions summary').click();
    assert.equal(await page.locator('#remoteFaxNumber').inputValue(), '');
    await page.locator('#remoteFaxOptions summary').click();
    await page.locator('#remoteFaxButton').click();
    await page.waitForURL('**/eform/addEForm');
    assert.equal(requests.length, 1);
    assert.equal(requests[0].get('recipientFaxNumber'), '');
    // A number typed into the form's own other-fax field after clearing a list is used, not
    // the cleared list and not the older designer choice.
    await open(true, true);
    await page.locator('#designerAddFax').click();
    await page.locator('#faxnumList').selectOption('416-555-0102');
    await page.locator('#faxnumList').selectOption('');
    await page.locator('#otherFaxInput').fill('416-555-0133');
    await page.locator('#remoteFaxButton').click();
    await page.waitForURL('**/eform/addEForm');
    assert.equal(requests.length, 1);
    assert.equal(requests[0].get('recipientFaxNumber'), '416-555-0133');
    // That typed number is the clinician's own: naming its recipient afterwards keeps it.
    await open(true);
    await page.locator('#otherFaxInput').fill('416-555-0122');
    await page.locator('#otherFaxInput').blur();
    await page.locator('#remoteFaxOptions summary').click();
    assert.equal(await page.locator('#remoteFaxNumber').inputValue(), '416-555-0122');
    await page.locator('#remoteFaxRecipient').fill('Manual Recipient');
    assert.equal(await page.locator('#remoteFaxNumber').inputValue(), '416-555-0122');
    await page.locator('#remoteFaxOptions summary').click();
    await page.locator('#remoteFaxButton').click();
    await page.waitForURL('**/eform/addEForm');
    assert.equal(requests.length, 1);
    assert.equal(requests[0].get('recipient'), 'Manual Recipient');
    assert.equal(requests[0].get('recipientFaxNumber'), '416-555-0122');
    // Promoting the typed number with the form's AddOtherFax helper keeps it the clinician's.
    await open(true);
    await page.locator('#otherFaxInput').fill('416-555-0124');
    await page.evaluate(() => AddOtherFax());
    await page.locator('#remoteFaxOptions summary').click();
    assert.equal(await page.locator('#remoteFaxNumber').inputValue(), '416-555-0124');
    await page.locator('#remoteFaxRecipient').fill('Promoted Recipient');
    assert.equal(await page.locator('#remoteFaxNumber').inputValue(), '416-555-0124');
    await page.locator('#remoteFaxOptions summary').click();
    await page.locator('#remoteFaxButton').click();
    await page.waitForURL('**/eform/addEForm');
    assert.equal(requests.length, 1);
    assert.equal(requests[0].get('recipient'), 'Promoted Recipient');
    assert.equal(requests[0].get('recipientFaxNumber'), '416-555-0124');
    // A designer number copied in after typing is the designer's: retyping the name clears it.
    await open(true);
    await page.locator('#otherFaxInput').fill('416-555-0124');
    await page.locator('#designerAddFax').click();
    await page.locator('#remoteFaxOptions summary').click();
    assert.equal(await page.locator('#remoteFaxNumber').inputValue(), '416-555-0191');
    await page.locator('#remoteFaxRecipient').fill('Designer Recipient');
    assert.equal(await page.locator('#remoteFaxNumber').inputValue(), '');
    await page.locator('#remoteFaxOptions summary').click();
    await page.locator('#remoteFaxButton').click();
    await page.waitForURL('**/eform/addEForm');
    assert.equal(requests.length, 1);
    assert.equal(requests[0].get('recipientFaxNumber'), '');
    // A list choice made after it is the list's again: retyping the name clears it.
    await open(true, true);
    await page.locator('#otherFaxInput').fill('416-555-0122');
    await page.locator('#otherFaxInput').blur();
    await page.locator('#faxnumList').selectOption('416-555-0102');
    await page.locator('#remoteFaxOptions summary').click();
    assert.equal(await page.locator('#remoteFaxNumber').inputValue(), '416-555-0102');
    await page.locator('#remoteFaxRecipient').fill('Different Recipient');
    assert.equal(await page.locator('#remoteFaxNumber').inputValue(), '');
    await page.locator('#remoteFaxOptions summary').click();
    await page.locator('#remoteFaxButton').click();
    await page.waitForURL('**/eform/addEForm');
    assert.equal(requests.length, 1);
    assert.equal(requests[0].get('recipient'), 'Different Recipient');
    assert.equal(requests[0].get('recipientFaxNumber'), '');
    await open();
    await page.locator('#remoteFaxOptions summary').click();
    await page.locator('#remoteFaxNumber').fill('');
    await page.locator('#remoteFaxOptions summary').click();
    await page.locator('#remoteFaxButton').click();
    await page.waitForURL('**/eform/addEForm');
    assert.equal(requests[0].get('recipientFaxNumber'), '');
    await open();
    // A form author can populate the O19 select after the toolbar has loaded.
    await page.evaluate(() => {
      const select = document.getElementById('otherFaxSelect');
      select.add(new Option('Clinic One','416-555-0141'));
      select.add(new Option('Clinic Two','416-555-0142'));
    });
    await page.locator('#remoteFaxOptions summary').click();
    await page.locator('#remoteFaxFromForm').selectOption('416-555-0142');
    await page.locator('#remoteFaxOptions summary').click();
    await page.locator('#remoteFaxButton').click();
    await page.waitForURL('**/eform/addEForm');
    assert.equal(requests[0].get('recipientFaxNumber'),'416-555-0142');
    assert.equal(requests[0].get('recipient'),'Clinic Two');
    // Markup as EForm.ensureNewFormInput() emits it beside a template's own newForm submit
    // button: the toolbar's save posts newForm=true once, the button posts only its own value,
    // and a cancelled button submission does not lose the flag.
    await open(false, false, true);
    await page.locator('#remoteSubmitButton').click();
    await page.waitForURL('**/eform/addEForm');
    assert.equal(requests.length, 1);
    assert.deepEqual(requests[0].getAll('newForm'), ['true']);
    await open(false, false, true);
    await page.locator('#newFormButton').click();
    await page.waitForURL('**/eform/addEForm');
    assert.equal(requests.length, 1);
    assert.deepEqual(requests[0].getAll('newForm'), ['False']);
    // A template onsubmit that disables its newForm button (against double submits) leaves no
    // newForm value in the submission; newForm=true must still be posted, once.
    await open(false, false, true);
    await page.evaluate(() => {
      document.forms[0].addEventListener('submit', () => {
        document.getElementById('newFormButton').disabled = true;
      });
    });
    await page.locator('#newFormButton').click();
    await page.waitForURL('**/eform/addEForm');
    assert.equal(requests.length, 1);
    assert.deepEqual(requests[0].getAll('newForm'), ['true']);
    // Same with an inline onsubmit attribute.
    await open(false, false, true);
    await page.evaluate(() => {
      document.forms[0].setAttribute('onsubmit', "document.getElementById('newFormButton').disabled = true;");
    });
    await page.locator('#newFormButton').click();
    await page.waitForURL('**/eform/addEForm');
    assert.equal(requests.length, 1);
    assert.deepEqual(requests[0].getAll('newForm'), ['true']);
    // A template that disables its button before submitting with it posts no button value.
    await open(false, false, true);
    await page.locator('#newFormDisablingButton').click();
    await page.waitForURL('**/eform/addEForm');
    assert.equal(requests.length, 1);
    assert.deepEqual(requests[0].getAll('newForm'), ['true']);
    await open(false, false, true);
    await page.evaluate(() => {
      document.forms[0].addEventListener('submit', event => {
        event.preventDefault();
        window.cancelledSubmit = true;
      }, {once: true});
    });
    await page.locator('#newFormButton').click();
    await page.waitForFunction(() => window.cancelledSubmit === true);
    assert.equal(requests.length, 0);
    await page.locator('#remoteSubmitButton').click();
    await page.waitForURL('**/eform/addEForm');
    assert.equal(requests.length, 1);
    assert.deepEqual(requests[0].getAll('newForm'), ['true']);
    // The fallback stays in the page for template scripts (id, name, value) but is never
    // serialized itself; newForm is reconciled against what the browser actually submits.
    await open(false, false, 'checkbox');
    assert.deepEqual(await page.evaluate(() => {
      const fallback = document.getElementById('newForm');
      return [fallback.name, fallback.value, fallback.disabled];
    }), ['newForm', 'true', true]);
    // A template newForm control whose state changes after load posts only its own value, both
    // through the toolbar's save and through a submitter-less form.submit(); one that still
    // contributes nothing leaves newForm=true, once.
    for (const variant of ['checkbox', 'listbox', 'disabled']) {
      for (const path of ['toolbar', 'form.submit']) {
        for (const changed of [false, true]) {
          await open(false, false, variant);
          // A literal page function switched on the variant name, so evaluate() never runs a
          // function looked up at run time.
          if (changed) {
            await page.evaluate((kind) => {
              const control = document.getElementById('newFormControl');
              if (kind === 'checkbox') control.checked = true;
              else if (kind === 'listbox') control.options[0].selected = true;
              else if (kind === 'disabled') control.disabled = false;
              else throw new Error(`unknown newForm control variant: ${kind}`);
            }, variant);
          }
          if (path === 'toolbar') await page.locator('#remoteSubmitButton').click();
          else await page.evaluate(() => document.forms[0].submit());
          await page.waitForURL('**/eform/addEForm');
          assert.equal(requests.length, 1, `${variant} ${path} ${changed}`);
          assert.deepEqual(requests[0].getAll('newForm'), changed ? ['False'] : ['true'],
            `${variant} via ${path}, changed=${changed}`);
        }
      }
    }
    // A template that submits newForm by name only gets no fallback input, just the form default:
    // its own value posts alone, and if its script disables the control newForm=true still posts.
    for (const path of ['toolbar', 'form.submit']) {
      for (const disable of [false, true]) {
        await open(false, false, 'named');
        assert.equal(await page.locator('input[data-carlos-newform-fallback]').count(), 0);
        if (disable) await page.evaluate(() => { document.getElementById('namedNewForm').disabled = true; });
        if (path === 'toolbar') await page.locator('#remoteSubmitButton').click();
        else await page.evaluate(() => document.forms[0].submit());
        await page.waitForURL('**/eform/addEForm');
        assert.equal(requests.length, 1, `named ${path} ${disable}`);
        assert.deepEqual(requests[0].getAll('newForm'), disable ? ['true'] : ['False'],
          `named via ${path}, disabled=${disable}`);
      }
    }
    // The template's subject is required; hiding it must not let an empty toolbar subject save.
    await open();
    await page.locator('#remote_eform_subject').fill('');
    const blockedUrl = page.url();
    await page.locator('#remoteSubmitButton').click();
    assert.equal(await page.evaluate(() => document.activeElement.id), 'remote_eform_subject');
    assert.equal(await page.evaluate(() => document.getElementById('remote_eform_subject').validity.valueMissing), true);
    assert.equal(page.url(), blockedUrl);
    assert.equal(requests.length, 0);
    await page.locator('#remote_eform_subject').fill('Toolbar subject');
    await page.locator('#remoteSubmitButton').click();
    await page.waitForURL('**/eform/addEForm');
    assert.equal(requests.length, 1);
    assert.equal(requests[0].get('subject'), 'Toolbar subject');
    // A required but disabled (directly or through a disabled fieldset) or readonly template
    // subject is excluded from validation, so an empty toolbar subject still saves.
    for (const disable of ['direct', 'fieldset', 'readonly']) {
      await open();
      await page.evaluate(mode => {
        const subject = document.getElementById('subject');
        if (mode === 'readonly') { subject.readOnly = true; return; }
        if (mode === 'direct') { subject.disabled = true; return; }
        const fieldset = document.createElement('fieldset');
        fieldset.disabled = true;
        subject.replaceWith(fieldset);
        fieldset.append(subject);
      }, disable);
      await page.locator('#remote_eform_subject').fill('');
      await page.locator('#remoteSubmitButton').click();
      await page.waitForURL('**/eform/addEForm');
      assert.equal(requests.length, 1);
      // A disabled template subject is not a successful control, so no subject is posted; a
      // readonly one still submits (empty).
      assert.equal(requests[0].get('subject'), disable === 'readonly' ? '' : null);
    }
    // Template-authored readonly: a text subject is exempt from its requirement.
    await open(false, false, false, 'readonly-text');
    await page.locator('#remote_eform_subject').fill('');
    await page.locator('#remoteSubmitButton').click();
    await page.waitForURL('**/eform/addEForm');
    assert.equal(requests.length, 1);
    // An unknown type such as "textbox" is a text field to the browser, so readonly applies.
    await open(false, false, false, 'readonly-textbox');
    await page.locator('#remote_eform_subject').fill('');
    await page.locator('#remoteSubmitButton').click();
    await page.waitForURL('**/eform/addEForm');
    assert.equal(requests.length, 1);
    // required is ignored on an authored hidden subject (a hidden input is never
    // constraint-validated and has no label), so it must not block the toolbar's save.
    await open(false, false, false, 'required-hidden');
    await page.locator('#remote_eform_subject').fill('');
    await page.locator('#remoteSubmitButton').click();
    await page.waitForURL('**/eform/addEForm');
    assert.equal(requests.length, 1);
    assert.equal(requests[0].get('subject'), '');
    // A required checkbox subject means "checked", which toolbar text cannot express, and the
    // hidden control can no longer be checked: checked or unchecked, an empty toolbar subject saves.
    for (const checkboxVariant of ['readonly-checkbox', 'required-checkbox']) {
      await open(false, false, false, checkboxVariant);
      await page.locator('#remote_eform_subject').fill('');
      await page.locator('#remoteSubmitButton').click();
      await page.waitForURL('**/eform/addEForm');
      assert.equal(requests.length, 1, checkboxVariant);
      // moveSubjectReverse() made the checkbox type="hidden", which always submits, checked or not:
      // both post the (empty) toolbar subject, never the authored value.
      assert.equal(requests[0].get('subject'), '', checkboxVariant);
    }
    // A required textarea or select subject that starts empty is only hidden, so it still takes part
    // in form validation: the toolbar value must reach it first, or every save is blocked.
    for (const [emptyVariant, typed] of [['empty-textarea', 'Typed subject'], ['empty-select', 'Referral']]) {
      await open(false, false, false, emptyVariant);
      await page.locator('#remote_eform_subject').fill(typed);
      await page.locator('#remoteSubmitButton').click();
      await page.waitForURL('**/eform/addEForm');
      assert.equal(requests.length, 1, emptyVariant);
      assert.equal(requests[0].get('subject'), typed, emptyVariant);
    }
    // Text that is none of a select's options is lost: the required select blocked with the hidden
    // select's own message, while the optional one silently saved an empty subject. Either way it
    // now blocks on the toolbar field and clears once the clinician edits it.
    for (const selectVariant of ['empty-select', 'empty-optional-select']) {
      await open(false, false, false, selectVariant);
      const selectUrl = page.url();
      await page.locator('#remote_eform_subject').fill('Not an option');
      await page.locator('#remoteSubmitButton').click();
      assert.equal(await page.evaluate(() => document.activeElement.id), 'remote_eform_subject', selectVariant);
      assert.equal(await page.evaluate(() => document.getElementById('remote_eform_subject').validity.customError), true, selectVariant);
      assert.equal(page.url(), selectUrl);
      assert.equal(requests.length, 0, selectVariant);
      await page.locator('#remote_eform_subject').fill('Referral');
      assert.equal(await page.evaluate(() => document.getElementById('remote_eform_subject').validity.customError), false);
      await page.locator('#remoteSubmitButton').click();
      await page.waitForURL('**/eform/addEForm');
      assert.equal(requests[0].get('subject'), 'Referral', selectVariant);
    }
    // A disabled option, or one in a disabled optgroup, is never submitted: typing its value blocks
    // like a non-option, while an empty optional subject still saves.
    for (const [typed, expectBlocked] of [['Archived', true], ['Legacy', true], ['', false]]) {
      await open(false, false, false, 'empty-optional-select');
      await page.evaluate(() => {
        const select = document.getElementById('subject');
        select.insertAdjacentHTML('beforeend',
          '<option value="Archived" disabled>Archived</option><optgroup label="Old" disabled><option value="Legacy">Legacy</option></optgroup>');
      });
      const optionUrl = page.url();
      await page.locator('#remote_eform_subject').fill(typed);
      await page.locator('#remoteSubmitButton').click();
      if (expectBlocked) {
        assert.equal(await page.evaluate(() => document.getElementById('remote_eform_subject').validity.customError), true, typed);
        assert.equal(page.url(), optionUrl);
        assert.equal(requests.length, 0, typed);
      } else {
        await page.waitForURL('**/eform/addEForm');
        assert.equal(requests[0].get('subject'), '');
      }
    }
    // A stale option error must not outlive a correction the template makes to its own subject
    // (moveSubjectReverse() copies it to the toolbar without the toolbar's input event).
    await open(false, false, false, 'empty-select');
    await page.locator('#remote_eform_subject').fill('Not an option');
    await page.locator('#remoteSubmitButton').click();
    assert.equal(requests.length, 0);
    await page.evaluate(() => {
      const select = document.getElementById('subject');
      select.value = 'Referral';
      select.dispatchEvent(new Event('input'));
    });
    assert.equal(await page.locator('#remote_eform_subject').inputValue(), 'Referral');
    await page.locator('#remoteSubmitButton').click();
    await page.waitForURL('**/eform/addEForm');
    assert.equal(requests[0].get('subject'), 'Referral');
    // A disabled select subject, directly or through a disabled fieldset, is neither validated nor
    // submitted, so non-option text does not block the save (and no subject is posted).
    for (const disabledBy of ['attribute', 'fieldset']) {
      await open(false, false, false, disabledBy === 'attribute' ? 'empty-disabled-select' : 'empty-optional-select');
      if (disabledBy === 'fieldset') {
        await page.evaluate(() => {
          const subject = document.getElementById('subject');
          const fieldset = document.createElement('fieldset');
          fieldset.disabled = true;
          subject.replaceWith(fieldset);
          fieldset.append(subject);
        });
      }
      await page.locator('#remote_eform_subject').fill('Not an option');
      await page.locator('#remoteSubmitButton').click();
      await page.waitForURL('**/eform/addEForm');
      assert.equal(requests.length, 1, disabledBy);
      assert.equal(requests[0].get('subject'), null, disabledBy);
    }
    // A required text subject still blocks an empty toolbar subject.
    await open();
    const textUrl = page.url();
    await page.locator('#remote_eform_subject').fill('');
    await page.locator('#remoteSubmitButton').click();
    assert.equal(await page.evaluate(() => document.activeElement.id), 'remote_eform_subject');
    assert.equal(page.url(), textUrl);
    assert.equal(requests.length, 0);
    // A browser has nowhere to show its message at a field that is not displayed. Save opens a closed
    // section for it, and otherwise names the field; it never refuses without a word.
    async function addNumberField(before, after) {
      await page.evaluate(([start, end]) => { // nosemgrep: javascript.playwright.security.audit.playwright-evaluate-arg-injection.playwright-evaluate-arg-injection -- the page function is a literal and its arguments are this file's constants
        document.forms[0].insertAdjacentHTML('afterbegin', `${start}<label for="weight">Weight
          (kg)</label><input type="number" name="weight" id="weight">${end}`);
        document.getElementById('weight').value = '72.5';
      }, [before, after]);
    }
    const said = [];
    const hear = dialog => { said.push(dialog.message()); return dialog.accept(); };
    page.on('dialog', hear);
    const refusal = () => page.evaluate(() => ({focus: document.activeElement.id,
      reason: document.getElementById('weight')?.validationMessage,
      spinner: document.getElementById('oscar-spinner-screen').classList.contains('active-oscar-spinner'),
      flags: document.querySelectorAll('[data-carlos-workflow-flag]').length}));
    for (const library of ['', OLD_PROTOTYPE]) {
      for (const button of ['remoteSubmitButton', 'remoteDownloadButton', 'remoteFaxButton', 'remotePrintButton']) {
        const label = `hidden field, ${button}${library && ', old Prototype'}`;
        said.length = 0;
        formLibrary = library;
        await open();
        formLibrary = '';
        await addNumberField('<div id="vitals" style="display:none">', '</div>');
        await page.evaluate(() => { window.print = () => { window.printed = true; }; });
        await page.locator(`#${button}`).click();
        const state = await refusal();
        assert.equal(said.length, 1, label);
        assert.ok(state.reason && said[0].includes('"Weight (kg)"') && said[0].includes(state.reason), `${label}: ${said[0]}`);
        assert.equal(state.spinner, false, label);
        assert.equal(state.flags, 0, label);
        assert.equal(await page.evaluate(() => window.printed), undefined, label);
        assert.equal(requests.length, 0, label);
      }
    }
    // Shown and corrected, the same form saves, once and without a second message.
    await page.evaluate(() => { document.getElementById('vitals').style.display = ''; });
    await page.locator('#weight').fill('72');
    await page.locator('#remoteSubmitButton').click();
    await page.waitForURL('**/eform/addEForm');
    assert.equal(requests.length, 1);
    assert.equal(requests[0].get('weight'), '72');
    assert.equal(said.length, 1);
    // Closed sections, one inside the other, are opened: the browser then shows its message there.
    said.length = 0;
    await open();
    await addNumberField('<details id="outer"><summary>History</summary><details id="inner"><summary>Vitals</summary>', '</details></details>');
    await page.locator('#remoteSubmitButton').click();
    assert.equal((await refusal()).focus, 'weight');
    assert.equal(await page.locator('#weight').isVisible(), true);
    assert.deepEqual(said, []);
    assert.equal(requests.length, 0);
    // With a displayed field to correct as well, the browser shows that one first, as before.
    await open();
    await addNumberField('<div style="display:none">', '</div>');
    await page.evaluate(() => { document.getElementById('lastField').required = true; });
    await page.locator('#lastField').fill('');
    await page.locator('#remoteSubmitButton').click();
    assert.equal((await refusal()).focus, 'lastField');
    assert.deepEqual(said, []);
    assert.equal(requests.length, 0);
    // A box drawn by the form's own style has a label that wraps it; a field without a label has its name.
    // The text is the server's, in the clinician's language, when the toolbar has it.
    for (const [markup, name, text] of [
      ['<label><input type="checkbox" id="weight" name="agree" required style="display:none"> <b>Consent</b> given</label>', 'Consent given'],
      ['<select id="weight" name="side" required style="visibility:hidden"><option value="">Choose</option></select>', 'side', 'Pole "{0}": {1}'],
    ]) {
      said.length = 0;
      await open();
      if (text) await page.locator('#eform_floating_toolbar').evaluate((el, value) => el.setAttribute('data-invalid-field-hidden', value), text);
      await page.evaluate(html => document.forms[0].insertAdjacentHTML('afterbegin', html), markup); // nosemgrep: javascript.playwright.security.audit.playwright-evaluate-arg-injection.playwright-evaluate-arg-injection -- literal page function; the argument is this file's constant
      await page.locator('#remoteSubmitButton').click();
      assert.equal(said.length, 1, name);
      assert.ok(said[0].includes(`"${name}"`), `${name}: ${said[0]}`);
      if (text) assert.equal(said[0], `Pole "side": ${(await refusal()).reason}`);
      assert.equal(requests.length, 0, name);
    }
    // A form's own Sign & Save can be pressed while the toolbar is hidden. The toolbar comes back when
    // the field to correct is the toolbar's.
    for (const [field, value] of [['remote_eform_subject', ''], ['remoteFaxNumber', '416-555']]) {
      said.length = 0;
      await open();
      await page.evaluate(() => {
        const form = document.forms[0];
        form.querySelector('input[name=SubmitButton]').remove();
        form.insertAdjacentHTML('beforeend', '<button type="button" id="SubmitButton">Sign &amp; Save</button>');
        document.getElementById('SubmitButton').addEventListener('click', () => form.submit());
        hideElements();
        document.getElementById('remoteFaxOptions').open = true;
      });
      await page.locator(`#${field}`).fill(value);
      await page.locator('#closeToolbarButton').click();
      assert.equal(await page.locator(`#${field}`).isVisible(), false, field);
      await page.locator('#SubmitButton').click();
      assert.equal(await page.locator(`#${field}`).isVisible(), true, `${field}: shown again`);
      assert.equal((await refusal()).focus, field);
      assert.equal(await page.locator('#openToolbarButton').isVisible(), false, field);
      assert.deepEqual(said, [], field);
      assert.equal(requests.length, 0, field);
    }
    page.off('dialog', hear);
    // A template subject without the constraint still saves with an empty subject.
    await open();
    await page.evaluate(() => { document.getElementById('subject').required = false; });
    await page.locator('#remote_eform_subject').fill('');
    await page.locator('#remoteSubmitButton').click();
    await page.waitForURL('**/eform/addEForm');
    assert.equal(requests.length, 1);
    assert.equal(requests[0].get('subject'), '');
    await open();
    await page.locator('#lastField').fill('Current unsaved content');
    await page.evaluate(() => {
      window.needToConfirm = true;
      window.print = () => { window.printedValue = document.getElementById('lastField').value; };
      // A template print handler can save. Print Only must never call it.
      window.formPrint = () => document.forms[0].submit();
    });
    const unsavedUrl = page.url();
    await page.locator('#remotePrintOptions summary').click();
    await page.locator('#remotePrintPdfButton').click();
    assert.equal(await page.evaluate(() => window.printedValue), 'Current unsaved content');
    assert.equal(await page.evaluate(() => window.needToConfirm), true);
    assert.equal(page.url(), unsavedUrl);
    assert.equal(requests.length, 0);
    await page.locator('#remotePrintOptions summary').click();
    await page.locator('#remoteSavePdfButton').click();
    await page.waitForURL('**/eform/addEForm');
    assert.equal(requests[0].get('saveAndDownloadEForm'),'true');
    await open();
    await page.setViewportSize({width:320,height:700});
    for (const id of ['remotePrintOptions', 'remoteFaxOptions']) {
      await page.locator('#'+id+' summary').click();
      await page.waitForFunction(id => {
        const rect = document.querySelector('#'+id+' .eform-options').getBoundingClientRect();
        return rect.left >= 0 && rect.right <= document.documentElement.clientWidth
          && rect.top >= 0 && rect.bottom <= window.innerHeight;
      }, id);
      await page.locator('#'+id+' summary').click();
    }
    // Every save path carries the signatures; the template's submit handler runs first.
    for (const path of ['toolbar', 'native', 'form.submit', 'requestSubmit', 'native-onsubmit-writes', 'fields-named-action-method']) {
      await open();
      const png = await addSignaturePads(path === 'native-onsubmit-writes');
      if (path === 'fields-named-action-method') {
        // Clinic fields named "action" and "method" replace form.action/form.method in the DOM.
        await page.evaluate(() => document.forms[0].insertAdjacentHTML('beforeend',
          '<input name="action" value="Follow up"><input name="method" value="Phone">'));
        assert.equal(await page.evaluate(() => typeof document.forms[0].action), 'object');
      }
      if (path === 'toolbar' || path === 'fields-named-action-method') await page.locator('#remoteSubmitButton').click();
      else if (path === 'form.submit') await page.evaluate(() => document.forms[0].submit());
      else if (path === 'requestSubmit') await page.evaluate(() => document.forms[0].requestSubmit());
      else await page.evaluate(() => document.querySelector('input[name=SubmitButton]').click());
      await page.waitForURL('**/eform/addEForm');
      assert.equal(requests.length, 1, `signature ${path}`);
      assertCarriedSignatures(requests[0], png, `signature via ${path}`);
      if (path === 'toolbar') {
        // The image placeholder keeps its own channel (WAF 1030) and its JSON value.
        assert.ok(requests[0].getAll('carlos-image-link').some(value => JSON.parse(value).value === png));
      }
    }
    for (const path of ['toolbar', 'native', 'form.submit', 'requestSubmit']) {
      await open();
      await leaveBoxesAndLists();
      if (path === 'toolbar') await page.locator('#remoteSubmitButton').click();
      else if (path === 'form.submit') await page.evaluate(() => document.forms[0].submit());
      else if (path === 'requestSubmit') await page.evaluate(() => document.forms[0].requestSubmit());
      else await page.evaluate(() => document.querySelector('input[name=SubmitButton]').click());
      await page.waitForURL('**/eform/addEForm');
      assert.equal(requests.length, 1, `boxes ${path}`);
      assertBoxesAndListsReported(requests[0], `boxes via ${path}`);
    }
    await saveWithOldPrototype('old Prototype', OLD_PROTOTYPE);
    await saveWithOldPrototype('old Prototype, older browser', OLD_PROTOTYPE + WITHOUT_ITERATOR_TO_ARRAY);
    // A template's own script-only save button posts jQuery's serialize(), as the Rourke form's Sign &
    // Save does: no formdata event is fired, and the report still goes with it, once.
    await open();
    await page.evaluate(() => {
      const form = document.forms[0];
      form.querySelector('input[name=SubmitButton]').remove();
      form.insertAdjacentHTML('beforeend', '<button type="button" id="SubmitButton">Sign &amp; Save</button>');
      document.getElementById('SubmitButton').addEventListener('click', () => {
        jQuery.post(form.getAttribute('action'), jQuery(form).serialize()).done(() => { window.signed = true; });
      });
      hideElements();
    });
    await leaveBoxesAndLists();
    await page.locator('#SubmitButton').click();
    await page.waitForFunction(() => window.signed === true);
    assert.equal(requests.length, 1, 'boxes serialize()');
    assertBoxesAndListsReported(requests[0], 'boxes via serialize()');
    assert.equal(await page.locator('input[name="carlos-choice-state"]').count(), 0);
    // A submit button that posts elsewhere keeps the raw values: that destination cannot restore
    // references. A template handler that cancels it and calls form.submit() saves normally.
    await open();
    otherRequests = [];
    const elsewherePng = await addSignaturePads();
    await page.evaluate(() => document.forms[0].insertAdjacentHTML('beforeend',
      '<button id="elsewhereButton" type="submit" formaction="/eform/otherRoute">Elsewhere</button>'));
    await leaveBoxesAndLists();
    await page.locator('#elsewhereButton').click();
    await page.waitForURL('**/eform/otherRoute');
    assert.equal(requests.length, 0);
    assert.equal(otherRequests.length, 1);
    assert.equal(otherRequests[0].has('carlos-choice-state'), false, 'formaction elsewhere: no report');
    assert.equal(otherRequests[0].get('SignatureBox'), elsewherePng, 'formaction elsewhere: raw signature');
    assert.equal(otherRequests[0].has('carlos-data-uri'), false);
    await open();
    const takeoverPng = await addSignaturePads();
    await page.evaluate(() => {
      const form = document.forms[0];
      form.insertAdjacentHTML('beforeend', '<button id="elsewhereButton" type="submit" formaction="/eform/otherRoute">Elsewhere</button>');
      form.addEventListener('submit', event => { event.preventDefault(); form.submit(); }, {once: true});
    });
    await page.locator('#elsewhereButton').click();
    await page.waitForURL('**/eform/addEForm');
    assert.equal(requests.length, 1, 'form.submit() from the cancelled click saves');
    assertCarriedSignatures(requests[0], takeoverPng, 'form.submit() inside a cancelled formaction click');
    // Building the request never touches the page: the fields keep their data URIs.
    await open();
    const keptPng = await addSignaturePads();
    assert.match(await page.evaluate(() => new FormData(document.forms[0]).get('SignatureBox')),
      /^carlos-data-uri:[0-9a-f]{32}:0$/);
    assert.equal(await page.locator('#SignatureBox').inputValue(), keptPng);
    assert.equal(await page.locator('input[name="carlos-data-uri"]').count(), 0);
    await open();
    await page.emulateMedia({media:'print'});
    assert.equal(await page.locator('#toolbarWrapper').isVisible(),false);
    // Browsers without the formdata event (Safari before 15, which also lacks
    // SubmitEvent.submitter) keep the fallback enabled; a template newForm submit button must
    // still post only its own value, also from outside the form, while a save without it, a
    // button disabled by onsubmit, and a cancelled then retried save each post newForm=true once.
    await page.emulateMedia({media:'screen'});
    await page.setViewportSize({width:1100,height:800});
    await page.addInitScript(() => {
      delete window.FormDataEvent;
      Object.defineProperty(SubmitEvent.prototype, 'submitter', {configurable: true, get() { return undefined; }});
      // Chromium still dispatches formdata; a browser without the event never delivers it.
      window.addEventListener('formdata', event => event.stopImmediatePropagation(), true);
    });
    const legacyCases = [
      ['toolbar', ['true']],
      ['button', ['False']],
      ['button', ['False'], OLD_PROTOTYPE],
      ['external', ['False']],
      ['onsubmit-disables', ['true']],
      ['cancelled-then-toolbar', ['true']],
      // An image button named newForm posts newForm.x/newForm.y, never newForm: the fallback stays.
      ['image', ['true']],
      // onsubmit disables the button's fieldset: it submits nothing though .disabled stays false.
      ['fieldset-onsubmit-disables', ['true']],
    ];
    for (const [legacyCase, expected, library = ''] of legacyCases) {
      formLibrary = library;
      await open(false, false, true);
      formLibrary = '';
      assert.equal(await page.evaluate(() => typeof window.FormDataEvent), 'undefined');
      assert.equal(await page.evaluate(() => document.getElementById('newForm').disabled), false);
      await page.evaluate((kind) => {
        const form = document.forms[0];
        if (kind === 'external') {
          const button = document.createElement('button');
          button.id = 'externalNewFormButton';
          button.type = 'submit';
          button.name = 'newForm';
          button.value = 'False';
          button.setAttribute('form', 'saveEFormForm');
          form.id = 'saveEFormForm';
          document.body.append(button);
        } else if (kind === 'onsubmit-disables') {
          form.addEventListener('submit', () => { document.getElementById('newFormButton').disabled = true; });
        } else if (kind === 'fieldset-onsubmit-disables') {
          const button = document.getElementById('newFormButton');
          const fieldset = document.createElement('fieldset');
          fieldset.id = 'newFormFieldset';
          button.replaceWith(fieldset);
          fieldset.append(button);
          form.addEventListener('submit', () => { fieldset.disabled = true; });
        } else if (kind === 'image') {
          const image = document.createElement('input');
          image.id = 'imageNewFormButton';
          image.type = 'image';
          image.name = 'newForm';
          image.alt = 'Save as image';
          image.style.cssText = 'display:inline-block;width:40px;height:20px;';
          form.prepend(image);
        } else if (kind === 'cancelled-then-toolbar') {
          form.addEventListener('submit', event => { event.preventDefault(); window.cancelledSubmit = true; }, {once: true});
        }
      }, legacyCase);
      if (legacyCase === 'toolbar') {
        await page.locator('#remoteSubmitButton').click();
      } else if (legacyCase === 'external') {
        await page.locator('#externalNewFormButton').click();
      } else if (legacyCase === 'image') {
        await page.locator('#imageNewFormButton').click();
      } else {
        await page.locator('#newFormButton').click();
      }
      if (legacyCase === 'cancelled-then-toolbar') {
        await page.waitForFunction(() => window.cancelledSubmit === true);
        assert.equal(requests.length, 0);
        await page.waitForFunction(() => document.getElementById('newForm').disabled === false);
        await page.locator('#remoteSubmitButton').click();
      }
      await page.waitForURL('**/eform/addEForm');
      assert.equal(requests.length, 1, legacyCase);
      assert.deepEqual(requests[0].getAll('newForm'), expected, `legacy ${legacyCase}${library && ', old Prototype'}`);
    }
    // Without formdata, a name-only template's form default is supplied by a temporary input: its
    // own value posts alone, and when its script disables the control newForm=true posts, once,
    // through the toolbar's save, a native submit button and a direct form.submit().
    for (const path of ['toolbar', 'native', 'native-onsubmit', 'form.submit', 'fieldset-button']) {
      for (const disable of [false, true]) {
        await open(false, false, 'named');
        if (path === 'fieldset-button') {
          // The name-only control is off, so only a newForm submit button in a fieldset can
          // contribute; when onsubmit disables that fieldset nothing does, and the default applies.
          await page.evaluate((disableFieldset) => {
            const form = document.forms[0];
            document.getElementById('namedNewForm').disabled = true;
            const fieldset = document.createElement('fieldset');
            fieldset.innerHTML = '<button id="fieldsetNewFormButton" type="submit" name="newForm" value="False">Save</button>';
            form.prepend(fieldset);
            if (disableFieldset) {
              form.addEventListener('submit', () => { fieldset.disabled = true; });
            }
          }, disable);
        } else if (disable && path === 'native-onsubmit') {
          // Disabled by the template's own onsubmit, after the click but before serialization.
          await page.evaluate(() => {
            document.forms[0].setAttribute('onsubmit', "document.getElementById('namedNewForm').disabled = true;");
          });
        } else if (disable) {
          await page.evaluate(() => { document.getElementById('namedNewForm').disabled = true; });
        }
        if (path === 'toolbar') await page.locator('#remoteSubmitButton').click();
        else if (path === 'form.submit') await page.evaluate(() => document.forms[0].submit());
        else if (path === 'fieldset-button') await page.locator('#fieldsetNewFormButton').click();
        else await page.evaluate(() => document.querySelector('input[name=SubmitButton]').click());
        await page.waitForURL('**/eform/addEForm');
        assert.equal(requests.length, 1, `legacy named ${path} ${disable}`);
        assert.deepEqual(requests[0].getAll('newForm'), disable ? ['true'] : ['False'],
          `legacy named via ${path}, disabled=${disable}`);
      }
    }
    // Without the formdata event the same request comes from temporary hidden inputs, for the
    // toolbar's save, a native submit (after the template's own handler) and form.submit(); a
    // submission cancelled after them leaves the page exactly as it was on the next task.
    for (const path of ['toolbar', 'native-onsubmit-writes', 'form.submit']) {
      await open();
      assert.equal(await page.evaluate(() => typeof window.FormDataEvent), 'undefined');
      const png = await addSignaturePads(path === 'native-onsubmit-writes');
      if (path === 'toolbar') await page.locator('#remoteSubmitButton').click();
      else if (path === 'form.submit') await page.evaluate(() => document.forms[0].submit());
      else await page.evaluate(() => document.querySelector('input[name=SubmitButton]').click());
      await page.waitForURL('**/eform/addEForm');
      assert.equal(requests.length, 1, `legacy signature ${path}`);
      assertCarriedSignatures(requests[0], png, `legacy signature via ${path}`);
    }
    for (const path of ['toolbar', 'native', 'form.submit']) {
      await open();
      await leaveBoxesAndLists();
      if (path === 'toolbar') await page.locator('#remoteSubmitButton').click();
      else if (path === 'form.submit') await page.evaluate(() => document.forms[0].submit());
      else await page.evaluate(() => document.querySelector('input[name=SubmitButton]').click());
      await page.waitForURL('**/eform/addEForm');
      assert.equal(requests.length, 1, `legacy boxes ${path}`);
      assertBoxesAndListsReported(requests[0], `legacy boxes via ${path}`);
    }
    await saveWithOldPrototype('old Prototype without the formdata event', OLD_PROTOTYPE);
    // A repeated name keeps its value order: the stand-in sits where the signature field was.
    await open();
    const sharedPng = await addSignaturePads();
    await page.evaluate(png => document.forms[0].insertAdjacentHTML('afterbegin', // nosemgrep: javascript.playwright.security.audit.playwright-evaluate-arg-injection.playwright-evaluate-arg-injection -- literal page function; the argument is the PNG this page's own canvas produced
      `<input type="hidden" name="SharedPad" value="${png}"><input name="SharedPad" value="typed second">`), sharedPng);
    await page.locator('#remoteSubmitButton').click();
    await page.waitForURL('**/eform/addEForm');
    assert.equal(requests.length, 1);
    assert.match(requests[0].getAll('SharedPad')[0], /^carlos-data-uri:[0-9a-f]{32}:0$/, 'legacy repeated name: signature first');
    assertCarriedProse(requests[0], requests[0].getAll('SharedPad')[1], 'typed second', 'legacy repeated name: typed value second');
    for (const library of ['', OLD_PROTOTYPE]) {
      formLibrary = library;
      await open();
      formLibrary = '';
      otherRequests = [];
      const legacyElsewherePng = await addSignaturePads();
      await leaveBoxesAndLists();
      await page.evaluate(() => document.forms[0].insertAdjacentHTML('beforeend',
        '<button id="elsewhereButton" type="submit" formaction="/eform/otherRoute">Elsewhere</button>'));
      await page.locator('#elsewhereButton').click();
      await page.waitForURL('**/eform/otherRoute');
      const label = `legacy formaction elsewhere${library && ', old Prototype'}`;
      assert.equal(otherRequests.length, 1, label);
      assert.equal(otherRequests[0].get('SignatureBox'), legacyElsewherePng, `${label}: raw signature`);
      assert.equal(otherRequests[0].has('carlos-choice-state'), false, `${label}: no report`);
      assert.equal(otherRequests[0].has('carlos-data-uri'), false, label);
    }
    await open();
    const cancelledPng = await addSignaturePads();
    await page.evaluate(() => {
      document.forms[0].insertAdjacentHTML('beforeend', '<input type="checkbox" name="unticked">');
      window.addEventListener('submit', event => { event.preventDefault(); window.lateCancel = true; });
      document.querySelector('input[name=SubmitButton]').click();
    });
    await page.waitForFunction(() => window.lateCancel === true);
    await page.waitForFunction(() => document.querySelectorAll('input[name^="carlos-data-uri"], input[name="carlos-choice-state"]').length === 0
      && !document.getElementById('SignatureBox').disabled);
    assert.equal(requests.length, 0);
    assert.equal(await page.locator('#SignatureBox').inputValue(), cancelledPng);
    assert.equal(await page.locator('input[name="SignatureBox"]').count(), 1);
    assert.equal(await page.locator('#StoreSignature1').inputValue(), JSIGNATURE);
    await page.emulateMedia({media:'print'});
    assert.deepEqual(errors,[]);
    console.log('PASS toolbar layout, print CSS, hidden subject, early fax initialization, existing input, directory selection, manual recipient POST, carried signature data URIs and reported boxes and lists');
  } finally {await browser.close(); server.close();}
})().catch(error => { console.error(error); server.close(); process.exitCode=1; });
