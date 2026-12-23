/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const h = require('./playwright-harness');

// SystemPreferencesDao reads the newest row, breaking timestamp ties by ID.
// Give the exclusive workflow its own override, leaving all existing rows intact.
function enableGroupNotes({ sql, cleanup }) {
  const key = "name='enable_group_notes'";
  const snapshot = () => sql.rows(`SELECT id, value, updateDate FROM SystemPreferences WHERE ${key} ORDER BY updateDate DESC, id DESC`);
  const before = snapshot();
  const id = h.insertId(sql, `INSERT INTO SystemPreferences (name, value, updateDate)
    VALUES ('enable_group_notes', 'true', NOW())`, 'group note preference');
  const owned = `id=${id} AND ${key}`;
  cleanup(() => {
    sql.execute(`DELETE FROM SystemPreferences WHERE ${owned}`);
    h.assert(JSON.stringify(snapshot()) === JSON.stringify(before), 'Group note preference was not restored');
  });
  function check(enabled) {
    const [current] = snapshot();
    h.assert(current && current[0] === id && current[1] === String(enabled), 'Group note preference override is not effective');
  }
  check(true);
  return {
    snapshot,
    setEnabled(enabled) {
      sql.execute(`UPDATE SystemPreferences SET value='${enabled ? 'true' : 'false'}' WHERE ${owned}`);
      check(enabled);
    },
  };
}

// Legacy program.facilityId is a required foreign key, independent of group notes.
function programFacilityId(sql) {
  const id = sql.value('SELECT id FROM Facility ORDER BY disabled, id LIMIT 1');
  h.assert(/^[1-9]\d*$/.test(id), 'A legacy program requires an existing facility ID');
  return id;
}

module.exports = { enableGroupNotes, programFacilityId };
