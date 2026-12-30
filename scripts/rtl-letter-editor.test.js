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
const { launchTestChromium } = require('./lib/test-chromium');
const { pageRoute } = require('./lib/page-routes');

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
// Long enough for a busy build machine; a test that passes does not wait for it.
const PATIENCE = 20_000;
const NOTICE = '#rtl-signature-stamp-status';
const escapeHtml = (text) => text.replace(/&/g, '&amp;').replace(/"/g, '&quot;').replace(/</g, '&lt;').replace(/>/g, '&gt;');

// FAKE people only. The signer is a billing provider, so the letter is signed as the user.
const SIGNER = {
  current_user_id: '900001', current_user_ohip_no: '54321', doctor_provider_no: '900002',
  current_user: 'FAKE-Jones, Amy', current_user_fname_lname: 'Amy FAKE-Jones',
  doctor: 'FAKE-Smith, Ben', provider_name_first_init: 'B. FAKE-Smith',
};

let browser;
before(async () => { browser = await launchTestChromium(); });
after(async () => { await browser?.close(); });

/**
 * Opens the letter editor and runs a test against it.
 *
 * @param {object} setup files: pictures the server has; ap: values of the AP lookup; letter: HTML of
 *   a saved letter; templates: letter templates by file name; specialists: answer of the addressee search
 */
async function withEditor(setup, run) {
  const { files = [], ap = {}, letter = '', templates = {}, specialists = () => ({ status: 403 }) } = setup;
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
        const editorSource = setup.withoutImageHelper ? '../eform/displayImage.do?imagefile=editControl2.js' : 'editor.js';
        const initialise = `<script src="${editorSource}"></script>
          <script>cfg_layout = '${setup.headEditor ? '[attach]' : ''}[edit-area]'; cfg_isrc = '../eform/displayImage.do?imagefile=';
            cfg_filesrc = cfg_isrc; insertEditControl();</script>`;
        return html(`<!DOCTYPE html><html><head>${Object.keys(scripts).slice(0, 4)
          .filter((file) => !setup.withoutImageHelper || file !== 'image.js')
          .map((file) => `<script src="${file}"></script>`).join('')}${setup.headEditor ? initialise : ''}</head><body>
          <form name="RichTextLetter" action="/carlos/eform/addEForm?demographic_no=17" method="post">
          <input type="hidden" id="demographicNo" value="17"><input id="subject" name="subject">
          <input id="referral_name" onkeyup="consultantSearch(this.value)"><div id="tempBin"></div>
          <input type="hidden" id="consultantFilter"><textarea id="CopyTo"></textarea>
          <textarea id="Letter" name="Letter" hidden>${escapeHtml(escapeHtml(letter))}</textarea>
          <select id="template"><option value="">Templates</option></select>
          <script>var ImgArray = []; window.maximize = () => {}; window.updateAttached = () => {}; window.setDirtyFlag = () => {};</script>
          ${setup.headEditor ? '<div id="edit-controllers"></div>' : initialise}</form></body></html>`);
      }
      if (setup.withoutImageHelper && url.pathname === '/carlos/eform/displayImage.do'
          && url.searchParams.get('imagefile') === 'editControl2.js') {
        return route.fulfill({ contentType: 'text/javascript', body: fs.readFileSync(web + scripts['editor.js']) });
      }
      if (setup.withoutImageHelper && url.pathname === '/carlos/library/eforms/imageControl.js') {
        if (setup.helperFailure === 'missing') { return route.fulfill({ status: 404 }); }
        if (setup.helperFailure === 'empty') { return route.fulfill({ contentType: 'text/javascript', body: '' }); }
        return route.fulfill({ contentType: 'text/javascript', body: fs.readFileSync(web + scripts['image.js']) });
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
      if (url.pathname === '/carlos/eform/searchLetterAddressee') {
        return route.fulfill({ contentType: 'application/json', ...specialists(url) });
      }
      return route.fulfill({ status: 404, contentType: 'text/html', body: '' });
    });
    await page.goto('http://carlos.invalid/carlos/eform/letter');
    const storedLetter = await page.locator('#Letter').inputValue();
    await page.evaluate(() => Start());
    if (setup.helperFailure) { await page.locator('#rtl-image-helper-status').waitFor({ state: 'visible' }); }
    else { await page.waitForFunction(() => !measurementHistoryStillLoading()); }
    const editor = page.frameLocator('#edit');
    await run({
      page, editor, requests, storedLetter,
      pictures: () => editor.locator('img').evaluateAll((images) => images.map((image) =>
        new URL(image.src).searchParams.get('imagefile'))),
      markers: () => editor.locator('[data-carlos-stamp]').count(),
      press: async (key) => {
        await page.evaluate((name) => {
          window.inserted = false;
          const insert = window.doHtml;
          window.doHtml = (html) => { window.doHtml = insert; insert(html); window.inserted = true; };
          printKey(name);
        }, key);
        await page.waitForFunction(() => window.inserted);
      },
      choose: async (template) => {
        await page.selectOption('#template', template);
        await page.evaluate(() => loadTemplate('template'));
        await page.waitForFunction(() => !measurementHistoryStillLoading());
      },
      /** Waits until the letter shows a picture that has really loaded, not one that may still fail. */
      loaded: (file) => page.waitForFunction((name) => Array.from(document.getElementById('edit').contentDocument.images)
        .some((image) => image.src.endsWith(name) && image.naturalWidth > 0), file, { timeout: PATIENCE }),
    });
    assert.deepEqual(errors, []);
  } finally {
    await page.close();
  }
}

