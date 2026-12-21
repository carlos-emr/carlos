#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * An uploaded HTML eDoc in a legacy single-byte encoding must show its own characters in the document viewer.
 *
 * The viewer (ManageDocument method=display) places the stored document in a sandboxed iframe's srcdoc, which is
 * parsed as already-decoded text, so a <meta charset> inside the document cannot help the browser. The server
 * must therefore decode the stored bytes as a browser would: byte order mark, the stored charset, a <meta
 * charset> near the start, then strict UTF-8 with a windows-1252 fallback. Most legacy uploads are stored as a
 * bare text/html, and older exported and scanner-generated HTML is windows-1252 or ISO-8859-1; decoding those
 * bytes as UTF-8 showed U+FFFD for accented letters and for the degree, micro and euro signs.
 *
 * User path: the patient's document report (ViewDocumentReport) > the document's link > the viewer popup.
 *
 * Fixtures: two documents on the harness's owned synthetic patient, both stored as a bare text/html file in
 * DOCUMENT_DIR in windows-1252: one declares <meta charset="iso-8859-1">, one declares nothing. Cleanup removes
 * the files, the document and ctl_document rows and the views' audit rows, and asserts them gone. SKIPs when
 * DOCUMENT_DIR is not writable here.
 */
const fs = require('node:fs');
const path = require('node:path');
const h = require('./lib/playwright-harness');
const { runWorkflow } = require('./lib/workflow-session');

const q = h.sqlString;
// é, °, µ and € (0x80, a windows-1252 code point that ISO-8859-1 leaves to C1 controls, as browsers do).
const LEGACY_TEXT = 'Renée 37°C 5µg €12';
const DOCUMENTS = [
  { suffix: 'meta', head: '<meta charset="iso-8859-1">' },
  { suffix: 'bare', head: '' },
];

/** Encodes text as windows-1252; the fixture uses only ASCII and the four characters above. */
function windows1252(text) {
  const special = { '€': 0x80 };
  return Buffer.from([...text].map(ch => {
    if (special[ch] !== undefined) return special[ch];
    const code = ch.codePointAt(0);
    if (code > 0xff) throw new Error(`No windows-1252 byte for U+${code.toString(16)}`);
    return code;
  }));
}

async function openViewer(s, description) {
  const report = new URL(`${s.config.baseUrl}/documentManager/ViewDocumentReport`);
  report.searchParams.set('function', 'demographic');
  report.searchParams.set('functionid', s.patient);
  const list = await s.context.newPage();
  await h.gotoApp(list, s.config.baseUrl, `/documentManager/ViewDocumentReport?${report.searchParams}`);
  const [popup] = await Promise.all([
    list.waitForEvent('popup', { timeout: 20000 }),
    list.getByRole('link', { name: description, exact: true }).click(),
  ]);
  await popup.waitForURL(url => url.pathname.endsWith('/documentManager/ManageDocument'), { timeout: 20000 });
  await popup.waitForLoadState('domcontentloaded');
  // The viewer page itself is only the sandboxed iframe and a sizing script, so it has no body text of its own and
  // the harness's blank-page rule cannot be applied to it. An error page has no #storedDocument: report it as one.
  const viewer = popup.locator('iframe#storedDocument');
  if (await viewer.count() !== 1) {
    await h.assertNotErrorPage(popup, `${description} viewer`);
    throw new Error(`${description} viewer has no stored-document frame`);
  }
  const frame = await (await viewer.elementHandle()).contentFrame();
  h.assert(frame, `${description} viewer frame has no document`);
  await frame.waitForLoadState('domcontentloaded');
  await h.assertNotErrorPage(frame, `${description} document`);
  await list.close();
  return popup;
}

if (require.main === module) {
  runWorkflow('edoc-legacy-charset', async s => {
    const { sql, patient, provider, marker } = s;
    const store = process.env.DOCUMENT_DIR;
    if (!store || !fs.existsSync(store)) throw new h.SkipCheck('DOCUMENT_DIR (the document store) is not writable here');
    try {
      fs.accessSync(store, fs.constants.W_OK);
    } catch {
      throw new h.SkipCheck('DOCUMENT_DIR (the document store) is not writable here');
    }

    const created = [];
    s.cleanup(() => {
      for (const { documentNo, file } of created) {
        sql.execute(`DELETE FROM log WHERE action='read' AND content='document' AND contentId=${q(documentNo)};
          DELETE FROM ctl_document WHERE module='demographic' AND module_id=${patient} AND document_no=${documentNo};
          DELETE FROM document WHERE document_no=${documentNo}`);
        fs.rmSync(file, { force: true });
        h.assert(!fs.existsSync(file), 'A fixture document file was not removed from the store');
        h.assert(sql.value(`SELECT COUNT(*) FROM document WHERE document_no=${documentNo}`) === '0',
          'A fixture document row was not removed');
      }
    });

    for (const { suffix, head } of DOCUMENTS) {
      const filename = `${marker}-${suffix}.html`;
      const file = path.join(store, filename);
      const description = `${marker} legacy ${suffix}`;
      h.assert(!fs.existsSync(file), `${filename} already exists in the document store`);
      fs.writeFileSync(file, windows1252(
        `<html><head>${head}<title>${description}</title></head><body><p id="legacy-text">${LEGACY_TEXT}</p></body></html>`),
      { mode: 0o644 });
      const documentNo = sql.value(`INSERT INTO document
        (doctype,docClass,docdesc,docfilename,doccreator,source,program_id,updatedatetime,status,contenttype,
         contentdatetime,public1,observationdate,number_of_pages,restrictToProgram)
        VALUES ('others','',${q(description)},${q(filename)},${q(provider)},'',0,NOW(),'A','text/html',
          NOW(),0,CURDATE(),1,0);
        SELECT LAST_INSERT_ID()`);
      h.assert(/^[1-9]\d*$/.test(documentNo), `The ${suffix} document fixture was not created`);
      created.push({ documentNo, file });
      sql.execute(`INSERT INTO ctl_document (module,module_id,document_no,status)
        VALUES ('demographic',${patient},${documentNo},'A')`);

      await s.step(`a windows-1252 upload ${head ? 'declaring ISO-8859-1 in a meta' : 'with no declaration'} shows its own characters`, async () => {
        const popup = await openViewer(s, description);
        const frame = popup.locator('iframe#storedDocument').contentFrame();
        const text = frame.locator('#legacy-text');
        await text.waitFor({ state: 'visible', timeout: 10000 });
        const shown = await text.innerText();
        h.assert(!shown.includes('�'), `The viewer shows replacement characters: ${JSON.stringify(shown)}`);
        h.assert(shown === LEGACY_TEXT, `The viewer shows ${JSON.stringify(shown)}, expected ${JSON.stringify(LEGACY_TEXT)}`);
        await popup.close();
      });
    }
  }, { openMaster: false });
}

module.exports = { LEGACY_TEXT, windows1252 };
