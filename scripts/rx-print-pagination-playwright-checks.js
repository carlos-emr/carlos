#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

// Run with node scripts/rx-print-pagination-playwright-checks.js, Playwright Chromium and Poppler's pdftotext.
// Exercise the browser's print engine directly, without a running clinic, a print job or a fax.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { launchBrowser, runCheck } = require('./lib/playwright-harness');
const { pdfPageTexts, requirePoppler } = require('./lib/export-content-helpers');

const web = path.resolve(__dirname, '../src/main/webapp');
const jsp = fs.readFileSync(path.join(web, 'WEB-INF/jsp/rx/Preview2.jsp'), 'utf8');
const styles = jsp.match(/<style media="(?:print|all)">[\s\S]*?<\/style>/g).join('')
  .replace('${carlos:forCssString(pageLabel)}', 'Page')
  .replace('${carlos:forCssString(ofLabel)}', 'of');
const table = jsp.match(/<table id="pwTable"[^>]*>/)[0];
const drugRow = jsp.match(/<tr style="page-break-inside: avoid;">[\s\S]*?<\/tr>/)[0];
const logo = fs.readFileSync(path.join(web, 'rx/img/rx.gif')).toString('base64');
const signature = Buffer.from('<svg xmlns="http://www.w3.org/2000/svg" width="300" height="60">' +
  '<text x="15" y="40" fill="#184478" style="font:italic 30px serif">Sample Signature</text></svg>').toString('base64');

// A square of the same size as the QR image, with a text marker to detect missing or repeated copies.
const qr = Buffer.from('<svg xmlns="http://www.w3.org/2000/svg" width="200" height="200">' +
  '<rect width="200" height="200" fill="none" stroke="black"/><text x="8" y="100">QR placeholder</text></svg>').toString('base64');

// Mirror the visible clinic, patient and signature cells of the preview frame with synthetic values.
function preview(count, reprint, extras = false) {
  const rows = Array.from({ length: count }, (_, i) => drugRow
    .replace(/<% if \(lastDrug[\s\S]*?<% } %>/, extras && i === count - 1
      ? `<img alt="qr_code" width="200" height="200" src="data:image/svg+xml;base64,${qr}">` : '')
    .replace('<%=fullOutLine%>',
      `Test medication ${i + 1} 10 mg<br>Take 1 tab PO daily x 30 days with food and a full glass of water, ` +
      'do not stop without calling the clinic<br>Qty:30 Repeats:3'));
  return `<!DOCTYPE html><html><head>${styles}</head><body topmargin="0" leftmargin="0"><form id="preview2Form"><table><tr><td>
    ${table}
    <thead><tr><th colspan="2"><span style="float:right">June 30, 2026</span>Alex Test<br>Sample Clinic</th></tr></thead>
    <tbody class="rxDetails"><tr><th valign=top width="100px"><button id="halfLetterPrint" style="border:0;background:transparent;padding:0">
      <img src="data:image/gif;base64,${logo}"></button></th>
      <th valign=top height="100px" id="clinicAddress"><b>Dr Sample</b><br><span class="noprint">Sample Clinic<br></span>
        ${extras ? 'Family Health Centre<br>Suite 221, South Building<br>Second floor<br>' : ''}4 Example Street<br>
        Toronto ON M1A 1A1<br>College ID: 12345<br>Tel: 416-555-0100<br>Fax: 416-555-0200<br></th></tr>
      <tr><th colspan=2 valign=top height="75px"><span style="float:left"><span class="noprint">Alex Test<br></span>DOB: 1980-01-01<br>
        1 Example Street<br>Toronto ON M2B 2B2<br>416-555-0300<br>
        ${extras ? 'Band: 321456<br>' : ''}<b>HIN: 1234567890</b><br></span>
        <span class="noprint" style="float:right">June 30, 2026</span></th></tr></tbody>
    <tfoot><tr valign=bottom><td height=25px width=25%>Signature:</td><td height=25px width=75% style="border-bottom:2px solid">
      <img id="signature" style="width:300px;height:60px" src="data:image/svg+xml;base64,${signature}">&nbsp;</td></tr>
      <tr valign=bottom><td height=25px></td><td height=25px>&nbsp; Dr Sample<br>&nbsp;College ID: 12345</td></tr>
      ${reprint ? `<tr valign=bottom><td height=55px colspan="2"><span style="float:right;font-size:10px">Reprint by Test User<br>
        Originally Printed: May 01, 2026<br>Times printed: 2</span></td></tr>` : ''}
    </tfoot><tbody>${rows.slice(0, -1).join('')}</tbody>
    <tbody class="rxExtras">${rows.at(-1)}<tr valign="bottom"><td colspan="2" id="additNotes"></td></tr>
    ${extras ? `<tr><td colspan="2">Clinic footer</td></tr>
      <tr><td colspan="2">Promotional text</td></tr>` : ''}</tbody>
    </table></td><td style="vertical-align:top;padding:5px"><div id="pharmInfo"></div></td></tr></table></form></body></html>`;
}

