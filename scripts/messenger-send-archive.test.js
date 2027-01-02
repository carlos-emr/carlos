/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
// Send and Archive (#6042): the compose page submits the reply once, with archiveAfterSend=1, and the server archives
// the message replied to only after the reply is sent. The page used to archive it first with a background POST to
// messenger/DisplayMessages, so a refused reply left it archived with no reply.
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');

const jsp = fs.readFileSync('src/main/webapp/WEB-INF/jsp/messenger/CreateMessage.jsp', 'utf8');
const js = fs.readFileSync('src/main/webapp/js/messenger/createMessage.js', 'utf8');

function loadHandlers(form) {
  const requests = [];
  const clickHandlers = {};
  let startCallback = null;
  const context = {
    URL,
    window: {
      location: { href: 'https://clinic.test/carlos/messenger/ViewCreateMessage' },
      history: { state: null, replaceState() {} },
    },
    document: {
      forms: [form],
      getElementById: () => null,
      getElementsByName: () => [form.message],
      querySelectorAll: () => [],
      createElement: () => ({ style: {}, className: '', setAttribute() {}, appendChild() {} }),
    },
    carlosPage: {
      start(_name, cb) { startCallback = cb; },
      on(event, map) {
        if (event === 'click') Object.assign(clickHandlers, map);
      },
    },
    XMLHttpRequest: function () { requests.push(this); },
    CSS: { escape: value => value },
  };
  vm.createContext(context);
  vm.runInContext(js, context);
  assert.ok(startCallback, 'createMessage.js registers a start callback');
  startCallback({
    dataset: {
      settings: JSON.stringify({
        attachmentKey: 'FAKE-KEY',
        answeredMessageId: 0,
        msgEmptyMessage: 'Message is empty',
        msgNoProvider: 'Select a recipient',
        msgSubjectTooLong: 'Subject too long',
        subjectMaxLength: 255,
      }),
    },
  });
  return { clickHandlers, requests };
}

test('the rendered form template carries the same encoded optional ID as the archive button, and an empty archive flag', () => {
  const field = jsp.match(/<input\b[^>]*name="archiveMessageId"[^>]*>/g);
  assert.equal(field?.length, 1);
  assert.match(field[0], /type="hidden"/);
  assert.match(field[0], /value="\$\{carlos:forHtmlAttribute\(page\.archiveMessageId\)\}"/);
  assert.match(jsp, /data-message-id="\$\{carlos:forHtmlAttribute\(page\.archiveMessageId\)\}"/);
  const flag = jsp.match(/<input\b[^>]*name="archiveAfterSend"[^>]*>/g);
  assert.equal(flag?.length, 1);
  assert.match(flag[0], /type="hidden"/);
  assert.match(flag[0], /value=""/);
});

test('the actual recipient validator permits the disabled checked control used by the server-refusal probe', () => {
  const source = js.slice(js.indexOf('function validateCheckBoxes('), js.indexOf('function validateFields('));
  const context = vm.createContext({});
  vm.runInContext(source, context);
  assert.equal(context.validateCheckBoxes({ provider: { checked: true, disabled: true } }), true);
  assert.equal(context.validateCheckBoxes({ provider: { checked: false, disabled: true } }), false);
});

test('the page no longer archives in the background before the reply is accepted', () => {
  assert.doesNotMatch(jsp, /btnDelete=archive|messenger\/(ArchiveMessages|DeleteMessage)/);
  assert.doesNotMatch(js, /btnDelete=archive|messenger\/(ArchiveMessages|DeleteMessage)/);
  assert.doesNotMatch(jsp, /XMLHttpRequestSendnArch/);
  assert.doesNotMatch(js, /XMLHttpRequestSendnArch/);
  assert.match(jsp, /<carlos:script\s+src="\/js\/messenger\/createMessage\.js"/);
  assert.match(jsp, /id="sendArchive"[^>]*data-on-click="messenger\.sendAndArchive"/);
});

test('the plain Send clears the archive flag, so a page restored after Send and Archive never archives on Send', () => {
  assert.match(jsp, /<button type="submit"[^>]*data-on-click="messenger\.prepareSend"/);
  const form = { archiveAfterSend: { value: '1' }, message: { value: 'FAKE reply' } };
  const { clickHandlers } = loadHandlers(form);
  clickHandlers['messenger.prepareSend']({ form });
  assert.equal(form.archiveAfterSend.value, '');
});

function compose(messageId, valid = true) {
  let sent = 0;
  const form = {
    submit: () => sent++,
    archiveAfterSend: { value: '' },
    message: { value: valid ? 'FAKE reply body' : '' },
    provider: { checked: valid, disabled: true },
  };
  const { clickHandlers, requests } = loadHandlers(form);
  clickHandlers['messenger.sendAndArchive']({ form, dataset: { messageId } });
  return { requests, sent: () => sent, flag: () => form.archiveAfterSend.value };
}

test('Send and Archive submits the reply once, asking the server to archive after the send', () => {
  const f = compose('123');
  assert.equal(f.requests.length, 0);
  assert.equal(f.flag(), '1');
  assert.equal(f.sent(), 1);
});
for (const id of [undefined, '', '0', '123&messageNo=999']) {
  test(`ordinary compose or invalid ID ${JSON.stringify(id)} sends without asking to archive`, () => {
    const f = compose(id);
    assert.equal(f.requests.length, 0);
    assert.equal(f.flag(), '');
    assert.equal(f.sent(), 1);
  });
}
test('invalid composition neither asks to archive nor sends', () => {
  const f = compose('123', false);
  assert.equal(f.requests.length, 0);
  assert.equal(f.flag(), '');
  assert.equal(f.sent(), 0);
});
