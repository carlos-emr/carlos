// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
'use strict';
const lib = require('../local');
const { h, seedPatients, owned, check } = require('../follow/local');
function run(options) {
  lib.assert.equal(lib.env.QA_7277_ROUND, 'yes');
  lib.assert.equal(h.readConfig().mysql.database || 'carlos', 'carlos');
  lib.env.SCALE_LANES ||= '1';
  lib.run(options).catch((e) => {
    console.error(e.stack.slice(0, 850));
    process.exitCode = 2;
  });
}
module.exports = { ...lib, run, h, seedPatients, owned, check };
