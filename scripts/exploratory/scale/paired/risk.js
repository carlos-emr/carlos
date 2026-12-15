// SPDX-License-Identifier: GPL-2.0-or-later
'use strict';
const { record, run } = require('./local');
const { plan, expected, measure } = require('../coronary');
run({ plan, visit: async (ctx, t) => record(t.key, 'coronary', expected(t), await measure(ctx, t)) });
