/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/**
 * Source tests for the five care-team lists of the master record edit form
 * (WEB-INF/jsp/demographic/edit-form-clinical.jsp, issue #7003).
 *
 * The lists used to be written from the active providers of a role. A patient assigned to a
 * provider who had since been made inactive had no matching option, the blank option showed, and
 * the next save cleared the assignment. Each list is now written from the option list the controller
 * builds (CareTeamProviderOptions), which always carries the assigned provider. These tests keep a
 * list from going back to the role lists; CareTeamProviderOptionsUnitTest pins what the option
 * lists hold.
 *
 * Run with:
 *   node --test scripts/master-record-care-team-lists.test.js
 */

const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');

const ROOT = path.join(__dirname, '..');
const FORM = fs.readFileSync(
  path.join(ROOT, 'src', 'main', 'webapp', 'WEB-INF', 'jsp', 'demographic', 'edit-form-clinical.jsp'), 'utf8');
const ACTION = fs.readFileSync(
  path.join(ROOT, 'src', 'main', 'java', 'io', 'github', 'carlos_emr', 'carlos', 'demographic', 'pageUtil',
    'DemographicEditController.java'), 'utf8');

/** The field each list posts, and the page value its options come from. */
const LISTS = [
  ['provider_no', 'mrpOptions'],
  ['nurse', 'nurseOptions'],
  ['midwife', 'midwifeOptions'],
  ['resident', 'residentOptions'],
  ['roster_enrolled_to', 'enrolledToOptions'],
];

/** The markup of the select that posts `field`, from its opening tag to its closing one. */
function selectMarkup(field) {
  const name = FORM.indexOf(`name="${field}"`);
  assert.ok(name > 0, `the edit form no longer has a ${field} field`);
  const start = FORM.lastIndexOf('<select', name);
  const end = FORM.indexOf('</select>', name);
  assert.ok(start > 0 && end > name, `the ${field} field is no longer a select`);
  return FORM.slice(start, end);
}

for (const [field, options] of LISTS) {
  test(`shouldWriteTheListFromItsOptionList_forTheField ${field}`, () => {
    const markup = selectMarkup(field);

    assert.match(markup, new RegExp(`<c:forEach items="\\$\\{requestScope\\.${options}\\}" var="option">`));
    assert.match(markup, /value="\$\{carlos:forHtmlAttribute\(option\.providerNo\)\}"/);
    assert.match(markup, /\$\{option\.selected \? 'selected' : ''\}/);
    assert.match(markup, /<carlos:encode value="\$\{option\.name\}"\s*\/>/);
    // The mark that tells the user why this option stands apart from the others.
    assert.match(markup, /<c:if test="\$\{option\.inactive\}">[\s\S]*admin\.provider\.formStatusInactive[\s\S]*<\/c:if>/);
    // Keep scriptlets and role-list loops out: a list written from a role list drops inactive assignees.
    assert.doesNotMatch(markup, /<%/);
    assert.doesNotMatch(markup, /for \(Provider\b/);
  });

  test(`shouldPublishTheOptionList_forTheField ${field}`, () => {
    assert.match(ACTION, new RegExp(`model\\.addAttribute\\("${options}",\\s*CareTeamProviderOptions\\.of\\(`));
    assert.match(FORM, new RegExp(`items="\\$\\{requestScope\\.${options}\\}"`));
  });
}

test('shouldKeepTheBlankOption_soAnAssignmentCanStillBeClearedOnPurpose', () => {
  for (const [field] of LISTS) {
    assert.match(selectMarkup(field), /<option value=""><\/option>/, `${field} lost its blank option`);
  }
});

test('shouldWriteNoProviderList_fromARoleList', () => {
  // No other select on the form may be added the old way.
  assert.doesNotMatch(FORM, /for \(Provider \w+ : (doctors|nurses|midwifes)\)/);
});
