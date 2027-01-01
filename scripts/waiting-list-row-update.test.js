/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
'use strict';
// Presses the waiting-list page's row Update buttons in a browser and reads the request each one sends. The rows
// and the script are taken from DisplayWaitingList.jsp itself, with the page's expressions filled in.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { after, before, test } = require('node:test');
const { launchTestChromium } = require('./lib/test-chromium');

const jsp = fs.readFileSync(path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/waitinglist/DisplayWaitingList.jsp'), 'utf8')
  .replace(/<%--[\s\S]*?--%>/g, '');
const carlosPageJs = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/carlosPage.js'), 'utf8');
const waitingListJs = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/waitinglist/displayWaitingList.js'), 'utf8');
const LIMIT = 255;

function part(pattern) {
  const found = pattern.exec(jsp);
  assert.ok(found, `DisplayWaitingList.jsp no longer matches ${pattern}`);
  return found[0];
}

/** Fills in the JSP expressions: the ones the test names, and nothing for the others. */
function fill(source, values = {}) {
  return source
    .replace(/<c:if test="\$\{noteRefusedHere\}">([\s\S]*?)<\/c:if>/g, (_, body) => (values.refused ? body : ''))
    .replace(/<c:if test="\$\{noteRefusedHere and page\.refused\.dateRefused\}">[\s\S]*?<\/c:if>/g, '')
    .replace(/<fmt:message key=(["'])(.*?)\1\/>/g, (_, quote, key) => key)
    .replaceAll('${pageContext.request.contextPath}', '/carlos')
    .replaceAll('${ctr.index}', String(values.index))
    .replace(/\$\{carlos:forHtmlAttribute\((\w+)Message\)\}/g, (_, name) => `${name}: {0}`)
    .replace(/\$\{carlos:forHtmlAttribute\(page\.noteMaxLength\)\}/g, String(LIMIT))
    .replace(/\$\{fn:length\(page\.rows\)\}/g, String(TWO_ROWS.length))
    .replace(/\$\{carlos:forHtmlAttribute\(([^)]*)\)\}/g, (_, expression) => {
      if (/waitingListBean\.patient\b/.test(expression)) return values.patient ?? '';
      if (/waitingListBean\.since\b/.test(expression)) return values.date ?? '';
      return expression === 'page.listId' ? '7' : '';
    })
    .replace(/\$\{([^}]*)\}/g, (_, expression) => {
      if (/waitingListBean\.note\b/.test(expression)) return values.note;
      if (/waitingListBean\.since\b/.test(expression)) return values.date;
      if (/waitingListBean\.patient\b/.test(expression)) return values.patient;
      return expression === 'page.listId' ? '7' : '';
    });
}

const row = [
  /<input type="hidden" name="waitingListBean\[[^\n]*\/>/,
  /<input type="button"[\s\S]*?name="update_[\s\S]*?\/>/,
  /<textarea cols="45"[\s\S]*?<\/textarea>/,
  /<input type="text" name="waitingListBean\[[^\n]*\/>/,
].map(part);
const selectors = part(/<input type="hidden" name="demographicNumSelected"[\s\S]*?<input type="hidden" name="waitingListId"[^\n]*\/>/);
const formTag = part(/<form action="[^\n]*\/waitinglist\/WaitingListEntryUpdate" method="post"[\s\S]*?>/);

const page = (rows) => `<!DOCTYPE html><html><body>${fill(formTag)}
  ${fill(selectors)}${rows.map((values, index) => `<p>${row.map((source) => fill(source, { ...values, index })).join('')}</p>`).join('')}
  </form><script>${carlosPageJs}</script><script>${waitingListJs}</script></body></html>`;

const TWO_ROWS = [
  { patient: '101', note: 'FAKE note one', date: '2026-01-01' },
  { patient: '102', note: 'FAKE note two', date: '2026-02-02' },
];

let browser;
before(async () => { browser = await launchTestChromium(); });
after(async () => { await browser?.close(); });

/** Opens the rows, runs the steps, and returns the posted updates and the questions the page asked. */
async function withRows(rows, steps, answer = true) {
  const context = await browser.newContext();
  const posts = [];
  const questions = [];
  try {
    await context.route('**/*', (route) => {
      const request = route.request();
      if (request.method() === 'POST') posts.push(new URLSearchParams(request.postData()));
      return route.fulfill({ contentType: 'text/html', body: request.method() === 'POST' ? 'saved' : page(rows) });
    });
    const tab = await context.newPage();
    tab.on('dialog', (dialog) => { questions.push(dialog.message()); return answer ? dialog.accept() : dialog.dismiss(); });
    await tab.goto('http://carlos.invalid/list');
    await steps({
      note: (index) => tab.locator(`#waitingListNote_${index}`),
      date: (index) => tab.locator(`#waitingListOnListSince_${index}`),
      update: async (index, sent = true) => {
        const saved = sent ? tab.waitForResponse((response) => response.request().method() === 'POST') : null;
        await tab.locator(`input[name="update_${index}"]`).click();
        await saved;
      },
    });
    return { posts, questions };
  } finally {
    await context.close();
  }
}

/** The values the server reads for the row an update names, or null when it names none. */
function savedRow(post) {
  const names = ['demographicNumSelected', 'wlNoteSelected', 'onListSinceSelected'].map((name) => post.get(name));
  if (names.every((name) => name === '')) return null;
  return names.map((name) => post.get(name));
}

test('saves the row whose button is pressed, whichever box was left last', async () => {
  const { posts, questions } = await withRows(TWO_ROWS, async ({ note, date, update }) => {
    await note(0).fill('FAKE new note');
    await date(1).focus();
    await update(0);
  });
  assert.deepEqual(savedRow(posts[0]), ['101', 'FAKE new note', '2026-01-01']);
  assert.deepEqual(questions, []);
});

test('saves a changed date on its own', async () => {
  const { posts } = await withRows(TWO_ROWS, async ({ date, note, update }) => {
    await date(1).fill('2026-03-03');
    await note(0).focus();
    await update(1);
  });
  assert.deepEqual(savedRow(posts[0]), ['102', 'FAKE note two', '2026-03-03']);
});

test('only puts the list in order when the pressed row has no change', async () => {
  // Naming the row would add an entry to its history on every press.
  const { posts } = await withRows(TWO_ROWS, async ({ note, update }) => {
    await note(1).focus();
    await update(0);
  });
  assert.equal(savedRow(posts[0]), null);
});

test('asks before the unsaved change of another row is lost', async () => {
  const edits = async ({ note, update }, sent) => {
    await note(0).fill('FAKE new note one');
    await note(1).fill('FAKE new note two');
    await update(0, sent);
  };
  const kept = await withRows(TWO_ROWS, (list) => edits(list, false), false);
  assert.equal(kept.questions.length, 1);
  assert.equal(kept.posts.length, 0);
  const continued = await withRows(TWO_ROWS, (list) => edits(list, true));
  assert.equal(continued.questions.length, 1);
  assert.deepEqual(savedRow(continued.posts[0]), ['101', 'FAKE new note one', '2026-01-01']);
});

test('sends a refused note again, and counts it as an unsaved change', async () => {
  // The page shows the refused note as the row's own value, so nothing differs from what was rendered.
  const refused = [{ ...TWO_ROWS[0], refused: true }, TWO_ROWS[1]];
  const again = await withRows(refused, ({ update }) => update(0));
  assert.deepEqual(savedRow(again.posts[0]), ['101', 'FAKE note one', '2026-01-01']);
  const other = await withRows(refused, ({ update }) => update(1, false), false);
  assert.equal(other.questions.length, 1);
  assert.equal(other.posts.length, 0);
});

test('stops a note over the limit in the row being saved only', async () => {
  const long = 'N'.repeat(LIMIT + 1);
  const stopped = await withRows(TWO_ROWS, async ({ note, date, update }) => {
    await note(0).fill(long);
    await date(1).focus();
    await update(0, false);
    assert.equal(await note(0).evaluate((box) => box.validationMessage), `waitingListNoteLimit: ${LIMIT}`);
  });
  assert.equal(stopped.posts.length, 0);
  const other = await withRows(TWO_ROWS, async ({ note, update }) => {
    await note(1).fill('FAKE new note two');
    await note(0).fill(long);
    await update(1);
  });
  assert.deepEqual(savedRow(other.posts[0]), ['102', 'FAKE new note two', '2026-02-02']);
});
