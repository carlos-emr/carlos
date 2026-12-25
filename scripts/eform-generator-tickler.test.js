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
const { chromium } = require('playwright');

const web = path.join(__dirname, '../src/main/webapp');
const read = (file) => fs.readFileSync(path.join(web, file), 'utf8');
const toolbar = read('eform/eformFloatingToolbar/eform_floating_toolbar.js');
const jquery = read('library/jquery/jquery-3.7.1.min.js');

const AFTERNOON = '2026-12-23T19:00:00Z'; // 14:00 in Toronto
const EVENING = '2026-12-24T01:01:00Z'; // 20:01 in Toronto, already 24 December in UTC
const MRP = '900001';
const PATIENT = '123';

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
    .replace(/<%=\s*request\.getContextPath\(\)\s*%>/g, '/carlos');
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
before(async () => { browser = await chromium.launch(); });
after(async () => { await browser?.close(); });

/** Opens a new form in Toronto at `now` and returns what its Submit button sends and shows. */
async function save(form, { now = AFTERNOON } = {}) {
  const [head, fields] = form
    .replace(/oscarDB=(\w+)/g, (tag, name) => `${tag} value="${{ patient_id: PATIENT, doctor_provider_no: MRP }[name]}"`)
    .split('<!--fields-->');
  const context = await browser.newContext({ timezoneId: 'America/Toronto' });
  const page = await context.newPage();
  const seen = { ticklers: [], messages: [], forms: 0, errors: [] };
  page.on('dialog', (dialog) => { seen.messages.push(dialog.message()); return dialog.accept(); });
  page.on('pageerror', (error) => seen.errors.push(error.message));
  try {
    await page.clock.setFixedTime(new Date(now));
    await page.route('**/*', (route) => {
      const url = new URL(route.request().url());
      if (url.pathname === '/carlos/ws/rs/tickler/add') {
        seen.ticklers.push(route.request().postDataJSON());
        return route.fulfill({ contentType: 'application/json', body: '{"status":"SUCCESS"}' });
      }
      if (url.pathname === '/carlos/eform/addEForm') {
        seen.forms += 1;
        return route.fulfill({ contentType: 'text/html', body: '<title>saved</title>' });
      }
      return route.fulfill({ contentType: 'text/html', body: route.request().isNavigationRequest()
        ? `<!DOCTYPE html><html><head><script>${jquery}</script>${head}</head><body>
           <form id="FormName" name="FormName" method="post" action="/carlos/eform/addEForm">
             <input type="hidden" name="carlosEformSubmission" value="FAKE-token">${fields}</form>
           <input type="hidden" id="context" value="/carlos"><input type="hidden" id="fid" value="1">
           <input type="hidden" id="demographicNo" value="${PATIENT}"><input type="hidden" id="fdid">
           <script>${toolbar}</script></body></html>` : '' });
    });
    await page.goto('http://carlos.invalid/eform');
    await page.evaluate(() => document.getElementById('SubmitButton').click());
    await page.waitForFunction(() => document.title === 'saved', null, { timeout: 2000 }).catch(() => {});
    return seen;
  } finally {
    await context.close();
  }
}

for (const [name, form] of [['a form generated now', generatedForm], ['an older form', () => OLDER_FORM]]) {
  for (const [time, now] of [['in the afternoon', AFTERNOON], ['in the evening', EVENING]]) {
    test(`${name}, saved ${time}, names the day of the clinic and the day six weeks later`, async () => {
      const { ticklers, forms, errors } = await save(form(), { now });
      assert.deepEqual(ticklers, [{
        demographicNo: PATIENT, message: 'Check for results of test ordered 2026-12-23', taskAssignedTo: MRP,
        serviceDate: '2027-02-03', priority: 'Normal',
      }]);
      assert.equal(forms, 1);
      assert.deepEqual(errors, []);
    });
  }
}
