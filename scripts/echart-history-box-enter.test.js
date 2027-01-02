/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

/*
 * Enter in a one-line field of the chart's history box saves the item. The browser presses the first submit
 * control of the form for it, so the order of the pictures in the page decides what Enter does.
 * Runs the production page and scripts in a browser against a stand-in server.
 */
const {after, before, test} = require('node:test');
const assert = require('node:assert/strict');
const { launchTestChromium } = require('./lib/test-chromium');
const {openChart, chartNotesPanel, firstNotes} = require('./lib/echart-notes-page');
const {noteAddress} = require('./lib/chart-note-addresses');

const ITEM = 'FAKE hypertension';
let browser;
before(async () => { browser = await launchTestChromium(); });
after(async () => { await browser?.close(); });

async function historyBox({refuseFirstSave = false} = {}) {
  let refusals = refuseFirstSave ? 1 : 0;
  const opened = await openChart(browser, {
    notes: () => ({body: firstNotes()}),
    entry: (params, query, path) => {
      if (path === noteAddress('boxNoteSave')) return refusals-- > 0 ? {status: 500, body: ''} : {body: ''};
      return {body: params.get('ajaxview') ? chartNotesPanel() : ''};
    },
  });
  const {page} = opened;
  await page.locator('#caseNote_note0').waitFor();
  await page.evaluate(({address, text}) => {
    // What opening an item leaves behind (showEdit()).
    document.getElementById('frmIssueNotes').action = `${address}?noteId=0`;
    document.getElementById('containerDiv').value = 'encMainDiv';
    document.getElementById('noteEditTxt').value = text;
    document.getElementById('showEditNote').style.display = 'block';
  }, {address: noteAddress('boxNoteSave'), text: ITEM});
  opened.box = page.locator('#showEditNote');
  opened.picture = name => opened.box.getByRole('button', {name, exact: true});
  opened.saves = () => opened.requests.filter(request => request.path === noteAddress('boxNoteSave'));
  opened.note = () => page.locator('#caseNote_note0').inputValue();
  return opened;
}

test('Enter in a one-line field saves the item and leaves the encounter note alone', async () => {
  for (const field of ['startdate', 'resolutiondate', 'procedure', 'ageatonset', 'relationship']) {
    const {page, box, saves, note, errors} = await historyBox();
    const before = await note();
    await page.locator(`#${field}`).fill('2020-01-02');
    await page.locator(`#${field}`).press('Enter');

    await page.waitForTimeout(200);
    assert.equal(await note(), before, `Enter in ${field} must not write into the encounter note`);
    assert.equal(saves().length, 1, `Enter in ${field} saves once`);
    assert.equal(saves()[0].params.get('archived'), 'false', `Enter in ${field} must not archive the item`);
    assert.equal(saves()[0].params.get('value'), ITEM);
    assert.equal(saves()[0].params.get(field), '2020-01-02');
    assert.equal(await box.isVisible(), false);
    assert.deepEqual(errors, []);
    await page.close();
  }
});

test('Enter after an archive that failed saves the item instead of archiving it', async () => {
  const {page, box, picture, saves} = await historyBox({refuseFirstSave: true});
  await Promise.all([page.waitForEvent('dialog'), picture('Archive').click()]);
  await box.waitFor({state: 'visible'});
  assert.equal(saves()[0].params.get('archived'), 'true');

  await page.locator('#startdate').press('Enter');
  await box.waitFor({state: 'hidden'});
  assert.equal(saves()[1].params.get('archived'), 'false');
  await page.close();
});

test('Enter in the issue search saves nothing: the search is not finished', async () => {
  const {page, box, saves, note} = await historyBox();
  const before = await note();
  await page.locator('#issueAutocompleteCPP').fill('FA');
  await page.locator('#issueAutocompleteCPP').press('Enter');
  await page.waitForTimeout(200);
  assert.equal(saves().length, 0);
  assert.equal(await note(), before);
  assert.equal(await box.isVisible(), true);
  await page.close();
});

test('each picture still does what it shows, in the usual order', async () => {
  const {page, box, picture, saves, note} = await historyBox();
  const left = [];
  for (const name of ['Copy to Current Note', 'Archive', 'Sign & Save', 'Exit']) left.push((await picture(name).boundingBox()).x);
  assert.deepEqual(left, left.toSorted((a, b) => a - b), 'Copy, Archive, Save and Exit from left to right');

  await picture('Copy to Current Note').click();
  assert.match(await note(), new RegExp(ITEM));
  assert.equal(await box.isVisible(), true);
  await picture('Exit').click();
  assert.equal(await box.isVisible(), false);
  assert.equal(saves().length, 0, 'Copy and Exit save nothing');
  await page.close();
});