const papers = { Letter: ['8.5in', '11in'], HalfLetter: ['5.5in', '8.5in'], A5: ['148mm', '210mm'], A6: ['105mm', '148mm'] };
const margin = { top: '10mm', bottom: '10mm', left: '10mm', right: '10mm' };

async function checkHalfLetterShortcut(page) {
  const source = fs.readFileSync(path.join(web, 'WEB-INF/jsp/carlosrx/ViewScript2.jsp'), 'utf8');
  const handler = source.slice(source.indexOf('function printHalfLetter('), source.indexOf('function onPrint2('));
  await page.setContent(`<iframe name="preview"></iframe><input type="checkbox" id="addToNote">
    <select id="printPageSize"><option>PageSize.Letter</option><option>PageSize.HALFLETTER</option></select>
    <button id="printButton">Print</button>`);
  await page.addScriptTag({content: handler});
  const calls = await page.evaluate(() => {
    const events = [];
    Object.assign(window, {
      hasPreview: true, signaturePreviewReady: true, printPending: false,
      signatureUnconfirmed: () => false, notesAreConfirmed: () => true,
      onPrint2: (...args) => events.push(['pdf', args.at(-1)])
    });
    const note = document.getElementById('addToNote');
    const size = document.getElementById('printPageSize');
    size.onchange = () => events.push(['resize', size.value]);
    document.getElementById('printButton').onclick = () => events.push(['print', note.checked]);
    window.printHalfLetter('print', '24');
    note.checked = true;
    window.printHalfLetter('print', '24');
    note.disabled = true;
    window.printHalfLetter('print', '24');
    return events;
  });
  assert.deepEqual(calls, [['pdf', 'PageSize.HALFLETTER'], ['resize', 'PageSize.HALFLETTER'], ['print', true]]);
}

// A pharmacy edit between attempts changes the hidden destination on iframe reload.
// Keep the visible recipient and encounter text bound to the number the clinician saw.
async function checkFaxRecipient(page) {
  const source = fs.readFileSync(path.join(web, 'WEB-INF/jsp/carlosrx/ViewScript2.jsp'), 'utf8');
  const handlers = source.slice(source.indexOf('function setFaxControlsDisabled('), source.indexOf('function restoreFaxPreviewAfterFailure('))
    .replace('<%= bean.getDemographicNo() %>', '11') +
    source.slice(source.indexOf('function sendFax('), source.indexOf('function unloadMess('));
  await page.setContent(`<iframe name="preview" id="preview"></iframe><div id="standaloneTitle"></div>
    <button id="printButton">Print</button><select id="printPageSize"></select>
    <input id="removePharmacy" type="checkbox"><select id="faxNumber"><option>416-555-0101</option></select>
    <button id="faxButton">Fax Sample 416-555-0102</button><p hidden id="faxRecipientChanged"></p>`);
  await page.addScriptTag({ content: handlers });
  await page.evaluate(() => {
    Object.assign(window, {
      initialPharmacy: { id: '17', fax: '416-555-0102', name: 'Sample' }, faxScriptNo: '24',
      hasPreview: true, hasFaxNumber: true, canFaxScript: true, hasFaxSenderAccount: true,
      isReprint: true, isSignatureSaved: false, hasStoredSignature: true, signaturePreviewReady: true, printPending: false,
      faxQueued: false, faxPreviewReloading: false, faxSubmissionUncertain: false, faxSubmissionPending: false,
      signatureUnconfirmed: () => false, confirm: () => true,
      addressSelect() {}, applyPharmacyPreview() {}, reducePreview() {}, printPharmacy() {}, lockFaxNotes() {}, unlockFaxNotes() {},
      refreshImage: () => setFaxControlsDisabled(shouldDisableFaxControls()),
      submissions: 0, onPrint2: () => { window.submissions++; }
    });
    document.getElementById('preview').contentDocument.body.innerHTML = `<form id="preview2Form" data-script-id="24">
      <input name="demographic_no" value="11"><input id="finalFax"><input name="faxPharmacyId" value="17">
      <input name="pharmaName" value="Sample"><input name="pharmaFax" value="416-555-0102"></form>`;
    window.setComment = () => {};
  });
  await page.addScriptTag({ path: path.join(web, 'carlosrx/print/actions.js') });
  const result = await page.evaluate(async () => {
    const frame = document.getElementById('preview');
    const fax = document.getElementById('faxButton');
    const remove = document.getElementById('removePharmacy');
    remove.click();
    const removed = fax.disabled;
    remove.click();
    fax.click();
    const first = window.submissions;
    resetFailedFaxSubmission(null);
    const changed = frame.contentDocument.body.innerHTML.replace('416-555-0102', '416-555-0103');
    const loaded = new Promise(resolve => frame.addEventListener('load', resolve, { once: true }));
    frame.srcdoc = changed;
    await loaded;
    fax.click();
    return { removed, first, retryDisabled: fax.disabled, retry: sendFax(false), total: window.submissions,
      warning: !document.getElementById('faxRecipientChanged').hidden };
  });
  assert.deepEqual(result, { removed: true, first: 1, retryDisabled: true, retry: false, total: 1, warning: true });
}

