/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
/*
 * The automatic tickler of forms built in the eForm Generator. The generator's own code writes the
 * tickler script, its fields and the Submit button here. Chromium then opens that form with the jQuery
 * and the page script every eForm gets, so the test sees the tickler that is asked for and whether the
 * form is sent. OLDER_FORM is what clinics have in their libraries and charts: CARLOS never rewrites it.
 */
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { after, before, test } = require('node:test');
const vm = require('node:vm');
const { launchTestChromium } = require('./lib/test-chromium');

const web = path.join(__dirname, '../src/main/webapp');
const read = (file) => fs.readFileSync(path.join(web, file), 'utf8');
const toolbar = read('eform/eformFloatingToolbar/eform_floating_toolbar.js');
const jquery = read('library/jquery/jquery-3.7.1.min.js');

const AFTERNOON = '2026-12-23T19:00:00Z'; // 14:00 in Toronto
const EVENING = '2026-12-24T01:01:00Z'; // 20:01 in Toronto, already 24 December in UTC
const MRP = '900001';
const PATIENT = '123';
const NOT_CREATED = 'FAKE warning: "not created"';
const NOT_REPEATED = 'FAKE notice: no second tickler';
// The toolbar's root element carries the texts of the page script in the reader's language.
const TOOLBAR = `<div id="eform_floating_toolbar" data-tickler-not-created='${NOT_CREATED}'
  data-tickler-not-repeated="${NOT_REPEATED}"></div>`;

const OLDER_FORM = `<script language="javascript">
function setDate(weeks){
	var now = new Date();
	now.setDate(now.getDate() + weeks * 7);
	return (now.toISOString().substring(0,10));
	}

function setAtickler(){
	var today = new Date().toISOString().slice(0, 10);
	var subject=( $('#subject').val() ? $('#subject').val() : 'test');
	var demographicNo = ($('#tickler_patient_id').val() ? $('#tickler_patient_id').val() : '-1'); // patient_id
	var taskAssignedTo = ($('#tickler_send_to').val() ? $('#tickler_send_to').val() : '-1'); // -1 is reserved for the system user
	var weeks = ($('#tickler_weeks').val() ? $('#tickler_weeks').val() : '6');
	var message = ($('#tickler_message').val() ? $('#tickler_message').val() : 'Check for results of '+subject+' ordered ' + today);
	var ticklerDate = setDate(weeks);
	var urgency = ($('#tickler_priority').val() ? $('#tickler_priority').val() : 'Normal'); // case sensitive: Low Normal High
	var ticklerToSend = {};
	ticklerToSend.demographicNo = demographicNo;
	ticklerToSend.message = message;
	ticklerToSend.taskAssignedTo = taskAssignedTo;
	ticklerToSend.serviceDate = ticklerDate;
	ticklerToSend.priority = urgency;
	return $.ajax({
		type: 'POST',
		url: '/carlos/ws/rs/tickler/add',
		dataType:'json',
		contentType:'application/json',
		data: JSON.stringify(ticklerToSend)
		});
	}
</script>
<script language="javascript">
var needToConfirm = false;
document.onkeyup=setDirtyFlag;
function setDirtyFlag(){
	needToConfirm = true;
}
function releaseDirtyFlag(){
	needToConfirm = false; //Call this function to prevent an alert.
	$.when(setAtickler()).then(function( data, textStatus, jqXHR ) {
		if ( jqXHR.status != 200 ){ alert('ERROR ('+jqXHR.status+') automatic tickler FAILED to be set');}
		document.getElementById('FormName').submit()
	});
}
</script>
<!--fields-->
<input id="tickler_patient_id" type="hidden" oscarDB=patient_id>
<input id="tickler_send_to" type="hidden" oscarDB=doctor_provider_no>
<input id="tickler_priority" type="hidden" value="Normal">
Subject: <input name="subject" id="subject" size="40" type="text">
On Save this form will create a tickler for the MRP of Normal urgency for <input id="tickler_weeks" size="3" type="number" value="6"> weeks time.
<input value="Submit" name="SubmitButton" id="SubmitButton" type="button" onclick=" releaseDirtyFlag();">`;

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

