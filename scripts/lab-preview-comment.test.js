/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
// Comment and Acknowledge in the preview of the classic inbox. The comment box opens with the stored
// comment, because the text typed replaces it, and the preview shows the new one. The handlers are
// read from labDisplayAjax.jsp itself and run against stubbed browser objects.
// LabViewerAndPreviewJspIntegrationTest checks the element ids that the page renders.
const {test} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');

const SIGNED_IN = '999998';
const jsp = fs.readFileSync('src/main/webapp/WEB-INF/jsp/lab/CA/ALL/labDisplayAjax.jsp', 'utf8');
function slice(from, to) {
  const start = jsp.indexOf(from);
  const end = jsp.indexOf(to, start);
  assert.ok(start >= 0 && end > start, `${from.trim()} markers missing or out of order in labDisplayAjax.jsp`);
  return jsp.slice(start, end);
}
const source = (slice('    getComment = function (', '    printPDF = function (')
  + slice('    function addComment(', '    function confirmAck(')
  + slice('    updateStatus = function (', '    createLabLabel = function ('))
  .replaceAll('${pageScope.displayLabVersion}', '0')
  .replace(/<%=\s*request\.getContextPath\(\)\s*%>/g, '/carlos')
  .replace(/<fmt:message key="([\w.]+)"\/>/g, '$1')
  .replace(/\$\{carlos:forJavaScript\((\w+)\)\}/g, '$1');

/**
 * A preview opened for the list of provider listOf, with one comment of each provider in stored.
 * The server answers with this status.
 */
function preview(stored, listOf = SIGNED_IN, status = 200) {
  const prompts = [], alerts = [], posts = [];
  const form = {comment: {value: ''}};
  const elements = {providerNo: {value: listOf}, comment_7: form.comment, status_7: {value: ''}, acknowledgeForm_7: form,
    labdoc_7: {classList: {add() { context.collapsed = true; }}}};
  for (const [provider, comment] of Object.entries(stored)) {
    // The page writes a space between the two elements.
    elements[`V0commentLabel7${provider}`] = {textContent: comment ? 'comment: ' : 'no comment'};
    elements[`V0commentText7${provider}`] = {textContent: ` ${comment}`};
  }
  let answer = null;
  const context = {
    labCommentProviderNo: SIGNED_IN,
    URLSearchParams,
    FormData: function (target) { return [['comment', target.comment.value]]; },
    document: {getElementById: id => elements[id] || null},
    prompt(message, initial) { prompts.push(initial); return answer; },
    alert(message) { alerts.push(message); },
    handleLab(formid, labid, action, version) { if (action === 'addComment') context.addComment(formid, labid, version); },
    refreshCategoryList() {},
    collapsed: false,
    CarlosAjax: {request(url, options) {
      posts.push(new URLSearchParams(options.parameters));
      options[status === 200 ? 'onSuccess' : 'onFailure']({status});
    }}
  };
  vm.runInNewContext(source, context);
  return {
    prompts, alerts, posts,
    label: provider => elements[`V0commentLabel7${provider}`].textContent,
    text: provider => elements[`V0commentText7${provider}`].textContent.trim(),
    comment(typed) { answer = typed; context.getComment('7', 'addComment', 0); },
    acknowledge() { context.updateStatus('acknowledgeForm_7'); return context.collapsed; }
  };
}

test('the box opens with the stored comment and the preview shows the new one', () => {
  const p = preview({[SIGNED_IN]: 'FAKE call patient', 101: 'FAKE colleague'});
  p.comment('FAKE call patient, done');

  assert.deepEqual(p.prompts, ['FAKE call patient']);
  assert.equal(p.posts[0].get('comment'), 'FAKE call patient, done');
  assert.equal(p.text(SIGNED_IN), 'FAKE call patient, done');
  assert.equal(p.text(101), 'FAKE colleague');
  assert.deepEqual(p.alerts, []);
});

test('on the list of another provider the box opens with the own comment, never with theirs', () => {
  const p = preview({[SIGNED_IN]: 'FAKE own', 101: 'FAKE colleague'}, '101');
  p.comment('FAKE own, changed');

  assert.deepEqual(p.prompts, ['FAKE own']);
  assert.equal(p.text(SIGNED_IN), 'FAKE own, changed');
  assert.equal(p.text(101), 'FAKE colleague');
});

test('a first comment starts from an empty box', () => {
  const p = preview({[SIGNED_IN]: ''});
  p.comment('FAKE first');

  assert.deepEqual(p.prompts, ['']);
  assert.equal(p.label(SIGNED_IN), 'comment: ');
  assert.equal(p.text(SIGNED_IN), 'FAKE first');
  assert.deepEqual(p.alerts, []);
});

test('only a provider who was not on the list is told that the lab was added to it', () => {
  const p = preview({101: 'FAKE colleague'}, '101');
  p.comment('FAKE new');

  assert.deepEqual(p.prompts, ['']);
  assert.equal(p.alerts.length, 1);
  assert.match(p.alerts[0], /forwarded to you/);
  assert.equal(p.text(101), 'FAKE colleague');
});

test('a refused comment is reported and the preview keeps the stored one', () => {
  const p = preview({[SIGNED_IN]: 'FAKE stored'}, SIGNED_IN, 403);
  p.comment('FAKE refused');

  assert.deepEqual(p.alerts, ['msgCommentNotSaved']);
  assert.equal(p.text(SIGNED_IN), 'FAKE stored');
});

test('a report leaves the list when its review is stored', () => {
  const p = preview({});

  assert.equal(p.acknowledge(), true);
  assert.deepEqual(p.alerts, []);
});

test('a refused review is reported and the report stays in the list', () => {
  const p = preview({}, SIGNED_IN, 500);

  assert.equal(p.acknowledge(), false);
  assert.deepEqual(p.alerts, ['msgReviewNotSaved']);
});
