/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
'use strict';
// The toolbar finds the eForm by its name or by an action that saves. A template's own script can
// point the form elsewhere (the OSCAR 19 Rourke form's growth charts post it to efmPrintPDF.do), and
// then the toolbar has nothing to submit. It must say so, drop the abandoned action's flag (or the
// form's own Save Draft carries it into the download, fax or email workflow), and take down the
// locked spinner Download and Fax raise, or the form stays covered until a reload loses what was
// entered.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

const source = fs.readFileSync(path.join(__dirname,
  '../src/main/webapp/eform/eformFloatingToolbar/eform_floating_toolbar.js'), 'utf8');

function slice(from, to) {
  const start = source.indexOf(from);
  const end = source.indexOf(to, start);
  assert.ok(start >= 0 && end > start, `toolbar source no longer holds ${from}`);
  return source.slice(start, end);
}

const code = [
  slice('function getEForm() {', '// Guard the actual submission'),
  slice('function submitEForm() {', 'let editorLoadingBlockCount'),
].join('\n');

function page(forms) {
  const calls = [];
  const named = {};
  for (const form of forms) if (form.name) named[form.name] = form;
  const context = vm.createContext({
    document: { forms: Object.assign([...forms], named) },
    clearWorkflowFlags: () => calls.push('clearWorkflowFlags'),
    HideSpin: () => calls.push('HideSpin'),
    showErrorAlert: () => calls.push('showErrorAlert'),
  });
  vm.runInContext(code, context);
  return { context, calls };
}

function form(name, action) {
  const f = { name, action, submitted: 0 };
  f.submit = () => { f.submitted++; };
  return f;
}

test('a form pointed away from the save drops the action, takes the spinner down and says nothing was saved', () => {
  const rourke = form('formRourke', 'http://localhost/carlos/eform/efmPrintPDF.do?submit=graph');
  const { context, calls } = page([rourke]);

  assert.equal(context.submitEForm(), false);
  assert.equal(rourke.submitted, 0);
  assert.deepEqual(calls, ['clearWorkflowFlags', 'HideSpin', 'showErrorAlert']);
});

test('the form that saves is submitted and the spinner is left for the page change', () => {
  const rourke = form('formRourke', 'http://localhost/carlos/eform/addEForm?efmfid=4');
  const { context, calls } = page([rourke]);

  assert.equal(context.submitEForm(), true);
  assert.equal(rourke.submitted, 1);
  assert.deepEqual(calls, []);
});