// CARLOS Rx sets @page from the paper selector even when the printer defaults to Letter.
// Keep pharmacy contact details beside the clinic so a signed sheet always contains a drug.
async function checkCarlosRxPaperFit(page) {
  const source = fs.readFileSync(path.join(web, 'WEB-INF/jsp/carlosrx/Preview2.jsp'), 'utf8');
  const actions = fs.readFileSync(path.join(web, 'carlosrx/print/actions.js'), 'utf8');
  const guard = actions.slice(actions.indexOf('const paperSizes ='), actions.indexOf('function applyPaperSize('));
  const screen = fs.readFileSync(path.join(web, 'carlosrx/print/preview.css')).toString('base64');
  const printStyles = source.match(/<style[^>]*>[\s\S]*?<\/style>/g).join('')
    .replace('${carlos:forCssString(pageLabel)}', 'Page')
    .replace('${carlos:forCssString(ofLabel)}', 'of');
  const details = source.match(/<tbody class="rxDetails">[\s\S]*?<\/tbody>/)[0];
  assert.match(details, /<th colspan="2">[\s\S]*id="pharmInfo"/);
  const pharmacy = '<div id="pharmInfo"><strong>Pharmacy Sample</strong><br>456 Main Street<br>' +
    'Toronto, ON, M1A 2B2<br>Tel: 416-555-3030<br>Fax: 416-555-4040<br>Email: rx@clinic.example</div>';
  for (const reprint of [false, true]) {
    const html = preview(1, reprint, true)
      .replace(styles, printStyles + `<link rel="stylesheet" media="screen" href="data:text/css;base64,${screen}">`)
      .replace('<table><tr><td>\n    ' + table, '<table id="pwTable">')
      .replace(' valign=top width="100px"', '')
      .replace('valign=top height="100px" id="clinicAddress"', 'class="rx-contacts"><div id="clinicAddress"')
      .replace('Fax: 416-555-0200<br></th>', 'Fax: 416-555-0200<br></div></th>')
      .replace(' colspan=2 valign=top height="75px"', ' colspan="2"')
      .replace('</span></th></tr></tbody>', '</span>' + pharmacy + '</th></tr></tbody>')
      .replace(/<td height=25px( width=\d+%)?/g, '<td')
      .replace('height=55px ', '')
      .replace('</table></td><td style="vertical-align:top;padding:5px"><div id="pharmInfo"></div></td></tr></table>', '</table>');
    await page.setContent(html);
    await page.addScriptTag({content: `window.measurePaper = (() => { ${guard} return {paperSizes, fitsPaper}; })();`});
    const note = 'Please arrange for home delivery on weekdays between 9 am and noon, with advance phone confirmation.';
    for (const paper of ['PageSize.A6', 'PageSize.HALFLETTER', 'PageSize.Letter', 'PageSize.A4']) {
      for (const lines of [0, 1, 12, 40]) {
        const fits = await page.evaluate(({paper, lines, note}) => {
          const {css, compactWidthMm} = window.measurePaper.paperSizes[paper];
          document.getElementById('paperSize').textContent = '@page { size: ' + css + '; }';
          document.getElementById('compactPrint').media = compactWidthMm ? 'print' : 'print and (max-height: 230mm)';
          const pharmacy = document.getElementById('pharmInfo');
          pharmacy.querySelector('.note')?.remove();
          if (lines) {
            const delivery = document.createElement('div');
            delivery.className = 'note';
            delivery.textContent = note;
            pharmacy.append(delivery);
          }
          const additional = document.getElementById('additNotes');
          additional.style.whiteSpace = 'pre-wrap';
          additional.textContent = lines > 1 ? 'Follow instructions.\n'.repeat(lines) : '';
          return window.measurePaper.fitsPaper(document, paper);
        }, {paper, lines, note});
        if (!lines) assert.ok(fits, `Standard ${paper} prescription must remain printable`);
        if (lines === 40) assert.ok(!fits, `Oversized ${paper} must stop before printing`);
        const pages = pdfPageTexts(await page.pdf({ preferCSSPageSize: true, margin }));
        if (pages.length > 1) assert.ok(!fits, `${paper} would sign a sheet without medication`);
        if (!fits) continue;
        for (const item of ['Alex Test', 'Pharmacy Sample', 'Test medication 1', 'Sample Signature', 'QR placeholder']) {
          assert.ok(pages[0].includes(item), `${paper} prescription missing ${item}`);
        }
      }
    }
    // Exercise the real button too. A refusal must precede both print and encounter append.
    const oversized = await page.content();
    await page.setContent(`<iframe name="preview" id="preview"></iframe><div id="standaloneTitle"></div>
      <button id="printButton">Print</button><p hidden id="paperOverflow">Check paper size and notes</p>
      <select id="printPageSize"><option>PageSize.A6</option><option>PageSize.Letter</option></select>
      <input type="checkbox" id="addToNote" checked>`);
    await page.frames()[1].setContent(oversized);
    await page.evaluate(() => {
      Object.assign(window, {
        hasPreview: true, signaturePreviewReady: true, printPending: false, calls: [],
        faxSubmissionPending: false, faxPreviewReloading: false, pendingNotesSave: Promise.resolve(),
        updateSignatureAssociationControls() {}, signatureUnconfirmed: () => false,
        notesAreConfirmed: () => true, matchesFaxPreview: () => true,
        addressSelect() {}, setComment() {}, refreshImage() {}, applyPharmacyPreview() {},
        printPaste2Parent() { calls.push('append'); }, printIframe() { calls.push('print'); }
      });
    });
    await page.addScriptTag({content: actions});
    await page.locator('#printButton').click();
    assert.ok(await page.locator('#paperOverflow').isVisible());
    assert.deepEqual(await page.evaluate(() => calls), []);
    await page.selectOption('#printPageSize', 'PageSize.Letter');
    await page.locator('#printButton').click();
    assert.ok(await page.locator('#paperOverflow').isVisible());
    assert.deepEqual(await page.evaluate(() => calls), []);
    await page.frames()[1].evaluate(() => {
      document.getElementById('additNotes').textContent = '';
      document.querySelector('#pharmInfo .note').remove();
    });
    await page.locator('#printButton').click();
    assert.deepEqual(await page.evaluate(() => calls), ['append']);
  }
}

