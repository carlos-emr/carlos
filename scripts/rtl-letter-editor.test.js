/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
'use strict';
// The Rich Text Letter editor in a real browser, without a server: the shipped editor, AP cache,
// image and sanitizer scripts run on a small letter form, and the routes below answer for CARLOS.
// The missing-picture cases need a browser, because only a real failed image load shows what the
// clinician is left with.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { after, before, test } = require('node:test');
const { chromium } = require('playwright');

const web = path.join(__dirname, '../src/main/webapp');
const scripts = {
  'jquery.js': '/library/jquery/jquery-3.7.1.min.js',
  'purify.js': '/library/dompurify/purify.min.js',
  'cache.js': '/library/eforms/APCache.js',
  'image.js': '/library/eforms/imageControl.js',
  'editor.js': '/WEB-INF/eform-assets/editControl2.js',
};
const PNG = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk'
  + '+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==', 'base64');
const NOTICE = '#rtl-signature-stamp-status';
const escapeHtml = (text) => text.replace(/&/g, '&amp;').replace(/"/g, '&quot;').replace(/</g, '&lt;').replace(/>/g, '&gt;');

// FAKE people only. The signer is a billing provider, so the letter is signed as the user.
const SIGNER = {
  current_user_id: '900001', current_user_ohip_no: '54321', doctor_provider_no: '900002',
  current_user: 'FAKE-Jones, Amy', current_user_fname_lname: 'Amy FAKE-Jones',
  doctor: 'FAKE-Smith, Ben', provider_name_first_init: 'B. FAKE-Smith',
};

let browser;
before(async () => { browser = await chromium.launch(); });
after(async () => { await browser?.close(); });

/**
 * Opens the letter editor and runs a test against it.
 *
 * @param {object} setup files: pictures the server has; ap: values of the AP lookup; letter: HTML of
 *   a saved letter; templates: letter templates by file name; specialists: answer of the addressee search
 */
async function withEditor(setup, run) {
  const { files = [], ap = {}, letter = '', templates = {}, specialists = () => ({ status: 404 }) } = setup;
  const values = { ...SIGNER, ...ap };
  const page = await browser.newPage();
  const errors = [];
  const requests = [];
  page.on('pageerror', (error) => errors.push(error.message));
  const options = ['blank.rtl', ...Object.keys(templates)]
    .map((name) => `<option value="${name}">${name}</option>`).join('');
  try {
    await page.route('**/*', async (route) => {
      const url = new URL(route.request().url());
      const name = url.pathname.split('/').pop();
      const html = (body) => route.fulfill({ contentType: 'text/html', body });
      requests.push(url.pathname + url.search);
      if (name === 'letter') {
        return html(`<!DOCTYPE html><html><head>${Object.keys(scripts).slice(0, 4)
          .map((file) => `<script src="${file}"></script>`).join('')}</head><body>
          <form name="RichTextLetter" action="/carlos/eform/addEForm?demographic_no=17" method="post">
          <input type="hidden" id="demographicNo" value="17"><input id="subject" name="subject">
          <input id="AddRecipient" onkeyup="consultantSearch(this.value)"><div id="tempBin"></div>
          <input id="referral_name"><textarea id="CopyTo"></textarea>
          <textarea id="Letter" name="Letter" hidden>${escapeHtml(escapeHtml(letter))}</textarea>
          <select id="template"><option value="">Templates</option></select>
          <script>var ImgArray = []; window.maximize = () => {}; window.updateAttached = () => {}; window.setDirtyFlag = () => {};</script>
          <script src="editor.js"></script>
          <script>cfg_layout = '[edit-area]'; cfg_isrc = '../eform/displayImage.do?imagefile=';
            cfg_filesrc = cfg_isrc; insertEditControl();</script></form></body></html>`);
      }
      if (scripts[name]) {
        return route.fulfill({ contentType: 'text/javascript', body: fs.readFileSync(web + scripts[name]) });
      }
      if (name === 'efmformrtl_templates') { return html(`<option value="">Templates</option>${options}`); }
      if (name === 'efmformapconfig_lookup') {
        const answer = [['oscarAPCacheLookupType', url.searchParams.get('oscarAPCacheLookupType')]]
          .concat(url.searchParams.getAll('key').map((key) => [key, values[key] || '']));
        return html(answer.map(([key, value]) =>
          `<input type="hidden" name="${key}" value="${escapeHtml(value)}">`).join(''));
      }
      if (name === 'displayImage.do') {
        const file = url.searchParams.get('imagefile');
        if (file.endsWith('.rtl')) { return html(`<!DOCTYPE html><html><body>${templates[file] || ''}</body></html>`); }
        // Lets a test hold back the answer to every picture request.
        await setup.pictureAnswer;
        return files.includes(file) ? route.fulfill({ contentType: 'image/png', body: PNG })
          : route.fulfill({ status: 404, contentType: 'text/html', body: '' });
      }
      if (/searchProfessionalSpecialist|searchLetterAddressee/.test(name)) {
        return route.fulfill({ contentType: 'application/json', ...specialists(url) });
      }
      return route.fulfill({ status: 404, contentType: 'text/html', body: '' });
    });
    await page.goto('http://carlos.invalid/carlos/eform/letter');
    await page.evaluate(() => Start());
    await page.waitForFunction(() => !measurementHistoryStillLoading());
    const editor = page.frameLocator('#edit');
    await run({
      page, editor, requests,
      pictures: () => editor.locator('img').evaluateAll((images) => images.map((image) =>
        new URL(image.src).searchParams.get('imagefile'))),
      markers: () => editor.locator('[data-carlos-stamp]').count(),
      press: async (key) => {
        const before = requests.length;
        await page.evaluate((name) => printKey(name), key);
        await page.waitForLoadState('networkidle');
        return requests.slice(before);
      },
      choose: async (template) => {
        await page.selectOption('#template', template);
        await page.evaluate(() => loadTemplate('template'));
        await page.waitForFunction(() => !measurementHistoryStillLoading());
        await page.waitForLoadState('networkidle');
      },
    });
    assert.deepEqual(errors, []);
  } finally {
    await page.close();
  }
}

const CLOSING = { 'closing.rtl': '<p>FAKE letter</p>##_ClosingSalutation##', 'plain.rtl': '<p>FAKE note</p>' };

for (const key of ['stamp', '_ClosingSalutation']) {
  test(`${key}: a letter without any stamp file gets a message instead of a broken picture`, async () => {
    await withEditor({}, async ({ page, press, pictures }) => {
      await press(key);
      await page.waitForSelector(NOTICE, { timeout: 5000 });
      assert.match(await page.textContent(NOTICE), /signature stamp picture is missing/);
      assert.deepEqual(await pictures(), []);
      // The second press is answered from the cache, without a new lookup.
      await press(key);
      await page.waitForFunction(() => !document.getElementById('edit').contentDocument.querySelector('img'));
      assert.equal(await page.isVisible(NOTICE), true);
    });
  });

  test(`${key}: the clinic's stamp replaces a missing provider stamp without a message`, async () => {
    await withEditor({ files: ['stamp.png'] }, async ({ page, press, pictures, markers }) => {
      await press(key);
      assert.deepEqual(await pictures(), ['stamp.png']);
      assert.equal(await markers(), 0);
      assert.equal(await page.locator(NOTICE).isVisible(), false);
    });
  });
}

test('the provider stamp stays in the letter when its file exists', async () => {
  await withEditor({ files: ['consult_sig_900001.png'] }, async ({ page, press, pictures, markers }) => {
    await press('stamp');
    assert.deepEqual(await pictures(), ['consult_sig_900001.png']);
    assert.equal(await markers(), 0);
    assert.equal(await page.locator(NOTICE).isVisible(), false);
  });
});

test('a template that writes the closing gets the same message, each time it is chosen', async () => {
  await withEditor({ templates: CLOSING }, async ({ page, editor, choose, pictures, markers }) => {
    for (let time = 0; time < 2; time++) {
      await choose('closing.rtl');
      await page.waitForSelector(NOTICE, { timeout: 5000 });
      assert.match(await editor.locator('body').textContent(), /FAKE letter\s*Yours Sincerely/);
      assert.deepEqual(await pictures(), []);
      assert.equal(await markers(), 0);
    }
    // The message is about the letter on the screen, so another template takes it away.
    await choose('plain.rtl');
    assert.equal(await page.isVisible(NOTICE), false);
  });
});

test('a template that writes the closing gets the clinic stamp when only that exists', async () => {
  await withEditor({ files: ['stamp.png'], templates: CLOSING }, async ({ page, choose, pictures, markers }) => {
    await choose('closing.rtl');
    await page.waitForFunction(() => {
      const image = document.getElementById('edit').contentDocument.querySelector('img');
      return image && image.naturalWidth > 0;
    }, null, { timeout: 5000 });
    assert.deepEqual(await pictures(), ['stamp.png']);
    assert.equal(await markers(), 0);
    assert.equal(await page.locator(NOTICE).isVisible(), false);
  });
});

test('a closing that was taken out again before the server answered gets no message', async () => {
  // The message would speak of a stamp that this letter does not have.
  let answer;
  const pictureAnswer = new Promise((resolve) => { answer = resolve; });
  await withEditor({ pictureAnswer }, async ({ page, press, pictures }) => {
    await press('_ClosingSalutation');
    await page.evaluate(() => {
      const letter = document.getElementById('edit').contentDocument;
      window.failures = 0;
      window.removed = letter.querySelector('img');
      window.removed.addEventListener('error', () => { window.failures++; });
      letter.body.replaceChildren('FAKE letter');
    });
    answer();
    // Not complete between two attempts, when a first missing picture was replaced by another one.
    await page.waitForFunction(() => window.failures > 0 && window.removed.complete);
    assert.deepEqual(await pictures(), []);
    assert.equal(await page.locator(NOTICE).isVisible(), false);
  });
});

test('a saved letter keeps its stamp as it was saved, also when the file is gone', async () => {
  // Removing it would change the letter that a clinician signed, only because it was opened.
  const letter = '<p>FAKE saved letter</p><img src="../eform/displayImage.do?imagefile=consult_sig_900003.png"'
    + ' data-carlos-stamp="1" width="200" height="100">';
  await withEditor({ letter }, async ({ page, press, pictures, markers }) => {
    await page.waitForLoadState('networkidle');
    assert.deepEqual(await pictures(), ['consult_sig_900003.png']);
    assert.equal(await markers(), 0);
    assert.equal(await page.locator(NOTICE).isVisible(), false);
    // A new stamp in the same letter does not touch the older one either.
    await press('stamp');
    await page.waitForSelector(NOTICE, { timeout: 5000 });
    assert.deepEqual(await pictures(), ['consult_sig_900003.png']);
  });
});