test('an imported head initializer mounts the editor and paperclip inside the letter', async () => {
  await withEditor({ headEditor: true }, async ({ page }) => {
    assert.ok(await page.locator('#edit-controllers #edit').isVisible());
    assert.equal(await page.locator('#edit-controllers [title="Attach"]').count(), 1);
  });
});

test('an imported letter without the image helper restores its saved text and picture', async () => {
  const letter = '<p>FAKE saved letter</p><img src="${oscar_image_path}logo.png">';
  await withEditor({ headEditor: true, withoutImageHelper: true, letter, files: ['logo.png'] },
    async ({ page, editor, requests, loaded }) => {
      assert.equal(requests.filter((path) => path.split('?')[0] === '/carlos/library/eforms/imageControl.js').length, 1);
      assert.equal(await page.locator('#edit-controllers [title="Attach"]').count(), 1);
      assert.equal(await editor.locator('p').textContent(), 'FAKE saved letter');
      await loaded('logo.png');
      assert.equal(await page.evaluate(() => editControlContents('edit')),
        '<p>FAKE saved letter</p><img src="../eform/displayImage.do?imagefile=logo.png">');
    });
});

for (const helperFailure of ['missing', 'empty']) {
  test(`an imported letter cannot overwrite its saved text when the image helper is ${helperFailure}`, async () => {
    const letter = '<p>FAKE original letter</p>';
    await withEditor({ headEditor: true, withoutImageHelper: true, letter, helperFailure },
      async ({ page, requests, storedLetter }) => {
        assert.equal(storedLetter, escapeHtml(letter));
        assert.match(await page.locator('#rtl-image-helper-status').textContent(), /could not be loaded/);
        assert.equal(await page.evaluate(() => measurementHistoryStillLoading()), true);
        await assert.rejects(page.evaluate(() => editControlContents('edit')), /still loading/);
        assert.equal(await page.locator('#Letter').inputValue(), storedLetter);
        assert.equal(requests.some((url) => url.includes('efmformrtl_templates')), false);
      });
  });
}

const CLOSING = { 'closing.rtl': '<p>FAKE letter</p>##_ClosingSalutation##', 'plain.rtl': '<p>FAKE note</p>' };

