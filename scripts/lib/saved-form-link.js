/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
/*
 * How the E-Chart addresses a saved form. A clinic can register one table under more than one name, and the chart
 * lists its records under the first of them in alphabetical order (SiteForms.ofTable), not under the name that the
 * form was opened with. A check that registers a name of its own therefore has to ask for the name here.
 */
const h = require('./playwright-harness');

/** Java's URLEncoder writes a space as a plus sign. */
const encoded = name => encodeURIComponent(name).replace(/%20/g, '+');

/** The part of the address that is the same for every saved record of this table, for a[onclick*="…"]. */
function savedFormAddress(sql, table) {
  const names = sql.rows(`SELECT form_name FROM encounterForm WHERE form_table=${h.sqlString(table)}`).map(([name]) => name).sort();
  h.assert(names.length, `No form is registered for ${table}`);
  return `/form/forwardshortcutname?formname=${encoded(names[0])}&`;
}

module.exports = { savedFormAddress };