/** The form the generator writes now, with a weeks box the clinician can change. */
function generatedForm() {
  const source = read('WEB-INF/jsp/eform/eformGenerator.jsp')
    .replace(/<%=\s*request\.getContextPath\(\)\s*%>/g, '/carlos')
    .replace(/\$\{carlos:forJavaScript\(ticklerNotCreatedMessage\)\}/g, NOT_CREATED.replace(/"/g, '\\x22'));
  const settings = {
    includeTicklerControl: { checked: true }, endUserTicklerWeekAdj: { checked: true }, AddSignature: { checked: false },
    tickler_send_to: { value: 'doctor_provider_no' }, tickler_weeks: { value: '6' },
    tickler_priority: { value: 'Normal' }, tickler_message: { value: '' },
  };
  const context = { textTop: '', textBottom: '', BGHeight: 100, document: { getElementById: (id) => settings[id] } };
  vm.runInNewContext([
    between(source, 'function htmlEncode(str) {', 'function getCheckedValue('),
    between(source, '// Tickler Support', '//maximize window script'),
    between(source, '//tickler settings', String.raw`textBottom += "\t\t &lt;input value=&quot;Reset&quot;`),
  ].join('\n'), context);
  return `${decode(context.textTop)}<!--fields-->${decode(context.textBottom)}`;
}

let browser;
before(async () => { browser = await launchTestChromium(); });
after(async () => { await browser?.close(); });

/** The page as the server draws it: a new form with its database fields filled in, or a saved copy with what was sent. */
function draw(fields, saved) {
  const patientData = { patient_id: PATIENT, doctor_provider_no: MRP };
  return fields.replace(/<input[^>]*>/g, (field) => {
    if (!saved) return field.replace(/oscarDB=(\w+)/, (tag, name) => `${tag} value="${patientData[name]}"`);
    const [, name] = field.match(/ name="([^"]*)"/) || [];
    return name && name in saved ? `${field.replace(/ value="[^"]*"/, '').slice(0, -1)} value="${saved[name]}">` : field;
  });
}

/**
 * Opens a form in Toronto at `now`, lets `act` press its buttons and returns what was sent and shown.
 * `answer` is what the server says to the tickler request, `pageScript: false` leaves the form on its own.
 */
async function use(form, { now = AFTERNOON, saved = null, answer = { status: 200, body: '{"status":"SUCCESS"}' },
  pageScript = true, beforeToolbar = false, submits = true, act = () => document.getElementById('SubmitButton').click() } = {}) {
  const [head, fields] = form.split('<!--fields-->');
  const context = await browser.newContext({ timezoneId: 'America/Toronto' });
  const page = await context.newPage();
  const seen = { ticklers: [], messages: [], forms: [], errors: [] };
  page.on('dialog', (dialog) => { seen.messages.push(dialog.message()); return dialog.accept(); });
  page.on('pageerror', (error) => seen.errors.push(error.message));
  try {
    await page.clock.setFixedTime(new Date(now));
    await page.route('**/*', (route) => {
      const url = new URL(route.request().url());
      if (url.pathname === '/carlos/ws/rs/tickler/add') {
        seen.ticklers.push(route.request().postDataJSON());
        return answer ? route.fulfill({ contentType: 'application/json', ...answer }) : route.abort();
      }
      if (url.pathname === '/carlos/eform/addEForm') {
        seen.forms.push(Object.fromEntries(new URLSearchParams(route.request().postData())));
        return route.fulfill({ contentType: 'text/html', body: '<title>saved</title>' });
      }
      if (!route.request().isNavigationRequest()) {
        const isToolbar = url.pathname.endsWith('/eform_floating_toolbar');
        if (isToolbar && beforeToolbar) return; // Leave this request in flight until the save navigates away.
        return route.fulfill({ contentType: 'text/html', body: isToolbar ? TOOLBAR : '' });
      }
      return route.fulfill({ contentType: 'text/html', body: `<!DOCTYPE html><html><head><script>${jquery}</script>${head}</head><body>
           <form id="FormName" name="FormName" method="post" action="/carlos/eform/addEForm">
             <input type="hidden" name="carlosEformSubmission" value="FAKE-token">${draw(fields, saved)}</form>
           <input type="hidden" id="context" value="/carlos"><input type="hidden" id="fid" value="1">
           <input type="hidden" id="demographicNo" value="${PATIENT}"><input type="hidden" id="fdid"${saved ? ' value="77"' : ''}>
           <div id="oscar-spinner-screen"></div><div id="oscar-spinner"></div>
           ${pageScript ? `<script>${toolbar}</script>` : ''}</body></html>` });
    });
    // Page load does not wait for the toolbar XHR. Its empty test fragment carries the localized alerts.
    await Promise.all([
      beforeToolbar ? page.waitForRequest('**/eform_floating_toolbar') : null,
      page.goto('http://carlos.invalid/carlos/eform/page'),
    ]);
    if (pageScript && !beforeToolbar) await page.locator('#eform_floating_toolbar').waitFor({ state: 'attached' });
    await page.evaluate(act);
    // Read the captured form only after the browser has loaded the save response.
    if (submits) await page.waitForFunction(() => document.title === 'saved');
    return seen;
  } finally {
    await context.close();
  }
}

const FORMS = [['a form generated now', generatedForm], ['an older form', () => OLDER_FORM]];

for (const [name, form] of FORMS) {
  for (const [time, now] of [['in the afternoon', AFTERNOON], ['in the evening', EVENING]]) {
    test(`${name}, saved ${time}, names the day of the clinic and the day six weeks later`, async () => {
      const { ticklers, forms, messages, errors } = await use(form(), { now });
      assert.deepEqual(ticklers, [{
        demographicNo: PATIENT, message: 'Check for results of test ordered 2026-12-23', taskAssignedTo: MRP,
        serviceDate: '2027-02-03', priority: 'Normal',
      }]);
      assert.equal(forms.length, 1);
      assert.deepEqual([messages, errors], [[], []]);
    });
  }

  test(`${name} is saved again without a second tickler, and says so`, async () => {
    const first = await use(form(), { act: () => {
      document.getElementById('tickler_weeks').value = '3';
      document.getElementById('SubmitButton').click();
    } });
    const again = await use(form(), { saved: first.forms[0] });
    assert.deepEqual(again.ticklers, []);
    assert.deepEqual(again.messages, [NOT_REPEATED]);
    assert.equal(again.forms.length, 1);
    assert.deepEqual(again.errors, []);
  });

  test(`${name} saved again before the toolbar arrives gives the fallback notice without a second tickler`, async () => {
    const { ticklers, messages, forms, errors } = await use(form(), { saved: {}, beforeToolbar: true });
    assert.deepEqual(ticklers, []);
    assert.deepEqual(messages, ['This eForm was saved before, so saving it now does not create a follow-up tickler. '
      + 'If you still need one, please add it yourself.']);
    assert.equal(forms.length, 1);
    assert.deepEqual(errors, []);
  });

  test(`${name} can be downloaded again`, async () => {
    const { ticklers, messages, forms } = await use(form(), { saved: {}, act: () => window.remoteDownload() });
    assert.deepEqual(ticklers, []);
    assert.deepEqual(messages, [NOT_REPEATED]);
    assert.equal(forms.length, 1);
    assert.equal(forms[0].saveAndDownloadEForm, 'true');
  });

  for (const [reason, answer] of [
    ['the server refuses the tickler', { status: 403, body: '{}' }],
    ['the server could not store the tickler', { status: 200, body: '{"status":"ERROR","body":null}' }],
    ['the tickler request gets no answer', null],
  ]) {
    test(`${name} is saved with a warning when ${reason}`, async () => {
      const { ticklers, messages, forms, errors } = await use(form(), { answer });
      assert.equal(ticklers.length, 1);
      assert.deepEqual(messages, [NOT_CREATED]);
      assert.equal(forms.length, 1);
      assert.deepEqual(errors, []);
    });
  }

  test(`${name} submitted before the toolbar arrives gives the fallback warning for a refused tickler`, async () => {
    const { ticklers, messages, forms, errors } = await use(form(), { beforeToolbar: true, answer: { status: 403, body: '{}' } });
    assert.equal(ticklers.length, 1);
    assert.deepEqual(messages, ['The follow-up tickler for this eForm could not be created. Please arrange this follow-up '
      + 'yourself. The eForm will still be saved.']);
    assert.equal(forms.length, 1);
    assert.deepEqual(errors, []);
  });

  test(`${name} is saved with a warning when its weeks are no date`, async () => {
    const { messages, forms, errors } = await use(form(), { answer: { status: 400, body: '{}' }, act: () => {
      document.getElementById('tickler_weeks').value = '999999999999';
      document.getElementById('SubmitButton').click();
    } });
    assert.deepEqual(messages, [NOT_CREATED]);
    assert.equal(forms.length, 1);
    assert.deepEqual(errors, []);
  });

  test(`${name} asks for one tickler when Submit is pressed twice`, async () => {
    const { ticklers, forms } = await use(form(), { act: () => {
      document.getElementById('SubmitButton').click();
      document.getElementById('SubmitButton').click();
    } });
    assert.equal(ticklers.length, 1);
    assert.equal(forms.length, 1);
  });
}

test('a form generated now keeps the chosen weeks and says what went wrong without the page script', async () => {
  const { messages, forms } = await use(generatedForm(), { pageScript: false, answer: { status: 403, body: '{}' }, act: () => {
    document.getElementById('tickler_weeks').value = '3';
    document.getElementById('SubmitButton').click();
  } });
  assert.deepEqual(messages, [NOT_CREATED]);
  assert.equal(forms.length, 1);
  assert.equal(forms[0].tickler_weeks, '3');
  assert.equal(forms[0].tickler_patient_id, PATIENT);
  assert.equal(forms[0].tickler_send_to, MRP);
});

test('a button of a clinic\'s own form that only sets a tickler sets one each time', async () => {
  const own = OLDER_FORM.replace(/\$\.when\(setAtickler\(\)\)[^]*?\}\);/, "document.getElementById('FormName').submit();");
  assert.notEqual(own, OLDER_FORM);
  const { ticklers, messages, forms } = await use(own, { saved: {}, submits: false, act: async () => {
    document.getElementById('tickler_patient_id').value = '123';
    await window.setAtickler();
    await window.setAtickler();
  } });
  assert.equal(ticklers.length, 2);
  assert.deepEqual([messages, forms], [[], []]);
});