async function run({ throwIfCancelled }) {
  requirePoppler('pdftotext');
  const browser = await launchBrowser({ chromePath: process.env.CHROME_PATH || process.env.CHROMIUM_PATH });
  try {
    const page = await browser.newPage();
    await checkHalfLetterShortcut(page);
    await checkFaxRecipient(page);
    await checkCarlosRxPaperFit(page);
    for (const [paper, [width, height]] of Object.entries(papers)) {
      const cases = [[1, false, margin], [5, false, margin], [10, false, margin], [1, true, margin], [10, true, margin]];
      if (paper === 'A6') {
        cases.push([10, true, { ...margin, left: '16mm', right: '16mm' }], [10, true, {}]);
      }
      for (const [count, extras, margins] of cases) {
        for (const reprint of [false, true]) {
          throwIfCancelled();
          const label = `${paper} (${margins.left || 0} margin, extras=${extras}), ${count} medication(s), ${reprint ? 'reprint' : 'first print'}`;
          await page.setContent(preview(count, reprint, extras));
          const pages = pdfPageTexts(await page.pdf({ width, height, margin: margins }));
          if (extras) {
            const all = pages.join(' ');
            for (const detail of ['Family Health Centre', 'Band: 321456', 'Clinic footer', 'QR placeholder', 'Promotional text']) {
              assert.equal(all.split(detail).length - 1, 1, `${label}, missing or repeated ${detail}`);
            }
          }
          if (count === 1) assert.equal(pages.length, 1, label);
          if (count === 10) assert.ok(pages.length > 1, label);
          const drugs = [];
          pages.forEach((text, i) => {
            const expected = ['Alex Test', 'June 30, 2026', 'Sample Clinic', 'Dr Sample', 'Sample Signature', 'Test medication'];
            if (pages.length > 1) expected.push(`Page ${i + 1} of ${pages.length}`);
            if (reprint) expected.push('Reprint by Test User');
            for (const item of expected) assert.ok(text.includes(item), `${label}, page ${i + 1} missing ${item}`);
            for (const match of text.matchAll(/Test medication (\d+)/g)) drugs.push(Number(match[1]));
          });
          assert.deepEqual(drugs, Array.from({ length: count }, (_, i) => i + 1), label);
        }
      }
      console.log(`PASS ${paper} first prints and reprints with 1, 5 and 10 medications`);
    }
  } finally {
    await browser.close();
  }
}

runCheck({ name: 'rx-print-pagination', run });
