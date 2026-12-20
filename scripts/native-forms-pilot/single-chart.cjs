/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
'use strict';

const assert = require('node:assert/strict');

const source = 734001;
const combined = 'formrourke2009complete';
const maxId = 2147483647;
const guidePaths = new Map([
  [1, 'formrourke2009p1'], [2, 'formrourke2009p2'],
  [3, 'formrourke2009p3'], [4, 'formrourke2009p4']
]);

// Derive the exact next location independently from the confirmed database revision.
function verifySaveReceipt(receipt, id) {
  assert(Number.isSafeInteger(id) && id > source && id <= maxId, 'Invalid saved revision');
  assert.deepEqual(receipt, {
    formId: id,
    patient: 555005,
    action: 'save',
    redirect: '/carlos/form/forwardname?form_link=' + combined +
        '.jsp&demographic_no=555005&formId=' + id + '&saved=true'
  });
}

// A single-chart rehearsal has one imported row, two edits, then one fresh record.
// Admit a generated ID only after the browser, ledger and stored answers agree.
function singleChart(firstId) {
  assert(Number.isSafeInteger(firstId) && firstId > source && firstId <= maxId - 2,
      'The retained sequence must allow three signed INT revisions');
  const ids = [source];
  return {
    confirmAppend(id, observed) {
      assert(ids.length < 4, 'Unexpected extra revision');
      assert(Number.isSafeInteger(id) && id > ids.at(-1) && id <= maxId, 'Invalid revision');
      if (ids.length === 1) assert.equal(id, firstId, 'First save lost the retained sequence');
      assert.deepEqual(observed, [...ids, id], 'Unexpected change to chart history');
      ids.push(id);
    },
    query(id, readOnly) {
      assert.equal(typeof readOnly, 'boolean');
      // A verified new revision also needs its read-only, saved report.
      // Never accept a route, chart or provider from SQL.
      const position = ids.indexOf(id);
      const allowed = readOnly ? position >= 0 : id === 0 || [0, 2, 3].includes(position);
      assert(allowed, 'Unknown synthetic revision or mode');
      return '?demographic_no=555005&formId=' + String(id) + '&provNo=999998' + (readOnly ? '&view=1' : '');
    },
    location(id, readOnly, panel = 0) {
      // Each location is a known form name plus a validated single-chart query.
      if (panel === 0) return combined + this.query(id, readOnly);
      assert(guidePaths.has(panel) && id === source && readOnly === true, 'Invalid historical guide');
      return guidePaths.get(panel) + this.query(source, true);
    }
  };
}

module.exports = {singleChart, source, combined, verifySaveReceipt};