for (const key of ['stamp', '_ClosingSalutation']) {
  test(`${key}: a letter without any stamp file gets a message instead of a broken picture`, async () => {
    await withEditor({}, async ({ page, press, pictures }) => {
      await press(key);
      await page.waitForSelector(NOTICE, { timeout: PATIENCE });
      assert.match(await page.textContent(NOTICE), /signature stamp picture is missing/);
      assert.deepEqual(await pictures(), []);
      // Again, when the existence check of the first press has already answered.
      await press(key);
      await page.waitForSelector(NOTICE, { timeout: PATIENCE });
      assert.deepEqual(await pictures(), []);
    });
  });

  test(`${key}: the clinic's stamp replaces a missing provider stamp without a message`, async () => {
    await withEditor({ files: ['stamp.png'] }, async ({ page, press, loaded, pictures, markers }) => {
      await press(key);
      await loaded('stamp.png');
      assert.deepEqual(await pictures(), ['stamp.png']);
      assert.equal(await markers(), 0);
      assert.equal(await page.locator(NOTICE).isVisible(), false);
    });
  });
}

test('the provider stamp stays in the letter when its file exists', async () => {
  await withEditor({ files: ['consult_sig_900001.png'] }, async ({ page, press, loaded, pictures, markers }) => {
    await press('stamp');
    await loaded('consult_sig_900001.png');
    assert.deepEqual(await pictures(), ['consult_sig_900001.png']);
    assert.equal(await markers(), 0);
    assert.equal(await page.locator(NOTICE).isVisible(), false);
  });
});

test('a template that writes the closing gets the same message, each time it is chosen', async () => {
  // The second time the closing comes out of the cache, without a new lookup.
  await withEditor({ templates: CLOSING }, async ({ page, editor, choose, pictures, markers }) => {
    for (let time = 0; time < 2; time++) {
      await choose('closing.rtl');
      await page.waitForSelector(NOTICE, { timeout: PATIENCE });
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
  await withEditor({ files: ['stamp.png'], templates: CLOSING }, async ({ page, choose, loaded, pictures, markers }) => {
    await choose('closing.rtl');
    await loaded('stamp.png');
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
    assert.deepEqual(await pictures(), ['consult_sig_900003.png']);
    assert.equal(await markers(), 0);
    assert.equal(await page.locator(NOTICE).isVisible(), false);
    // A new stamp in the same letter does not touch the older one either.
    await press('stamp');
    await page.waitForSelector(NOTICE, { timeout: PATIENCE });
    assert.deepEqual(await pictures(), ['consult_sig_900003.png']);
  });
});

// Hidden script in a letter: each of these would run as soon as the page itself parsed it.
const HOSTILE = '<p>FAKE hostile letter</p><img src="data:,x" onerror="window.ran = true">'
  + '<video><source src="data:,x" onerror="window.ran = true"></video><svg onload="window.ran = true"></svg>'
  + '<script>window.ran = true;</script>';
/** Whether script ran in the clinician's page. Handlers wait for a later task, so this waits for one too. */
const scriptRan = (page) => page.evaluate(() => new Promise((resolve) => {
  const late = new Image();
  late.onerror = () => setTimeout(() => resolve(window.ran === true), 50);
  late.src = 'data:,late';
}));

test('a saved letter is cleaned before anything in it can run', async () => {
  await withEditor({ letter: HOSTILE }, async ({ page, editor }) => {
    assert.equal(await scriptRan(page), false);
    assert.match(await editor.locator('body').innerHTML(), /^<p>FAKE hostile letter<\/p><img src="data:,x">/);
  });
});

test('a letter template is cleaned before anything in it can run in the page', async () => {
  await withEditor({ templates: { 'hostile.rtl': HOSTILE } }, async ({ page, editor, choose }) => {
    await choose('hostile.rtl');
    assert.equal(await scriptRan(page), false);
    assert.match(await editor.locator('body').innerHTML(), /^<p>FAKE hostile letter<\/p><img src="data:,x">/);
  });
});

/** Opens the source view of the letter, replaces the text in it and closes it again. */
const editSource = (page, html) => page.evaluate((source) => {
  // The source view hides the four rows of buttons, which this small form does not have.
  for (const row of ['control1', 'control2', 'control3', 'control4']) {
    document.body.appendChild(document.createElement('div')).id = row;
  }
  viewsource(true);
  document.getElementById('edit').contentDocument.body.textContent = source;
  viewsource(false);
}, html);

test('source text is cleaned before anything in it can run', async () => {
  await withEditor({ letter: '<p>FAKE letter</p>' }, async ({ page, editor }) => {
    await editSource(page, HOSTILE);
    assert.equal(await scriptRan(page), false);
    assert.match(await editor.locator('body').innerHTML(), /^<p>FAKE hostile letter<\/p><img src="data:,x">/);
  });
});

test('a letter that cannot be cleaned is shown as text and does not run', async () => {
  await withEditor({}, async ({ page, editor }) => {
    await page.evaluate((html) => {
      delete window.DOMPurify;
      seteditControlContents('edit', html);
    }, HOSTILE);
    assert.equal(await scriptRan(page), false);
    assert.equal(await editor.locator('body').textContent(), HOSTILE);
  });
});

test('the picture address helpers run nothing, load nothing and change only picture addresses', async () => {
  await withEditor({}, async ({ page, requests }) => {
    const before = requests.length;
    const rest = ' <!-- kept --><style>p { color: red; }</style>FAKE &amp; text' + HOSTILE;
    const pictures = '<img src="${oscar_image_path}logo.png"><img src="$%7Boscar_image_path%7Dlogo.png"><img src="other.png">';
    const shown = '<img src="/shown/logo.png" template="${oscar_image_path}logo.png">'
      + '<img src="/shown/logo.png" template="$%7Boscar_image_path%7Dlogo.png"><img src="other.png">';
    const [converted, restored] = await page.evaluate(([stored, inEditor]) => [
      jQuery().convertImagePaths(stored, '/shown/'), jQuery().restoreImagePaths(inEditor)], [rest + pictures, rest + shown]);
    assert.equal(converted, rest + shown);
    assert.equal(restored, rest + pictures);
    assert.equal(await scriptRan(page), false);
    assert.deepEqual(requests.slice(before), []);
  });
});

test('a picture that names the clinic image path is shown, and is saved with its address', async () => {
  // Saved letters hold the relative address, which works under every address CARLOS is installed at.
  const named = '<p>FAKE letter</p><img src="${oscar_image_path}logo.png">';
  await withEditor({ templates: { 'logo.rtl': named }, files: ['logo.png'] }, async ({ page, choose, pictures, loaded }) => {
    const shown = async () => {
      await loaded('logo.png');
      assert.deepEqual(await pictures(), ['logo.png']);
      assert.equal(await page.evaluate(() => editControlContents('edit')),
        '<p>FAKE letter</p><img src="../eform/displayImage.do?imagefile=logo.png">');
    };
    await choose('logo.rtl');
    await shown();
    await editSource(page, named);
    await shown();
  });
});

/** The line under the signature: what the closing says about who signed. */
async function signedAs(ap) {
  let line;
  await withEditor({ ap, files: ['stamp.png', 'consult_sig_900001.png', 'consult_sig_900002.png'] },
    async ({ press, editor }) => {
      await press('_ClosingSalutation');
      line = (await editor.locator('body').textContent()).replace('Yours Sincerely', '').trim();
    });
  return line;
}

test('the closing gives the signer the credential recorded for the signer', async () => {
  const physician = { current_user_credentials: 'MD', doctor_credentials: 'NP' };
  assert.equal(await signedAs(physician), 'Amy FAKE-Jones, MD');
  const nursePractitioner = { current_user_credentials: 'NP', doctor_credentials: 'MD' };
  assert.equal(await signedAs(nursePractitioner), 'Amy FAKE-Jones, NP');
});

test('a letter written for the main provider carries that provider\'s credential, not the writer\'s', async () => {
  // No billing number: the letter is signed with the main provider's name and stamp.
  const writer = { current_user_ohip_no: '', current_user_credentials: 'RN' };
  assert.equal(await signedAs({ ...writer, doctor_credentials: 'RM' }), 'B. FAKE-Smith, RM');
  assert.equal(await signedAs({ ...writer, doctor_credentials: '' }), 'B. FAKE-Smith');
});

test('the missed appointment letter gives the main provider the credential recorded for that provider', async () => {
  const letter = fs.readFileSync(path.join(__dirname,
    '../release/Document/carlos/eform/images/MissedAppointment.rtl'), 'utf8');
  const templates = { 'missed.rtl': letter.slice(letter.indexOf('##label##'), letter.indexOf('</body>')) };
  const patient = { label: 'FAKE label', today: '2026-12-24', first_last_name: 'FAKE Patient', clinic_name: 'FAKE Clinic' };
  const signatures = [];
  for (const credential of ['NP', 'MD', '']) {
    await withEditor({ templates, ap: { ...patient, doctor_credentials: credential, current_user_credentials: 'RN' } },
      async ({ page, editor, choose }) => {
        // The editor asks the clinician for every field that has no value; this letter must not ask.
        page.on('dialog', (dialog) => { signatures.push(dialog.message()); return dialog.dismiss(); });
        await choose('missed.rtl');
        signatures.push((await editor.locator('body').textContent()).split('Yours Sincerely')[1].trim());
      });
  }
  assert.deepEqual(signatures, ['B. FAKE-Smith, NP', 'B. FAKE-Smith, MD', 'B. FAKE-Smith']);
});

test('the closing gives no credential when none is recorded', async () => {
  assert.equal(await signedAs({}), 'Amy FAKE-Jones');
});

test('the addressee search finds a consultant and fills in name and address', async () => {
  const asked = [];
  const specialists = (url) => {
    asked.push(url.searchParams.get('keyword'));
    return { body: JSON.stringify([
      { id: 9001, firstName: 'Carla', lastName: 'FAKE-Heart', streetAddress: '1 FAKE Street\nToronto', fax: '416-555-0199' },
      { id: 9002, firstName: '', lastName: 'FAKE-<b>Clinic</b>', streetAddress: '', fax: '' },
    ]) };
  };
  await withEditor({ specialists }, async ({ page }) => {
    await page.fill('#referral_name', 'FAKE-');
    await page.press('#referral_name', 'H');
    await page.waitForSelector('#tempBin li');
    assert.deepEqual(asked, ['FAKE-H']);
    assert.deepEqual(await page.locator('#tempBin li').allTextContents(), ['FAKE-Heart, Carla', 'FAKE-<b>Clinic</b>']);

    await page.click('#tempBin li:nth-child(2)');
    assert.equal(await page.inputValue('#referral_name'), 'FAKE-<b>Clinic</b>');
    assert.equal(await page.inputValue('#CopyTo'), 'FAKE-<b>Clinic</b>');

    await page.evaluate(() => document.querySelector('#tempBin').style.removeProperty('display'));
    await page.press('#referral_name', 'End');
    await page.waitForFunction(() => document.querySelector('#tempBin li'));
    await page.click('#tempBin li:nth-child(1)');
    assert.equal(await page.inputValue('#referral_name'), 'FAKE-Heart, Carla');
    assert.equal(await page.inputValue('#consultantFilter'), '9001');
    assert.equal(await page.inputValue('#CopyTo'), 'Carla FAKE-Heart\n1 FAKE Street\nToronto\nFax: 416-555-0199');
  });
});

test('the addressee search says so when the user may not search for consultants', async () => {
  await withEditor({ specialists: () => ({ status: 403, body: '' }) }, async ({ page }) => {
    await page.fill('#referral_name', 'FAKE');
    await page.press('#referral_name', 'End');
    await page.waitForFunction(() => /do not have access/.test(document.querySelector('#tempBin').textContent));
  });
});

test('the addressee search asks for a route that exists', () => {
  assert.match(pageRoute('/eform/searchLetterAddressee').controller, /\.LetterAddresseeSearchController$/);
});
